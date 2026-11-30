package dev.danields.aall.morningmusic

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import dev.danields.aall.morningmusic.core.Settings
import dev.danields.aall.morningmusic.core.State
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Runs while the morning window waits for an unlock, and while the song plays. */
class MorningMusicService : Service() {
  private val unlock = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      val now = System.currentTimeMillis()
      val zone = ZoneId.systemDefault()
      if (player == null && load(context).plays(now, zone, bluetoothAudio()) && play()) {
        update(context) { it.played(now, zone) }
      }
      refresh()
    }
  }

  // Unplugged headphones or a dropped Bluetooth link would move the song to the speaker.
  private val noisy = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = stop()
  }
  private val attributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
    .build()
  private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
    .setAudioAttributes(attributes)
    .setOnAudioFocusChangeListener { change ->
      if (change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && change < 0) stop()
    }
    .build()
  private var session: MediaSession? = null

  override fun onCreate() {
    super.onCreate()
    registerReceiver(unlock, IntentFilter(Intent.ACTION_USER_PRESENT))
    registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    getSystemService(NotificationManager::class.java).createNotificationChannel(channel())
    startForeground(ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    refresh()
    return START_STICKY
  }

  override fun onDestroy() {
    unregisterReceiver(unlock)
    unregisterReceiver(noisy)
    release()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?) = null

  private fun bluetoothAudio() =
    getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
      it.type in setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER
      )
    }

  /** False when a call or another app holds the audio, so a later unlock tries again. */
  private fun play(): Boolean {
    val audio = getSystemService(AudioManager::class.java)
    if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
    val media = MediaPlayer()
    try {
      media.setAudioAttributes(attributes)
      media.setOnCompletionListener { stop() }
      media.setDataSource(song(this).path)
      media.prepare()
      media.start()
    } catch (ex: IOException) {
      android.util.Log.e("MorningMusic", "Couldn't play the song", ex)
      media.release()
      audio.abandonAudioFocusRequest(focus)
      return false
    }
    player = media
    session = MediaSession(this, "MorningMusic").apply {
      setMetadata(
        MediaMetadata.Builder()
          .putString(MediaMetadata.METADATA_KEY_TITLE, load(this@MorningMusicService).song)
          .putString(MediaMetadata.METADATA_KEY_ARTIST, "Música de mañana")
          .putLong(MediaMetadata.METADATA_KEY_DURATION, media.duration.toLong())
          .build()
      )
      setCallback(controls)
      isActive = true
    }
    publish()
    return true
  }

  private val controls = object : MediaSession.Callback() {
    override fun onPlay() {
      val audio = getSystemService(AudioManager::class.java)
      if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) player?.start()
      publish()
    }

    override fun onPause() {
      player?.pause()
      publish()
    }

    override fun onStop() = stop()

    override fun onCustomAction(action: String, extras: Bundle?) = stop()

    override fun onSeekTo(position: Long) {
      player?.seekTo(position.toInt())
      publish()
    }
  }

  /** Android 13+ draws the player's buttons and seek bar from this state, not from notification actions. */
  private fun publish() {
    val media = player ?: return
    session?.setPlaybackState(
      PlaybackState.Builder()
        .setActions(
          PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SEEK_TO
        )
        .addCustomAction(
          PlaybackState.CustomAction.Builder("stop", "Parar", R.drawable.morning_music_stop).build()
        )
        .setState(
          if (media.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
          media.currentPosition.toLong(),
          1f
        )
        .build()
    )
    refresh()
  }

  private fun release() {
    session?.release()
    session = null
    player?.release() ?: return
    player = null
    getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus)
  }

  private fun stop() {
    release()
    refresh()
  }

  private fun refresh() {
    val waiting = load(this).waiting(System.currentTimeMillis(), ZoneId.systemDefault())
    if (player == null && !waiting) {
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return
    }
    getSystemService(NotificationManager::class.java).notify(ID, build())
  }

  private fun channel() =
    NotificationChannel(CHANNEL, "Música de mañana", NotificationManager.IMPORTANCE_LOW).apply {
      description = "La canción que suena al desbloquear por la mañana."
      setShowBadge(false)
    }

  private fun build(): Notification {
    val open = PendingIntent.getActivity(
      this,
      0,
      packageManager.getLaunchIntentForPackage(packageName),
      PendingIntent.FLAG_IMMUTABLE
    )
    val builder = Notification.Builder(this, CHANNEL)
      .setSmallIcon(R.drawable.morning_music_icon)
      .setColor(Color.parseColor("#5eead4"))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setLocalOnly(true)
      .setShowWhen(false)
      .setContentIntent(open)
    val token = session?.sessionToken
      ?: return builder.setContentTitle("Música de mañana")
        .setContentText("Sonará al desbloquear con audio Bluetooth conectado.")
        .setCategory(Notification.CATEGORY_REMINDER)
        .build()
    return builder.setContentTitle(load(this).song)
      .setContentText("Música de mañana")
      .setCategory(Notification.CATEGORY_TRANSPORT)
      .setStyle(Notification.MediaStyle().setMediaSession(token))
      .build()
  }

  companion object {
    private const val CHANNEL = "morning-music"
    private const val ID = 4

    /** Lets [sync] leave a playing song alone after the window closes. */
    @Volatile private var player: MediaPlayer? = null

    private val defaults = Settings(false, LocalTime.of(5, 0), LocalTime.of(12, 0))

    private fun prefs(context: Context) =
      context.getSharedPreferences("morning-music", Context.MODE_PRIVATE)

    fun song(context: Context) = File(context.filesDir, "morning-music")

    fun load(context: Context): State {
      val p = prefs(context)
      return State(
        p.getString("settings", null)?.let(Settings::parse) ?: defaults,
        p.getString("song", null),
        p.getString("playedOn", null)?.let(LocalDate::parse)
      )
    }

    /** The editor's JS thread and the service's main thread both write the whole state. */
    @Synchronized
    fun update(context: Context, change: (State) -> State): State =
      change(load(context)).also { s ->
        check(
          prefs(context).edit()
            .putString("settings", s.settings.toJson().toString())
            .putString("song", s.song)
            .putString("playedOn", s.playedOn?.toString())
            .commit()
        )
      }

    /** Starts the service while the window waits for an unlock and sets the alarm for the next edge. */
    // Holds the same lock as update, so the last sync schedules from the newest state.
    @Synchronized
    fun sync(context: Context) {
      val now = System.currentTimeMillis()
      val zone = ZoneId.systemDefault()
      val state = load(context)
      val alarms = context.getSystemService(AlarmManager::class.java)
      val wake = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, MorningMusicReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
      )
      val next = state.nextChange(now, zone)
      when {
        next == null -> alarms.cancel(wake)

        alarms.canScheduleExactAlarms() ->
          alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wake)

        else -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wake)
      }
      val intent = Intent(context, MorningMusicService::class.java)
      if (state.waiting(now, zone)) {
        try {
          context.startForegroundService(intent)
        } catch (ex: IllegalStateException) {
          android.util.Log.e("MorningMusic", "Couldn't start the service", ex)
        }
      } else if (player == null) {
        context.stopService(intent)
      }
    }
  }
}
