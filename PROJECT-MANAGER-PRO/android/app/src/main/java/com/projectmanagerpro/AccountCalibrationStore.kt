package com.projectmanagerpro

import android.content.Context

/** One local structural snapshot per launcher slot. No chat identifiers, URLs or coordinates. */
internal class AccountCalibrationStore(context:Context){
 private val prefs=context.getSharedPreferences("account_calibration",Context.MODE_PRIVATE)
 fun save(slot:AccountSwitchPolicy.Slot,expected:String,result:AccountCalibration):Boolean{
  if(!result.recordable() || AccountSwitchPolicy.target(slot,expected)!=expected)return false
  // Reject incompatible observations before storing. Slot keys remain independent.
  if(AccountCalibration.restore(slot,result.result.name,result.editors,result.clickables,result.addressHints,result.sends)==null)return false
  val key=slot.name+"."
  return runCatching{
   prefs.edit().putString(key+"pkg",expected).putString(key+"result",result.result.name)
    .putInt(key+"editors",result.editors).putInt(key+"buttons",result.clickables)
    .putString(key+"originEvidence",result.origin.name).putInt(key+"address",result.addressHints).putInt(key+"send",result.sends).commit()
  }.getOrDefault(false)
 }
 fun read(slot:AccountSwitchPolicy.Slot,pwa:String?):AccountCalibration?=runCatching{
  val target=AccountSwitchPolicy.target(slot,pwa) ?: return null
  val key=slot.name+"."
  if(prefs.getString(key+"pkg",null)!=target)return null
  AccountCalibration.restore(slot,prefs.getString(key+"result",null),
   prefs.getInt(key+"editors",0),prefs.getInt(key+"buttons",0),prefs.getInt(key+"address",0),prefs.getInt(key+"send",0))
   ?.withOriginEvidence(AccountOriginEvidence.parse(prefs.getString(key+"originEvidence",null)))
 }.getOrNull()
 fun clear(slot:AccountSwitchPolicy.Slot):Boolean=runCatching{
  val prefix=slot.name+"."
  val edit=prefs.edit()
  prefs.all.keys.filter{it.startsWith(prefix)}.forEach{edit.remove(it)}
  edit.commit()
 }.getOrDefault(false)
 fun report(pwa:String?):String=AccountSwitchPolicy.Slot.values().joinToString("\n"){slot->
  slot.name+": "+(read(slot,pwa)?.report() ?: "нет снимка")
 }
}
