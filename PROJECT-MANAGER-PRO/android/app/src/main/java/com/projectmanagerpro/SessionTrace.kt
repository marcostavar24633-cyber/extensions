package com.projectmanagerpro

/** Local session status only. No command, page URL, accessibility tree or reply. */
class SessionTrace {
 private val lines=java.util.ArrayDeque<String>()
 private var start=0L
 private var last=""
 fun begin(now:Long,mode:String){
  lines.clear()
  start=now
  last=""
  record(now,"Старт · $mode")
 }
 fun record(now:Long,status:String){
  if(status.isBlank() || last==status)return
  last=status
  if(lines.size>=24)lines.removeFirst()
  lines.addLast("${(now-start)/1000} с · $status")
 }
 fun report()=lines.joinToString("\n")
}
