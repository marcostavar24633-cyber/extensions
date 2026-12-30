package com.projectmanagerpro

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/** User-selected file transfer; never inspect credential, session or chat data. */
internal class SettingsTransferStore(private val context:Context) {
 private val global=context.getSharedPreferences("overlay",0)
 private val index=context.getSharedPreferences("project_index",0)
 fun snapshot():SettingsTransfer.Backup {
  val projects=Projects(context)
  val rows=projects.entries()
  require(rows.size<=SettingsTransfer.MAX_PROFILES)
  return SettingsTransfer.Backup(rows.indexOfFirst{it.first==projects.id},SettingsTransfer.select(true,global.all),
   rows.map{(id,name)->SettingsTransfer.Profile(name,SettingsTransfer.select(false,
    context.getSharedPreferences(Projects.file("overlay",id),0).all))})
 }
 private fun SharedPreferences.Editor.values(data:Map<String,Any>):SharedPreferences.Editor{
  for((k,v) in data)when(v){
   is String->putString(k,v)
   is Boolean->putBoolean(k,v)
   is Int->putInt(k,v)
   else->error("Unsupported setting")
  }
  return this
 }
 fun restore(input:SettingsTransfer.Backup):Int{
  // Validate again even for direct callers before any write.
  val b=SettingsTransfer.decode(SettingsTransfer.encode(input))
  val existing=Projects(context).entries()
  require(existing.size+b.profiles.size<=SettingsTransfer.MAX_PROFILES)
  val names=SettingsTransfer.copyNames(existing.map{it.second},b.profiles.map{it.name})
  val keys=names.map{UUID.randomUUID().toString()}
  val oldGlobal=global.all.filterKeys{it in b.panel}
  val created=mutableListOf<String>()
  var globalTouched=false
  var indexTouched=false
  val oldIds=index.getStringSet("ids",emptySet()).orEmpty().toSet()
  val oldActive=index.getString("active","default")?:"default"
  try{
   for(i in keys.indices){
    val file=Projects.file("overlay",keys[i])
    val target=context.getSharedPreferences(file,0)
    check(target.all.isEmpty())
    created.add(file)
    check(target.edit().values(SettingsTransfer.restoredValues(b.profiles[i])).commit())
   }
   globalTouched=true
   check(global.edit().values(b.panel).commit())
   val edit=index.edit().putStringSet("ids",oldIds+keys).putString("active",keys[b.active])
   keys.forEachIndexed{i,key->edit.putString("name.$key",names[i])}
   indexTouched=true
   check(edit.commit())
   return keys.size
  }catch(e:Exception){
   if(indexTouched){
    val edit=index.edit().putStringSet("ids",oldIds).putString("active",oldActive)
    keys.forEach{edit.remove("name.$it")}
    edit.commit()
   }
   if(globalTouched){
    val edit=global.edit()
    b.panel.keys.forEach{edit.remove(it)}
    edit.values(oldGlobal.mapNotNull{(k,v)->v?.let{k to it}}.toMap()).commit()
   }
   created.forEach{context.deleteSharedPreferences(it)}
   throw e
  }
 }
}
