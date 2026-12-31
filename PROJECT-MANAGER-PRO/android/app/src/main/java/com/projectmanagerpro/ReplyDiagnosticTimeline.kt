package com.projectmanagerpro

/** Local diagnostic history. Timestamps are monotonic milliseconds since
 * the first recorded event after creation or explicit history clear, not uptime
 * and not a measurement of assistant execution. Keep at most 40 snapshots. */
internal class ReplyDiagnosticTimeline {
 private val lines=ArrayDeque<String>()
 private var origin:Long?=null
 private var last=""
 fun clear(){
  lines.clear()
  origin=null
  last=""
 }
 fun record(now:Long,value:String){
  if(value==last)return
  last=value
  val start=origin ?: now.also{origin=it}
  val relative=(now-start).coerceAtLeast(0L)
  if(lines.size>=40)lines.removeFirst()
  lines.addLast("+$relative ms · $value")
 }
 fun report()=lines.joinToString("\n---\n")
}
