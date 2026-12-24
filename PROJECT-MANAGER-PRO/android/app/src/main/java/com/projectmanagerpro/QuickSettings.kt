package com.projectmanagerpro

import android.content.SharedPreferences

class QuickSettings(private val prefs:SharedPreferences){
 var visible:Boolean
  get()=prefs.getBoolean("quickVisible",true)
  set(value){prefs.edit().putBoolean("quickVisible",value).apply()}

 fun read(index:Int):QuickCommands.Entry {
  val fallback=QuickCommands.presets[index]
  return QuickCommands.entry(prefs.getString("quickLabel$index",fallback).orEmpty(),
   prefs.getString("quickCommand$index",fallback).orEmpty()) ?: QuickCommands.Entry(fallback,fallback)
 }
 fun save(index:Int,label:String,value:String):Boolean {
  if(index !in QuickCommands.presets.indices)return false
  val item=QuickCommands.entry(label,value) ?: return false
  prefs.edit().putString("quickLabel$index",item.label).putString("quickCommand$index",item.payload).apply()
  return true
 }
 fun restore(){
  val edit=prefs.edit()
  for(i in QuickCommands.presets.indices)edit.remove("quickLabel$i").remove("quickCommand$i")
  edit.apply()
 }
}
