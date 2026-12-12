package com.projectmanagerpro

import android.os.Handler
import android.os.Looper

/** Adapter must verify readiness and never retry an uncertain submission. */
class SessionEngine(private val adapter: Adapter, private val settings: () -> Config, private val changed: (State) -> Unit) {
 data class Config(val command:String,val intervalSeconds:Int,val maxIterations:Int=1000)
 data class State(val running:Boolean=false,val completed:Int=0,val reason:String="")
 enum class Result { CONFIRMED, WAIT, BLOCKED, UNCERTAIN }
 interface Adapter { fun attempt(command:String):Result }
 private val handler=Handler(Looper.getMainLooper())
 private var state=State()
 private var waitStarted=0L
 private val tick=Runnable { step() }
 fun start() {
  if(state.running)return
  val c=settings()
  if(c.command.isBlank()){publish(State(reason="Пустая команда"));return}
  waitStarted=android.os.SystemClock.elapsedRealtime()
  publish(State(running=true));handler.post(tick)
 }
 fun stop(reason:String="Остановлено") {
  handler.removeCallbacks(tick);publish(state.copy(running=false,reason=reason))
 }
 private fun publish(next:State){state=next;changed(next)}
 private fun step(){
  if(!state.running)return
  val c=settings()
  if(c.command.isBlank()||state.completed>=c.maxIterations.coerceIn(1,1000)){stop("Лимит или пустая команда");return}
  val result=try{adapter.attempt(c.command)}catch(e:Exception){Result.UNCERTAIN}
  when(result){
   Result.CONFIRMED->{waitStarted=android.os.SystemClock.elapsedRealtime();publish(state.copy(completed=state.completed+1))}
   Result.WAIT->{if(android.os.SystemClock.elapsedRealtime()-waitStarted>900000L){stop("Истекло время ожидания");return}}
   Result.BLOCKED->{stop("Требуется вмешательство");return}
   Result.UNCERTAIN->{stop("Отправка не подтверждена");return}
  }
  if(state.running)handler.postDelayed(tick,if(result==Result.WAIT)1000L else c.intervalSeconds.coerceIn(1,3600)*1000L)
 }
}
