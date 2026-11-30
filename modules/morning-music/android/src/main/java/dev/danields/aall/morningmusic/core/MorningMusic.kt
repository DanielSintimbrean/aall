package dev.danields.aall.morningmusic.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.json.JSONObject

/** The morning window when an unlock with Bluetooth audio plays the song, once a day. */
data class Settings(val on: Boolean, val start: LocalTime, val end: LocalTime) {
  fun toJson() =
    JSONObject().put("on", on).put("start", start.toString()).put("end", end.toString())

  companion object {
    private val time = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")

    fun parse(raw: String): Settings {
      val o = JSONObject(raw)
      val s = Settings(
        o.getBoolean("on"),
        LocalTime.parse(o.getString("start").also { require(it.matches(time)) }),
        LocalTime.parse(o.getString("end").also { require(it.matches(time)) })
      )
      require(s.start < s.end)
      return s
    }
  }
}

/** [song] is the picked file's name, or null before one is picked. */
data class State(val settings: Settings, val song: String?, val playedOn: LocalDate?) {
  /** Today's date while its window is open and it may play; null otherwise. */
  private fun morning(now: Long, zone: ZoneId): LocalDate? {
    val t = Instant.ofEpochMilli(now).atZone(zone)
    return t.toLocalDate().takeIf {
      settings.on && song != null && t.toLocalTime() >= settings.start &&
        t.toLocalTime() < settings.end
    }
  }

  /** The window is open and today's song hasn't played yet. */
  fun waiting(now: Long, zone: ZoneId) = morning(now, zone)?.let { it != playedOn } ?: false

  fun plays(now: Long, zone: ZoneId, bluetoothAudio: Boolean) = bluetoothAudio && waiting(now, zone)

  fun played(now: Long, zone: ZoneId) = copy(playedOn = morning(now, zone) ?: playedOn)

  /** The next window start or end after [now], or null while it can't play. */
  fun nextChange(now: Long, zone: ZoneId): Long? {
    if (!settings.on || song == null) return null
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return listOf(today, today.plusDays(1))
      .flatMap { listOf(it.atTime(settings.start), it.atTime(settings.end)) }
      .map { it.atZone(zone).toInstant().toEpochMilli() }
      .firstOrNull { it > now }
  }
}
