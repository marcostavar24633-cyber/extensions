package com.projectmanagerpro

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class AutoClickTile : TileService() {
 override fun onStartListening() { super.onStartListening(); refresh() }
 private fun refresh() {
  qsTile?.apply {
   state=if(OverlayService.automationRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
   label="AutoClick Pro"
   if(Build.VERSION.SDK_INT>=29) subtitle=if(OverlayService.automationRunning) "Работает" else "Остановлено"
   updateTile()
  }
 }
 @android.annotation.TargetApi(26)
 @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
 @Suppress("DEPRECATION")
 private fun launchLegacy(intent:Intent) {
  // The Intent overload is supported only on Android 8–13.
  if(Build.VERSION.SDK_INT<34) startActivityAndCollapse(intent)
 }
 override fun onClick() {
  super.onClick()
  unlockAndRun {
   if(OverlayService.panelAvailable) {
    startService(Intent(this,OverlayService::class.java).setAction(if(OverlayService.automationRunning) "TILE_STOP" else "TILE_START"))
   } else {
    val intent=Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if(Build.VERSION.SDK_INT>=34) startActivityAndCollapse(PendingIntent.getActivity(this,42,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    else launchLegacy(intent)
   }
   refresh()
  }
 }
}
