package dev.danields.aall.morningmusic.core

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private val zone = ZoneId.of("Europe/Madrid")

private fun at(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

class MorningMusicTest {
  private val morning = State(
    Settings(true, LocalTime.parse("05:00"), LocalTime.parse("12:00")),
    "despertar.mp3",
    null
  )

  @Test fun theFirstUnlockWithBluetoothAudioInTheWindowPlaysOnceThatDay() {
    assertFalse(morning.plays(at("2026-11-30T04:59"), zone, bluetoothAudio = true))
    assertFalse(morning.plays(at("2026-11-30T07:00"), zone, bluetoothAudio = false))
    assertTrue(morning.waiting(at("2026-11-30T07:00"), zone))

    val played = morning.played(at("2026-11-30T07:30"), zone)
    assertFalse(played.plays(at("2026-11-30T08:00"), zone, bluetoothAudio = true))
    assertFalse(played.waiting(at("2026-11-30T08:00"), zone))
    assertFalse(played.plays(at("2026-11-30T12:00"), zone, bluetoothAudio = true))
    assertTrue(played.plays(at("2026-12-01T05:00"), zone, bluetoothAudio = true))
  }

  @Test fun itNeverPlaysWhenOffOrWithoutASong() {
    val now = at("2026-11-30T07:00")
    assertFalse(morning.copy(song = null).plays(now, zone, bluetoothAudio = true))
    assertFalse(
      morning.copy(settings = morning.settings.copy(on = false)).plays(now, zone, true)
    )
    assertNull(morning.copy(song = null).nextChange(now, zone))
  }

  @Test fun theAlarmWakesAtEachWindowEdge() {
    assertEquals(at("2026-11-30T05:00"), morning.nextChange(at("2026-11-30T01:00"), zone))
    assertEquals(at("2026-11-30T12:00"), morning.nextChange(at("2026-11-30T05:00"), zone))
    assertEquals(at("2026-12-01T05:00"), morning.nextChange(at("2026-11-30T12:00"), zone))
  }

  @Test fun theWindowMustStartBeforeItEnds() {
    val ok = Settings.parse("""{"on":true,"start":"05:00","end":"12:00"}""")
    assertEquals(ok, Settings.parse(ok.toJson().toString()))
    assertThrows(IllegalArgumentException::class.java) {
      Settings.parse("""{"on":true,"start":"12:00","end":"05:00"}""")
    }
    assertThrows(IllegalArgumentException::class.java) {
      Settings.parse("""{"on":true,"start":"7:00","end":"12:00"}""")
    }
  }
}
