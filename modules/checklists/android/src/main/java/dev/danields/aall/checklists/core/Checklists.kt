package dev.danields.aall.checklists.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

const val MAX_LISTS = 10
const val MAX_ITEMS = 30
const val MAX_TEXT = 80

/** Shown on the first unlock inside its window, which belongs to its starting weekday. */
data class Checklist(
  val id: String,
  val title: String,
  val start: LocalTime,
  val end: LocalTime,
  val days: List<Int>,
  val items: List<String>
) {
  /** The end of the occurrence running at [now], or null when none is. */
  fun occurrenceEnd(now: Long, zone: ZoneId): Long? {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return listOf(today.minusDays(1), today).firstNotNullOfOrNull { date ->
      val (from, until) = interval(date, zone)
      until.takeIf { date.dayOfWeek.value in days && now >= from && now < until }
    }
  }

  fun interval(date: LocalDate, zone: ZoneId): Pair<Long, Long> {
    val endDate = if (end <= start) date.plusDays(1) else date
    return date.atTime(start).atZone(zone).toInstant().toEpochMilli() to
      endDate.atTime(end).atZone(zone).toInstant().toEpochMilli()
  }

  fun toJson() = JSONObject()
    .put("id", id).put("title", title)
    .put("start", start.toString()).put("end", end.toString())
    .put("days", JSONArray(days)).put("items", JSONArray(items))

  companion object {
    private val time = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")

    fun parse(o: JSONObject): Checklist {
      val days = o.getJSONArray("days").let { a -> (0 until a.length()).map(a::getInt) }
      val items = o.getJSONArray("items").let { a -> (0 until a.length()).map(a::getString) }
      val c = Checklist(
        o.getString("id"),
        o.getString("title"),
        LocalTime.parse(o.getString("start").also { require(it.matches(time)) }),
        LocalTime.parse(o.getString("end").also { require(it.matches(time)) }),
        days,
        items
      )
      require(c.id.matches(Regex("[a-z0-9]{1,32}")))
      require(c.title.isNotBlank() && c.title.length <= MAX_TEXT)
      require(days.isNotEmpty() && days.all { it in 1..7 })
      require(items.size in 1..MAX_ITEMS && items.distinct().size == items.size)
      require(items.all { it.isNotBlank() && it.length <= MAX_TEXT })
      return c
    }

    fun parseList(raw: String): List<Checklist> {
      val a = JSONArray(raw)
      require(a.length() <= MAX_LISTS)
      return (0 until a.length()).map { parse(a.getJSONObject(it)) }.also { list ->
        require(list.map { it.id }.distinct().size == list.size)
      }
    }

    fun listJson(list: List<Checklist>) = JSONArray(list.map { it.toJson() }).toString()
  }
}

/** One occurrence that an unlock started. It lasts until its window ends, done or not. */
data class Run(val id: String, val until: Long, val checked: List<String>) {
  fun toJson() = JSONObject().put("id", id).put("until", until).put("checked", JSONArray(checked))

  companion object {
    fun parseList(raw: String): List<Run> = JSONArray(raw).let { a ->
      (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        Run(
          o.getString("id"),
          o.getLong("until"),
          o.getJSONArray("checked").let { c -> (0 until c.length()).map(c::getString) }
        )
      }
    }

    fun listJson(runs: List<Run>) = JSONArray(runs.map { it.toJson() }).toString()
  }
}

data class Due(val checklist: Checklist, val run: Run) {
  val done get() = checklist.items.all { it in run.checked }
}

data class State(val checklists: List<Checklist>, val runs: List<Run>) {
  /** Drops runs whose window ended or whose checklist was deleted. */
  fun settled(now: Long) =
    copy(runs = runs.filter { r -> r.until > now && checklists.any { it.id == r.id } })

  /** Starts a run for every window open now that hasn't had one. */
  fun unlocked(now: Long, zone: ZoneId): State {
    val s = settled(now)
    val started = s.checklists.mapNotNull { c ->
      c.occurrenceEnd(now, zone)?.takeIf { end -> s.runs.none { it.id == c.id && it.until == end } }
        ?.let { Run(c.id, it, emptyList()) }
    }
    return s.copy(runs = s.runs + started)
  }

  fun toggled(id: String, item: String) = copy(
    runs = runs.map { r ->
      when {
        r.id != id -> r
        item in r.checked -> r.copy(checked = r.checked - item)
        else -> r.copy(checked = r.checked + item)
      }
    }
  )

  /** The first started checklist with items left, in the order they are listed. */
  fun pending(now: Long): Due? = settled(now).let { s ->
    s.checklists.firstNotNullOfOrNull { c ->
      s.runs.firstOrNull { it.id == c.id }?.let { Due(c, it) }?.takeUnless { it.done }
    }
  }

  /** A window open now whose run waits for the next unlock. */
  fun waiting(now: Long, zone: ZoneId): Checklist? = settled(now).let { s ->
    s.checklists.firstOrNull { c ->
      val end = c.occurrenceEnd(now, zone)
      end != null && s.runs.none { it.id == c.id && it.until == end }
    }
  }

  /** The next window start or end, or run end, after [now]; null without either. */
  fun nextChange(now: Long, zone: ZoneId): Long? {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return checklists.flatMap { c ->
      (-1L..7L).map(today::plusDays).filter { it.dayOfWeek.value in c.days }
        .flatMap { c.interval(it, zone).toList() }
    }.plus(runs.map { it.until }).filter { it > now }.minOrNull()
  }
}
