package com.projectmanagerpro

import android.os.Handler
import android.os.Looper

/** Adapter must verify readiness and never retry an uncertain submission. */
class SessionEngine(private val adapter: Adapter, private val settings: () -> Config, private val changed: (State) -> Unit,
 private val clock:()->Long={android.os.SystemClock.elapsedRealtime()},
 private val schedule:(Runnable,Long)->Unit={r,d->Handler(Looper.getMainLooper()).postDelayed(r,d)}) {
 data class Config(val command:String,val intervalSeconds:Int,val maxIterations:Int=1000,val antiStuck:Boolean=true,val repeatThreshold:Int=3,val autoConfirm:Boolean=false,val first:String="",val second:String="",val sendPollMs:Int=1000,val quickPollMs:Int=1000,val stallLimit:Int=5,
  val infinity:Boolean=false,val cycleSeconds:Int=60,val github:Boolean=false,
  val commands:List<String> = emptyList(),val ciWaitSeconds:Int=0)
 data class State(val running:Boolean=false,val completed:Int=0,val reason:String="",val remainingSeconds:Int=0,val stalls:Int=0,val level:Int=0,val cycle:Int=1,val stallReason:String="")
 enum class Result { CONFIRMED, WAIT, BLOCKED, UNCERTAIN }
 sealed interface Rollover { data object None:Rollover; data object Waiting:Rollover; data class Ready(val handoff:String):Rollover; data class Blocked(val reason:String):Rollover }
 interface Adapter { fun refreshFiles(done:()->Unit){done()}; fun interruptObservation(){}; fun rollover():Rollover=Rollover.None; fun intervalProblem():String?=null; fun recoverableIntervalProblem(reason:String):Boolean=false; fun transientFocus():Boolean=false; fun progress():String?=null; fun attempt(command:String):Result; fun completedResponse():String?=null; fun problem():String?=null; fun editing():Boolean=false }
 private val quick=QuickCommands()
 private var inFlight:String?=null
 private var quickFlight=false
 private var quickResponse=false
 private var quickPausedAt:Long?=null
 private var quickSavedAnchor:Long?=null
 fun quickLabels()=quick.labels()
 fun mainRunning()=state.running && !quickOnly
 private var quickOnly=false
 fun enqueueQuick(command:String,label:String="Команда"):Boolean {
  if(!quick.enqueue(command,label))return false
  if(!state.running)begin(true)
  else if(state.remainingSeconds>0 && lastConfirmed!=null && !responseDue &&
    inFlight==null && !checking && !baselinePending && rolloverSince==null &&
    handoffCommand==null && (nextCommand==null || correctionStep>0)){
   // Replace the idle countdown poll with a zero-delay wake. Do not accelerate
   // a pending send or the cadence that confirms a completed response.
   later(0L)
  }
  return true
 }
 private val antiStuck=AntiStuckEngine()
 private var ciObservedAt:Long?=null
 private var ciActive=false
 private var observedHead:VerifiedProgress.Snapshot?=null
 private var baselinePending=false
 private var pendingReply:String?=null
 private var checking=false
 private var cyclePause=false
 private var turnBase:VerifiedProgress.Snapshot?=null
 private var changedHead:String?=null
 internal fun observeGitHub(snapshot:VerifiedProgress.Snapshot?):Boolean {
  if(!state.running)return false
  baselinePending=false
  val changed=changedFiles(observedHead,snapshot)
  if(changed)changedHead=snapshot?.sha
  else if(snapshot?.sha!=changedHead || observedHead?.repository!=snapshot?.repository || observedHead?.branch!=snapshot?.branch)changedHead=null
  observedHead=snapshot
  ciObservedAt=if(snapshot==null)null else clock()
  ciActive=snapshot?.status in setOf("queued","in_progress","waiting","pending")
  return changed
 }
 private fun activeCi(now:Long)=ciActive && ciObservedAt?.let{now-it in 0L..90000L}==true
 private var intervalNote="Интервал"
 private var correctionStep=0
 private var responseDue=false
 private var nextCommand:String?=null
 private var lostSince:Long?=null
 private var intervalLostSince:Long?=null
 private var generation=0
 private var stepTicket=0L
 private var rolloverSince:Long?=null
 private var handoffCommand:String?=null
 private fun later(delay:Long){
  val token=generation
  val ticket=++stepTicket
  schedule(Runnable{if(token==generation && ticket==stepTicket)try{step()}catch(e:Exception){stop("Ошибка проверки окна")}},delay)
 }
 private var state=State()
 private var waitStarted=0L
 private var lastConfirmed:Long?=null

 fun start() {
  if(state.running)return
  val c=settings()
  if(c.command.isBlank()){publish(State(reason="Пустая команда"));return}
  quick.clear()
  begin(false)
 }
 private fun begin(standalone:Boolean){
  pendingReply=null;checking=false;cyclePause=false
  turnBase=null;ciObservedAt=null;ciActive=false;observedHead=null;changedHead=null
  baselinePending=!standalone && settings().github && settings().antiStuck
  quickOnly=standalone
  inFlight=null;quickFlight=false;quickResponse=false;quickPausedAt=null;quickSavedAnchor=null
  lostSince=null;intervalLostSince=null;rolloverSince=null;handoffCommand=null
  antiStuck.reset();correctionStep=0;responseDue=false;nextCommand=null
  lastConfirmed=null
  waitStarted=clock()
  publish(State(running=true,completed=if(standalone)state.completed else 0));later(0)
 }
 fun stop(reason:String="Остановлено") {
  quick.clear();inFlight=null;quickFlight=false;quickResponse=false;quickPausedAt=null;quickSavedAnchor=null
  pendingReply=null;generation++;publish(state.copy(running=false,reason=reason,remainingSeconds=0))
 }
 private fun publish(next:State){state=next.copy(stalls=antiStuck.stalls,level=antiStuck.level,cycle=antiStuck.cycle,stallReason=antiStuck.reason);changed(state)}
 private fun iterationLimitReached(c:Config)=!(c.antiStuck && c.infinity) && state.completed>=c.maxIterations
 private fun intervalSeconds(c:Config):Int {
  val delay=if(cyclePause && correctionStep>0 && c.infinity && c.antiStuck)c.cycleSeconds else c.intervalSeconds
  return effectiveSessionDelay(delay,c.ciWaitSeconds,activeCi(clock()))
 }
 private fun step(){
  if(!state.running)return
  val c=settings()
  if(adapter.editing()){
   if(responseDue)adapter.interruptObservation()
   publish(state.copy(reason="Редактирование",remainingSeconds=0))
   later(500);return
  }
  if(!c.antiStuck && (correctionStep>0 || antiStuck.stalls>0)){
   antiStuck.reset(false)
   if(correctionStep>0)nextCommand=null
   correctionStep=0
   intervalNote="Интервал"
  }
  if(pendingReply==null && !quickOnly && !iterationLimitReached(c) && handoffCommand==null && inFlight==null && !quickResponse){
   when(val transition=adapter.rollover()){
    Rollover.None->{if(rolloverSince!=null){stop("Переход в новый чат не подтверждён");return}}
    Rollover.Waiting->{
     val now=clock();val since=rolloverSince ?: now.also{rolloverSince=it}
     if(now-since>=60000L){stop("Не удалось подтвердить новый чат");return}
     publish(state.copy(reason="Переход в новый чат",remainingSeconds=0));later(1000L);return
    }
    is Rollover.Blocked->{stop(transition.reason);return}
    is Rollover.Ready->{
     if(rolloverSince==null || transition.handoff.isBlank()){stop("Переход не подтверждён");return}
     rolloverSince=null;handoffCommand=transition.handoff
     responseDue=false;lastConfirmed=null;intervalLostSince=null;lostSince=null
     nextCommand=null;correctionStep=0;intervalNote="Интервал";waitStarted=clock()
    }
   }
  }
  val problem=adapter.problem()
  if(problem!=null){
   if(adapter.transientFocus()){
    if(responseDue)adapter.interruptObservation()
    val time=clock()
    val since=lostSince ?: time.also{lostSince=it}
    if(time-since<60000L){
     publish(state.copy(reason=problem,remainingSeconds=0));later(250);return
    }
    stop("Фокус не вернулся за 60 с. Проверьте привязанный чат");return
   }
   stop(problem);return
  }
  lostSince?.let{since->
   // An ongoing reply outage already covers this pause.
   if(intervalLostSince==null)lastConfirmed=lastConfirmed?.plus(clock()-since)
  }
  lostSince=null
  if(!responseDue && quickOnly && quick.size==0){stop("Быстрые команды выполнены");return}
  if(!responseDue && !quickOnly && (c.command.isBlank()||iterationLimitReached(c))){
   if(quick.size==0 || inFlight!=null || handoffCommand!=null || nextCommand!=null){stop("Лимит или пустая команда");return}
   quickOnly=true
  }
  val now=clock()
  if(baselinePending && now-waitStarted<30000L){
   publish(state.copy(reason="GitHub · исходное состояние файлов"))
   later(500);return
  }
  baselinePending=false
  val interval=intervalSeconds(c)
  if(!c.infinity && c.antiStuck && correctionStep>0 && antiStuck.stalls>=c.stallLimit && inFlight==null){
   stop("Антитупик · достигнут лимит");return
  }
  val remaining=lastConfirmed?.let{(it+interval*1000L-now).coerceAtLeast(0L)} ?: 0L
  if(!responseDue && inFlight==null && lastConfirmed!=null){
   val issue=adapter.intervalProblem()
   if(issue!=null){
    if(!adapter.recoverableIntervalProblem(issue)){stop(issue);return}
    val since=intervalLostSince ?: now.also{intervalLostSince=it}
    if(now-since>=60000L){stop(issue);return}
    publish(state.copy(reason=issue+" · ожидание восстановления",remainingSeconds=0))
    later(1000L);return
   }
   val unavailableSince=intervalLostSince
   if(unavailableSince!=null){
    intervalLostSince=null
    // Pause only the unavailable portion. Recompute using live settings.
    lastConfirmed=lastConfirmed?.plus(now-unavailableSince)
    publish(state.copy(reason="Ответ восстановлен · интервал"))
    later(0L);return
   }
  }
  if(!responseDue && inFlight==null && remaining>0 && !(quick.size>0 && handoffCommand==null && (nextCommand==null || correctionStep>0))){publish(state.copy(remainingSeconds=((remaining+999)/1000).toInt(),reason=if(activeCi(now))"GitHub CI · сборка активна · "+intervalNote else intervalNote));later(minOf(1000L,remaining));return}
  if(state.remainingSeconds!=0)publish(state.copy(remainingSeconds=0,reason=""))
  if(responseDue){
   if(checking){later(500);return}
   val response=pendingReply ?: adapter.completedResponse()
   if(response==null){if(now-waitStarted>900000L){stop("Ответ не подтверждён");return};publish(state.copy(reason=(adapter.progress() ?: "Ожидание подтверждения ответа")+(if(quick.size>0)" · быстрых в очереди: "+quick.size else "")));later(1000L);return}
   if(!quickResponse && c.github && c.antiStuck && pendingReply==null){
    pendingReply=response
    checking=true
    val token=generation
    adapter.refreshFiles{if(token==generation)checking=false}
    publish(state.copy(reason="GitHub · проверка файлов"))
    later(500);return
   }
   pendingReply=null
   responseDue=false
   if(quickResponse){
    // A quick reply can request a user decision too. Never auto-confirm it.
    val intervention=AntiStuckEngine().evaluate(response,2,enabled=false).stop
    if(intervention!=null){stop(intervention);return}
    quickResponse=false;quick.confirmed()
    if(quickOnly && quick.size==0){stop("Быстрые команды выполнены");return}
    val finished=clock()
    lastConfirmed=if(quickOnly)null else quickSavedAnchor?.let{it+(finished-(quickPausedAt ?: finished))} ?: finished
    quickSavedAnchor=null;quickPausedAt=null;waitStarted=finished
    publish(state.copy(reason="Ответ на быструю команду получен"))
    later(0);return
   }
   val base=turnBase
   val head=observedHead
   val verified=changedHead!=null && base?.tree!=null && head?.tree!=null &&
    base.repository==head.repository && base.branch==head.branch && base.tree!=head.tree &&
    ciObservedAt?.let{now-it in 0L..90000L}==true
   changedHead=null
   val decision=antiStuck.evaluate(response,c.repeatThreshold,c.autoConfirm,c.antiStuck,turn=state.completed,stallLimit=c.stallLimit,verifiedChange=verified,github=c.github,infinity=c.infinity)
   if(decision.stop!=null){stop(decision.stop);return}
   nextCommand=decision.command
   cyclePause=decision.newCycle
   correctionStep=decision.step
   intervalNote=decision.note.ifBlank{"Интервал"}
   if(decision.note.isNotBlank())publish(state.copy(reason=decision.note))
   if(iterationLimitReached(c)){
    if(quick.size==0 || (decision.command!=null && correctionStep==0)){stop("Завершено");return}
    nextCommand=null;correctionStep=0;quickOnly=true
   }
   lastConfirmed=clock();waitStarted=clock()
   publish(state.copy(reason=intervalNote,remainingSeconds=intervalSeconds(c)))
   later(if(quick.size>0 && handoffCommand==null && (nextCommand==null || correctionStep>0))0L else 1000L);return
  }
  if(inFlight==null && nextCommand=="Да, продолжай" && !c.autoConfirm){stop("Подтверждение отключено");return}
  val normalCommand=handoffCommand ?: when {
   correctionStep>0 && c.antiStuck -> {
    val custom=c.commands.getOrNull(correctionStep-1).orEmpty().trim()
    val legacy=when(correctionStep){2->c.first;3->c.second;else->""}
    // Keep user-authored line breaks intact. Chrome may serialize inserted
    // paragraph boundaries differently when reading the staged text back.
    val base=Recovery.commands[correctionStep-1]
    val instruction=requireNotNull(nextCommand).replace(base,custom.ifBlank{base})
    val correction=listOf(instruction,legacy.trim()).filter{it.isNotBlank()}.joinToString(" ")
    c.command+" — "+correction+" Сохраняй исходную цель. Не обходи ограничения. Если нужно моё участие, остановись и сообщи об этом."
   }
   else -> nextCommand ?: c.command
  }
  if(inFlight==null){
   val selected=if(handoffCommand==null && (nextCommand==null || correctionStep>0))quick.claim() else null
   quickFlight=selected!=null
   if(!quickFlight){turnBase=observedHead;changedHead=null}
   if(quickFlight){quickSavedAnchor=lastConfirmed;quickPausedAt=now}
   // Start the preparation timeout once per command, never on a WAIT poll.
   waitStarted=now
   inFlight=selected ?: normalCommand
  }
  if(quickOnly && !quickFlight){stop("Основной цикл остановлен");return}
  val command=requireNotNull(inFlight)
  lastConfirmed=null
  val result=try{adapter.attempt(command)}catch(e:Exception){Result.UNCERTAIN}
  when(result){
   Result.CONFIRMED->{inFlight=null;quickResponse=quickFlight;if(!quickFlight){handoffCommand=null;nextCommand=null;correctionStep=0};quickFlight=false;responseDue=true;waitStarted=clock();lastConfirmed=null;publish(state.copy(completed=state.completed+if(quickResponse)0 else 1,reason=if(quickResponse)"Быстрая команда отправлена" else ""))}
   Result.WAIT->{adapter.progress()?.let{publish(state.copy(reason=it))};if(clock()-waitStarted>900000L){stop("Истекло время ожидания");return}}
   Result.BLOCKED->{stop("Требуется вмешательство");return}
   Result.UNCERTAIN->{stop(adapter.progress() ?: "Отправка не подтверждена");return}
  }
  if(state.running)later(if(result==Result.WAIT)(if(quickFlight)c.quickPollMs else c.sendPollMs).coerceIn(250,2000).toLong() else 1000L)
 }
}

internal fun effectiveSessionDelay(delay:Int,ciWait:Int,ciActive:Boolean):Int =
 maxOf(delay.coerceIn(1,3600),if(ciActive)ciWait.coerceIn(0,3600) else 0)
