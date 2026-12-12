package com.projectmanagerpro

import android.os.Handler
import android.os.Looper

/** Adapter must verify readiness and never retry an uncertain submission. */
class SessionEngine(private val adapter: Adapter, private val settings: () -> Config, private val changed: (State) -> Unit,
 private val clock:()->Long={android.os.SystemClock.elapsedRealtime()},
 private val schedule:(Runnable,Long)->Unit={r,d->Handler(Looper.getMainLooper()).postDelayed(r,d)}) {
 data class Config(val command:String,val intervalSeconds:Int,val maxIterations:Int=1000,val antiStuck:Boolean=true,val repeatThreshold:Int=3,val autoConfirm:Boolean=false)
 data class State(val running:Boolean=false,val completed:Int=0,val reason:String="",val remainingSeconds:Int=0)
 enum class Result { CONFIRMED, WAIT, BLOCKED, UNCERTAIN }
 interface Adapter { fun attempt(command:String):Result; fun completedResponse():String?=null; fun responseBusy():Boolean=false; fun problem():String?=null; fun editing():Boolean=false }
 private val antiStuck=AntiStuckEngine()
 private var responseDue=false
 private var nextCommand:String?=null
 private var generation=0
 private fun later(delay:Long){
  val token=generation
  schedule(Runnable{if(token==generation)try{step()}catch(e:Exception){stop("Ошибка проверки окна")}},delay)
 }
 private var state=State()
 private var waitStarted=0L
 private var lastConfirmed:Long?=null

 fun start() {
  if(state.running)return
  val c=settings()
  if(c.command.isBlank()){publish(State(reason="Пустая команда"));return}
  antiStuck.reset();responseDue=false;nextCommand=null
  lastConfirmed=null
  waitStarted=clock()
  publish(State(running=true));later(0)
 }
 fun stop(reason:String="Остановлено") {
  generation++;publish(state.copy(running=false,reason=reason,remainingSeconds=0))
 }
 private fun publish(next:State){state=next;changed(next)}
 private fun step(){
  if(!state.running)return
  val c=settings()
  if(adapter.editing()){publish(state.copy(reason="Редактирование",remainingSeconds=0));later(500);return}
  adapter.problem()?.let{stop(it);return}
  if(!responseDue && (c.command.isBlank()||state.completed>=c.maxIterations)){stop("Лимит или пустая команда");return}
  val now=clock()
  val remaining=lastConfirmed?.let{(it+c.intervalSeconds.coerceIn(1,3600)*1000L-now).coerceAtLeast(0L)} ?: 0L
  if(!responseDue && remaining>0){publish(state.copy(remainingSeconds=((remaining+999)/1000).toInt(),reason="Интервал"));later(minOf(1000L,remaining));return}
  if(state.remainingSeconds!=0)publish(state.copy(remainingSeconds=0,reason=""))
  if(responseDue && adapter.responseBusy()){
   if(now-waitStarted>900000L){stop("Истекло время ожидания ответа");return}
   publish(state.copy(reason="Ожидание ответа"));later(1000L);return
  }
  if(responseDue){
   val response=adapter.completedResponse()
   if(response==null){if(now-waitStarted>900000L){stop("Ответ не подтверждён");return};publish(state.copy(reason="Ожидание подтверждения ответа"));later(1000L);return}
   run {
    responseDue=false
    run {
     val decision=antiStuck.evaluate(response,c.repeatThreshold,c.autoConfirm,c.antiStuck)
     if(decision.stop!=null){stop(decision.stop);return}
     nextCommand=decision.command
     if(decision.note.isNotBlank())publish(state.copy(reason=decision.note))
    }
   }
   if(state.completed>=c.maxIterations){stop("Завершено");return}
   lastConfirmed=now;waitStarted=now;later(1000L);return
  }
  val result=try{adapter.attempt(nextCommand?.takeIf{if(it=="Да, продолжай") c.autoConfirm else c.antiStuck} ?: c.command)}catch(e:Exception){Result.UNCERTAIN}
  when(result){
   Result.CONFIRMED->{nextCommand=null;responseDue=true;waitStarted=clock();lastConfirmed=null;publish(state.copy(completed=state.completed+1,reason=""))}
   Result.WAIT->{if(clock()-waitStarted>900000L){stop("Истекло время ожидания");return}}
   Result.BLOCKED->{stop("Требуется вмешательство");return}
   Result.UNCERTAIN->{stop("Отправка не подтверждена");return}
  }
  if(state.running)later(1000L)
 }
}
