package com.projectmanagerpro

/** Main-thread queue. A claimed command stays fixed until its receipt. */
class QuickCommands {
 private val pending=ArrayDeque<String>()
 private var active:String?=null
 val size:Int get()=pending.size+if(active==null)0 else 1
 fun enqueue(value:String):Boolean {
  val command=value.trim()
  if(command.isEmpty() || command.length>16000 || size>=5 || active==command || pending.contains(command))return false
  pending.addLast(command)
  return true
 }
 fun claim():String? {
  if(active==null)active=pending.removeFirstOrNull()
  return active
 }
 fun confirmed(){active=null}
 fun clear(){active=null;pending.clear()}
 companion object {
  val presets=listOf("Статус","Прогресс","Продолжай","Проверь","Собирай")
 }
}
