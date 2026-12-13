package com.projectmanagerpro

/** Main-thread queue. A claimed command stays fixed until its receipt. */
class QuickCommands {
 data class Entry(val label:String,val payload:String)
 private val pending=ArrayDeque<Entry>()
 private var active:Entry?=null
 val size:Int get()=pending.size+if(active==null)0 else 1
 fun labels():List<String> = listOfNotNull(active?.label)+pending.map{it.label}
 fun enqueue(value:String,label:String="Команда"):Boolean {
  val command=value.trim()
  if(command.isEmpty() || command.length>16000 || size>=5 || active?.payload==command || pending.any{it.payload==command})return false
  pending.addLast(entry(label,command) ?: return false)
  return true
 }
 fun claim():String? {
  if(active==null)active=pending.removeFirstOrNull()
  return active?.payload
 }
 fun confirmed(){active=null}
 fun clear(){active=null;pending.clear()}
 companion object {
  fun entry(label:String,value:String):Entry? {
   val name=label.trim()
   val payload=value.trim()
   if(name.length !in 1..24 || name.any{it.isISOControl()} || payload.length !in 1..16000)return null
   return Entry(name,payload)
  }
  val presets=listOf("Статус","Прогресс","Продолжай","Проверь","Собирай")
 }
}
