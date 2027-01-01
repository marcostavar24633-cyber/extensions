package com.projectmanagerpro

import android.content.Context
import android.content.Intent

/** Only local mailbox labels; excluded from OS backup and transfer; no credentials or mail access. */
internal class AccountMailStore(private val context:Context) {
 private val prefs=context.getSharedPreferences("account_mail",Context.MODE_PRIVATE)
 fun address(slot:AccountSwitchPolicy.Slot):String =
  AccountMailPolicy.normalize(prefs.getString(slot.name,"")).orEmpty()
 fun save(values:Map<AccountSwitchPolicy.Slot,String>):Boolean{
  if(values.keys!=AccountSwitchPolicy.Slot.values().toSet())return false
  val normalized=values.mapValues{AccountMailPolicy.normalize(it.value) ?: return false}
  return runCatching{
   val editor=prefs.edit()
   normalized.forEach{(slot,value)->if(value.isEmpty())editor.remove(slot.name) else editor.putString(slot.name,value)}
   editor.commit()
  }.getOrDefault(false)
 }
 private fun launchIntent():Intent?=context.packageManager.getLaunchIntentForPackage("com.google.android.gm")
  ?.takeIf{it.component?.packageName=="com.google.android.gm"}
 fun available():Boolean?=runCatching{launchIntent()!=null}.getOrNull()
 fun count()=AccountSwitchPolicy.Slot.values().count{AccountMailPolicy.configured(address(it))}
 fun statusReport()=AccountMailPolicy.status(count(),available())
 fun problems()=AccountMailPolicy.problems(count(),available())
 fun openGmail(slot:AccountSwitchPolicy.Slot):Boolean{
  if(!AccountMailPolicy.configured(address(slot)))return false
  return runCatching{
   val launch=launchIntent() ?: return false
   // Deliberately pass no email, headers, URI, account ID or message to Gmail.
   context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
   true
  }.getOrDefault(false)
 }
}
