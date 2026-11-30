package dev.danields.aall.checklists

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dev.danields.aall.checklists.core.Checklist
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import org.json.JSONArray
import org.json.JSONObject

class ChecklistsModule : Module() {
  private val context get() = requireNotNull(appContext.reactContext)

  override fun definition() = ModuleDefinition {
    Name("Checklists")
    Function("load") {
      ChecklistService.sync(context)
      JSONObject()
        .put("checklists", JSONArray(Checklist.listJson(ChecklistService.load(context).checklists)))
        .put("overlay", Settings.canDrawOverlays(context))
        .put(
          "notifications",
          context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        )
        .put("alarms", context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms())
        .toString()
    }
    Function("save") { raw: String ->
      val checklists = Checklist.parseList(raw)
      ChecklistService.update(context) { it.copy(checklists = checklists) }
      ChecklistService.sync(context)
    }
    Function("openSettings") { kind: String ->
      val app = Uri.parse("package:${context.packageName}")
      val intent = when (kind) {
        "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app)

        "alarms" -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)

        else -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
          .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      }
      context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }
}
