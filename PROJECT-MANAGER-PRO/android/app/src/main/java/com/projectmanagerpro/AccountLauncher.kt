package com.projectmanagerpro

import android.content.Context
import android.content.Intent

/** Only user-selected launcher destinations; no account tokens or browser contents. */
internal class AccountLauncher(private val context:Context) {
 private val prefs=context.getSharedPreferences("account_launcher",Context.MODE_PRIVATE)
 var pwa:String?
  get()=prefs.getString("pwaPackage",null)?.takeIf{AccountSwitchPolicy.webApk(it)}
  set(value){require(value==null || AccountSwitchPolicy.webApk(value));prefs.edit().putString("pwaPackage",value).apply()}
 var expanded:Boolean
  get()=prefs.getBoolean("expanded",false)
  set(value){prefs.edit().putBoolean("expanded",value).apply()}
 fun candidates():List<Pair<String,String>> {
  val query=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
  return context.packageManager.queryIntentActivities(query,0)
   .filter{AccountSwitchPolicy.webApk(it.activityInfo.packageName)}
   .map{it.activityInfo.packageName to it.loadLabel(context.packageManager).toString().take(80)}
   .distinctBy{it.first}.sortedBy{it.second.lowercase()}
 }
 /** Read-only availability check. A resolved launcher does not prove installation session or origin. */
 fun availability(slot:AccountSwitchPolicy.Slot):AccountSwitchDiagnostics.Availability {
  val pkg=AccountSwitchPolicy.target(slot,pwa) ?: return AccountSwitchDiagnostics.Availability.UNCONFIGURED
  return try {
   val intent=context.packageManager.getLaunchIntentForPackage(pkg)
   if(intent?.component?.packageName==pkg)AccountSwitchDiagnostics.Availability.AVAILABLE
   else AccountSwitchDiagnostics.Availability.UNAVAILABLE
  }catch(_:RuntimeException){AccountSwitchDiagnostics.Availability.UNKNOWN}
 }
 fun launch(slot:AccountSwitchPolicy.Slot):Boolean {
  val pkg=AccountSwitchPolicy.target(slot,pwa) ?: return false
  return try {
   val intent=context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
   if(intent.component?.packageName!=pkg)return false
   context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
   true
  }catch(_:RuntimeException){false}
 }
}
