package com.projectmanagerpro

import android.content.Context
import java.util.UUID

/** Default keeps both legacy preference files in place. Credentials are never copied. */
internal class Projects(private val context:Context) {
 private val index=context.getSharedPreferences("project_index",0)
 val id=index.getString("active","default") ?: "default"
 fun entries()=(index.getStringSet("ids",emptySet()).orEmpty()+"default").map{
  it to index.getString("name.$it","Основной").orEmpty()
 }.sortedBy{it.second.lowercase()}
 val name get()=entries().first{it.first==id}.second
 fun settings(base:String)=context.getSharedPreferences(file(base,id),0)
 fun select(key:String){
  require(entries().any{it.first==key})
  index.edit().putString("active",key).apply()
 }
 fun save(label:String,create:Boolean):Boolean {
  val key=if(create)UUID.randomUUID().toString() else id
  if(label.isBlank() || label.length>48 || entries().any{it.first!=key && it.second.equals(label,true)})return false
  index.edit().putStringSet("ids",entries().map{it.first}.toSet()+key)
   .putString("name.$key",label).putString("active",key).apply()
  return true
 }
 companion object {
  fun file(base:String,id:String)=if(id=="default")base else base+"_"+id
 }
}

internal fun safeCheck(snapshot:VerifiedProgress.Snapshot?):String {
 if(snapshot==null || !Regex("[a-fA-F0-9]{40}").matches(snapshot.sha))return "GitHub · нет данных. Проверьте ветку, сеть и права чтения."
 val ci=(snapshot.conclusion ?: snapshot.status)?.takeIf{it in setOf("success","failure","cancelled","queued","waiting","pending","in_progress","timed_out","skipped","neutral","action_required")} ?: "нет данных"
 return "GitHub · ветка доступна · SHA "+snapshot.sha.take(12)+" · CI "+ci
}

internal fun panelOffset(saved:Int,screen:Int,panel:Int)=saved.coerceIn(0,(screen-panel).coerceAtLeast(0))
