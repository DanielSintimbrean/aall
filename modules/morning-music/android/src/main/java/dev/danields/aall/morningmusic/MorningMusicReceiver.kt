package dev.danields.aall.morningmusic

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Window edges, boots, updates and clock changes. */
class MorningMusicReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) = MorningMusicService.sync(context)
}
