package com.projectmanagerpro

/** Local, monotonic gate for native WebView scrolling. The caller supplies
 * SystemClock.elapsedRealtime(); nothing here schedules input or reads the DOM. */
internal class ScrollIdleGate(private val idleMs:Long=10_000L){
 private var context:String?=null
 private var lastActivity=0L
 private var touching=false

 fun reset(now:Long){
  context=null
  lastActivity=now
  touching=false
 }
 fun touch(now:Long,held:Boolean){
  touching=held
  lastActivity=now
 }
 fun activity(now:Long){lastActivity=now}

 /** A null context suspends the timer. A different chat requires fresh idle time. */
 fun ready(chat:String?,now:Long):Boolean{
  if(chat==null||chat!=context){
   context=chat
   lastActivity=now
   return false
  }
  return !touching&&now>=lastActivity&&now-lastActivity>=idleMs
 }
}
