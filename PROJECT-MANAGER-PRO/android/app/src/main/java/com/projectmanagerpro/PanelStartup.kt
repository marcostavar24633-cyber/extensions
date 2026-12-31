package com.projectmanagerpro

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.*
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

internal fun Context.accessEnabled():Boolean {
 val expected=ComponentName(this,AutomationAccessibility::class.java)
 return getSystemService(AccessibilityManager::class.java)
  .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
  .any{ComponentName.unflattenFromString(it.id.orEmpty())==expected}
}

internal fun Context.startPanel(action:String?=null):Boolean=try {
 startForegroundService(Intent(this,OverlayService::class.java).setAction(action))!=null
}catch(e:RuntimeException){false}

class PanelStartup:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
  if(intent.action!=Intent.ACTION_BOOT_COMPLETED && intent.action!=Intent.ACTION_MY_PACKAGE_REPLACED)return
  val prefs=context.getSharedPreferences("overlay",Context.MODE_PRIVATE)
  if(!prefs.getBoolean("restorePanel",false) || !Settings.canDrawOverlays(context))return
  // Accessibility may still be binding after boot. Only open a stopped panel.
  prefs.edit().putBoolean("startupBlocked",!context.startPanel()).apply()
 }
}
