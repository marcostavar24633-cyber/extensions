package com.projectmanagerpro
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class AutomationAccessibility : AccessibilityService() {
 companion object {
  var instance: AutomationAccessibility? = null
   private set
 }
 override fun onServiceConnected(){super.onServiceConnected();instance=this}
 override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
 override fun onInterrupt() {}
 override fun onDestroy(){if(instance===this)instance=null;super.onDestroy()}
 fun activeSupportedPackage():String? {
  val root=rootInActiveWindow ?: return null
  return root.packageName?.toString()?.takeIf{it=="com.openai.chatgpt"||it=="com.android.chrome"}
 }
}
