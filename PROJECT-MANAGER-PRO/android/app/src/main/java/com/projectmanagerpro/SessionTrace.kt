package com.projectmanagerpro

/** Local session status only. No command, page URL, accessibility tree or reply. */
class SessionTrace(private val version:String="—") {
 private var sessionId=""
 private var exportId=0
 fun clear(){
  lines.clear()
  last=""
 }
 fun title()="AutoClick Pro "+version+" · "+if(sessionId.isEmpty())"нет запуска" else "сеанс №"+sessionId
 fun export():String {
  exportId++
  return title()+" · отчёт "+exportId+"\n"+report().ifEmpty{"Нет событий"}
 }
 private val lines=java.util.ArrayDeque<String>()
 private var start=0L
 private var last=""
 fun begin(now:Long,mode:String){
  clear()
  sessionId=java.util.UUID.randomUUID().toString().take(8)
  exportId=0
  start=now
  record(now,"Старт · $mode")
 }
 fun record(now:Long,status:String){
  if(sessionId.isEmpty() || status.isBlank() || last==status)return
  last=status
  if(lines.size>=200)lines.removeFirst()
  lines.addLast("${(now-start)/1000} с · $status")
 }
 fun report()=lines.joinToString("\n")
}
