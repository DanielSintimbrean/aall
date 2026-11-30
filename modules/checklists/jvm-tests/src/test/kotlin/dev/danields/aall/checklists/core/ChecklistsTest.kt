package dev.danields.aall.checklists.core

import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private val zone = ZoneId.of("Europe/Madrid")

private fun at(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

private val weekdays = listOf(1, 2, 3, 4, 5)

private fun checklist(
  id: String,
  hours: Pair<String, String>,
  days: List<Int>,
  vararg items: String
) = Checklist(
  id,
  id,
  LocalTime.parse(hours.first),
  LocalTime.parse(hours.second),
  days,
  items.toList()
)

// 2026-11-30 is a Monday.
class ChecklistsTest {
  private val morning = checklist("morning", "05:00" to "12:00", weekdays, "Mochila", "Desayuno")
  private val night = checklist("night", "22:00" to "00:00", listOf(7, 1, 2, 3, 4), "Alarma")

  @Test fun theFirstUnlockInTheWindowStartsTheChecklistUntilEveryItemIsTicked() {
    var s = State(listOf(morning), emptyList()).unlocked(at("2026-11-30T04:59"), zone)
    assertNull(s.pending(at("2026-11-30T04:59")))
    assertEquals(morning, s.waiting(at("2026-11-30T05:00"), zone))

    val now = at("2026-11-30T07:30")
    s = s.unlocked(now, zone)
    assertNull(s.waiting(now, zone))
    assertEquals("morning", s.pending(now)?.checklist?.id)
    s = s.toggled("morning", "Mochila")
    assertEquals(listOf("Mochila"), s.pending(now)?.run?.checked)
    s = s.toggled("morning", "Desayuno")
    assertNull(s.pending(now))

    s = s.unlocked(at("2026-11-30T09:00"), zone)
    assertNull(s.pending(at("2026-11-30T09:00")))
  }

  @Test fun anUnfinishedChecklistLetsGoWhenItsWindowEnds() {
    val s = State(listOf(morning), emptyList()).unlocked(at("2026-11-30T07:00"), zone)
    assertEquals("morning", s.pending(at("2026-11-30T11:59"))?.checklist?.id)
    assertNull(s.pending(at("2026-11-30T12:00")))
    assertEquals(emptyList<Run>(), s.unlocked(at("2026-11-30T12:00"), zone).runs)
  }

  @Test fun eachWeekdayGetsItsOwnChecklist() {
    val weekend = checklist("weekend", "08:00" to "12:00", listOf(6, 7), "Correr")
    val list = listOf(morning, weekend)

    fun startedOn(local: String) =
      State(list, emptyList()).unlocked(at(local), zone).pending(at(local))?.checklist?.id
    assertEquals("morning", startedOn("2026-12-04T09:00"))
    assertEquals("weekend", startedOn("2026-12-05T09:00"))
    assertEquals("weekend", startedOn("2026-11-29T09:00"))
  }

  @Test fun anOvernightWindowBelongsToItsStartingWeekday() {
    val late = checklist("late", "22:00" to "02:00", listOf(7), "Alarma")

    fun startedAt(local: String) =
      State(listOf(late), emptyList()).unlocked(at(local), zone).pending(at(local))?.checklist?.id
    assertEquals("late", startedAt("2026-11-29T23:30"))
    assertEquals("late", startedAt("2026-11-30T01:30"))
    assertNull(startedAt("2026-11-28T23:30"))
    assertNull(startedAt("2026-12-01T01:30"))
  }

  @Test fun aWindowEndingAtMidnightEndsThatNight() {
    val s = State(listOf(night), emptyList())
    assertEquals(at("2026-11-30T00:00"), s.unlocked(at("2026-11-29T22:10"), zone).runs[0].until)
    assertNull(s.unlocked(at("2026-12-04T22:10"), zone).pending(at("2026-12-04T22:10")))
  }

  @Test fun editingKeepsTheTicksOfItemsStillListedAndDeletingDropsTheRun() {
    val now = at("2026-11-30T07:00")
    val ticked = State(listOf(morning), emptyList()).unlocked(now, zone)
      .toggled("morning", "Mochila").toggled("morning", "Desayuno")
    val edited = ticked.copy(checklists = listOf(morning.copy(items = listOf("Mochila", "Llaves"))))
    assertEquals(listOf("Mochila", "Desayuno"), edited.pending(now)?.run?.checked)
    assertEquals(emptyList<Run>(), edited.copy(checklists = emptyList()).unlocked(now, zone).runs)
  }

  @Test fun nextChangeIsTheNextWindowEdge() {
    val s = State(listOf(morning, night), emptyList())
    assertEquals(at("2026-11-30T12:00"), s.nextChange(at("2026-11-30T07:00"), zone))
    assertEquals(at("2026-11-30T22:00"), s.nextChange(at("2026-11-30T12:00"), zone))
    assertEquals(at("2026-12-01T00:00"), s.nextChange(at("2026-11-30T22:00"), zone))
    assertEquals(at("2026-12-06T22:00"), s.nextChange(at("2026-12-05T08:00"), zone))
    assertNull(State(emptyList(), emptyList()).nextChange(at("2026-11-30T07:00"), zone))
    val shortened = State(listOf(morning), emptyList()).unlocked(at("2026-11-30T07:00"), zone)
      .let { it.copy(checklists = listOf(morning.copy(end = LocalTime.of(10, 0)))) }
    assertEquals(at("2026-11-30T12:00"), shortened.nextChange(at("2026-11-30T11:00"), zone))
  }

  @Test fun storedStateRoundTrips() {
    val runs = listOf(Run("morning", 5, listOf("Mochila")))
    assertEquals(
      listOf(morning, night),
      Checklist.parseList(Checklist.listJson(listOf(morning, night)))
    )
    assertEquals(runs, Run.parseList(Run.listJson(runs)))
  }
}

/** The editor reads its limits from src/limits.json; native must accept exactly the same. */
class LimitsTest {
  private val limits = JSONObject(File(System.getProperty("aall.limits")).readText())
    .getJSONObject("checklists")

  private fun accepts(lists: Int = 1, items: Int = 1, text: Int = 1) = runCatching {
    Checklist.parseList(
      JSONArray(
        List(lists) { i ->
          JSONObject().put("id", "c$i").put("title", "t".repeat(text))
            .put("start", "05:00").put("end", "12:00").put("days", JSONArray(listOf(1)))
            .put("items", JSONArray(List(items) { j -> "$j".padEnd(text, 'x') }))
        }
      ).toString()
    )
  }.isSuccess

  @Test fun limits() {
    val lists = limits.getInt("maxLists")
    val items = limits.getInt("maxItems")
    val text = limits.getInt("maxText")
    assertEquals(listOf(true, false), listOf(lists, lists + 1).map { accepts(lists = it) })
    assertEquals(
      listOf(false, true, false),
      listOf(0, items, items + 1).map {
        accepts(items = it)
      }
    )
    assertEquals(listOf(true, false), listOf(text, text + 1).map { accepts(text = it) })
  }
}
