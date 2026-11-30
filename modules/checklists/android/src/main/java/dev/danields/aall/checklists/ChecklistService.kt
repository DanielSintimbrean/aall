package dev.danields.aall.checklists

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
import android.graphics.PixelFormat
import android.media.AudioManager
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import dev.danields.aall.checklists.core.Checklist
import dev.danields.aall.checklists.core.Due
import dev.danields.aall.checklists.core.Run
import dev.danields.aall.checklists.core.State
import java.time.ZoneId

/** Runs while a checklist window is open, to catch the first unlock and keep the checklist over the screen until it's done. */
class ChecklistService : Service() {
  private val unlock = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      update(context) { it.unlocked(System.currentTimeMillis(), ZoneId.systemDefault()) }
      refresh()
    }
  }
  private val callChanged = AudioManager.OnModeChangedListener { refresh() }
  private var overlay: View? = null
  private var overlayKey: String? = null

  override fun onCreate() {
    super.onCreate()
    registerReceiver(unlock, IntentFilter(Intent.ACTION_USER_PRESENT))
    getSystemService(AudioManager::class.java).addOnModeChangedListener(mainExecutor, callChanged)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    getSystemService(NotificationManager::class.java).createNotificationChannel(channel())
    startForeground(ID, build(this, null), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    refresh()
    return START_STICKY
  }

  override fun onDestroy() {
    unregisterReceiver(unlock)
    getSystemService(AudioManager::class.java).removeOnModeChangedListener(callChanged)
    hide()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?) = null

  private fun refresh() {
    val now = System.currentTimeMillis()
    val state = load(this).settled(now)
    val due = state.pending(now)
    val waiting = state.waiting(now, ZoneId.systemDefault())
    if (due == null && waiting == null) {
      hide()
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return
    }
    getSystemService(NotificationManager::class.java).notify(ID, build(this, due, waiting))
    // A call's screen sits under the overlay, so the checklist steps aside while a call rings or runs.
    val inCall = getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
    if (due != null && !inCall && Settings.canDrawOverlays(this)) show(due) else hide()
  }

  private fun show(due: Due) {
    val key = "${due.checklist.id}|${due.run.until}|${due.checklist.items}"
    if (overlay != null && key == overlayKey) return
    hide()
    val view = ChecklistScreen(this, due, onToggle = { item ->
      val run = update(this) { it.toggled(due.checklist.id, item) }.runs
        .first { it.id == due.run.id && it.until == due.run.until }
      getSystemService(NotificationManager::class.java)
        .notify(ID, build(this, Due(due.checklist, run)))
    }, onFinish = {
      hide()
      refresh()
    }).build()
    getSystemService(WindowManager::class.java).addView(
      view,
      WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.OPAQUE
      ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
      }
    )
    overlay = view
    overlayKey = key
  }

  private fun hide() {
    overlay?.let { getSystemService(WindowManager::class.java).removeView(it) }
    overlay = null
    overlayKey = null
  }

  private fun channel() =
    NotificationChannel(CHANNEL, "Checklists", NotificationManager.IMPORTANCE_LOW).apply {
      description = "La checklist que toca al desbloquear."
      setShowBadge(false)
    }

  companion object {
    private const val CHANNEL = "checklists"
    private const val ID = 3

    private fun prefs(context: Context) =
      context.getSharedPreferences("checklists", Context.MODE_PRIVATE)

    fun load(context: Context): State {
      val p = prefs(context)
      return State(
        Checklist.parseList(p.getString("checklists", "[]")!!),
        Run.parseList(p.getString("runs", "[]")!!)
      )
    }

    /** The editor's JS thread and the service's main thread both write the whole state. */
    @Synchronized
    fun update(context: Context, change: (State) -> State): State =
      change(load(context)).also { save(context, it) }

    private fun save(context: Context, state: State) {
      check(
        prefs(context).edit()
          .putString("checklists", Checklist.listJson(state.checklists))
          .putString("runs", Run.listJson(state.runs))
          .commit()
      )
    }

    /** Starts or stops the service for the window open now and sets the alarm for the next edge. */
    fun sync(context: Context) {
      val now = System.currentTimeMillis()
      val zone = ZoneId.systemDefault()
      val state = update(context) { it.settled(now) }
      val alarms = context.getSystemService(AlarmManager::class.java)
      val wake = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, ChecklistReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
      )
      val next = state.nextChange(now, zone)
      when {
        next == null -> alarms.cancel(wake)

        alarms.canScheduleExactAlarms() ->
          alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wake)

        else -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wake)
      }
      val intent = Intent(context, ChecklistService::class.java)
      if (state.pending(now) != null || state.waiting(now, zone) != null) {
        try {
          context.startForegroundService(intent)
        } catch (ex: IllegalStateException) {
          android.util.Log.e("Checklists", "Couldn't start the checklist service", ex)
        }
      } else {
        context.stopService(intent)
      }
    }

    private fun build(context: Context, due: Due?, waiting: Checklist? = null): Notification {
      val open = PendingIntent.getActivity(
        context,
        0,
        context.packageManager.getLaunchIntentForPackage(context.packageName),
        PendingIntent.FLAG_IMMUTABLE
      )
      val (title, text) = when {
        due != null ->
          due.checklist.title to
            "${due.run.checked.count {
              it in due.checklist.items
            }} de ${due.checklist.items.size} hechas"

        waiting != null -> waiting.title to "Aparecerá al desbloquear el móvil."

        else -> "Checklists" to ""
      }
      return Notification.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.checklists_icon)
        .setColor(Color.parseColor("#5eead4"))
        .setContentTitle(title)
        .setContentText(text)
        .setCategory(Notification.CATEGORY_REMINDER)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setLocalOnly(true)
        .setShowWhen(false)
        .setContentIntent(open)
        .build()
    }
  }
}
