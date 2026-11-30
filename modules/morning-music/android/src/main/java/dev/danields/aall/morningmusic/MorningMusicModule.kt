package dev.danields.aall.morningmusic

import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import dev.danields.aall.morningmusic.core.Settings as MusicSettings
import expo.modules.kotlin.Promise
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import java.io.File
import org.json.JSONObject

class MorningMusicModule : Module() {
  private val context get() = requireNotNull(appContext.reactContext)
  private var picking: Promise? = null

  override fun definition() = ModuleDefinition {
    Name("MorningMusic")
    Function("load") {
      MorningMusicService.sync(context)
      val state = MorningMusicService.load(context)
      JSONObject()
        .put("settings", state.settings.toJson())
        .put("song", state.song ?: JSONObject.NULL)
        .put(
          "notifications",
          context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        )
        .put("alarms", context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms())
        .toString()
    }
    Function("save") { raw: String ->
      val settings = MusicSettings.parse(raw)
      MorningMusicService.update(context) { it.copy(settings = settings) }
      MorningMusicService.sync(context)
    }
    AsyncFunction("pick") { promise: Promise ->
      picking?.resolve(null)
      picking = promise
      val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("audio/mpeg")
      appContext.throwingActivity.startActivityForResult(intent, PICK)
    }
    OnActivityResult { _, payload ->
      if (payload.requestCode != PICK) return@OnActivityResult
      val promise = picking ?: return@OnActivityResult
      picking = null
      val uri = payload.data?.data
      if (payload.resultCode != Activity.RESULT_OK || uri == null) {
        promise.resolve(false)
        return@OnActivityResult
      }
      // A cloud provider may download the file while it's read.
      Thread {
        try {
          keep(uri)
          promise.resolve(true)
        } catch (ex: Exception) {
          promise.reject("ERR_PICK", "Couldn't copy the song", ex)
        }
      }.start()
    }
    Function("openSettings") { kind: String ->
      val intent = when (kind) {
        "alarms" -> Intent(
          Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
          Uri.parse("package:${context.packageName}")
        )

        else -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
          .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      }
      context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }

  /** Copies the song into aall, so it still plays after the original moves or its grant expires. */
  @Synchronized
  private fun keep(uri: Uri) {
    val resolver = context.contentResolver
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
      ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Canción"
    val song = MorningMusicService.song(context)
    val partial = File(song.path + ".part")
    requireNotNull(resolver.openInputStream(uri)).use { input ->
      partial.outputStream().use { input.copyTo(it) }
    }
    check(partial.renameTo(song))
    MorningMusicService.update(context) { it.copy(song = name) }
    MorningMusicService.sync(context)
  }

  private companion object {
    const val PICK = 0x6d75
  }
}
