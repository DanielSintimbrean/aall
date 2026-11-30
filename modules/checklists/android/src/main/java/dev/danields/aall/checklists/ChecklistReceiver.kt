package dev.danields.aall.checklists

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Window edges, boots, updates and clock changes. */
class ChecklistReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) = ChecklistService.sync(context)
}
