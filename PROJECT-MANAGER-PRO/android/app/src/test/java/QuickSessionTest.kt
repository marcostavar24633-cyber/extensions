package com.projectmanagerpro
import org.junit.Test
class QuickSessionTest {
 @Test fun quickPreservesCountdown(){
  var now=0L
  var state=SessionEngine.State()
  val queue=java.util.ArrayDeque<Pair<Runnable,Long>>()
  val sent=mutableListOf<String>()
  var reply:String?="Готово"
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()=reply
  },{SessionEngine.Config("Продолжай",20,10,false)},{state=it},{now},{r,delay->queue.add(r to delay)})
  fun tick(t:Long){now=t;queue.remove().first.run()}
  engine.start();tick(0);tick(1000)
  check(state.completed==1)
  now=6000
  check(engine.enqueueQuick("Статус"))
  val obsolete=queue.remove()
  val immediate=queue.remove()
  check(immediate.second==0L)
  immediate.first.run()
  obsolete.first.run() // even if the displaced poll fires, it cannot send twice
  check(sent==listOf("Продолжай","Статус"))
  check(!engine.enqueueQuick("Статус"))
  reply=null;tick(7000)
  check(state.completed==1)
  reply="Статус готов";tick(11000);tick(11000)
  check(state.remainingSeconds==15)
  check(state.completed==1)
  tick(26000)
  check(sent==listOf("Продолжай","Статус","Продолжай"))
  check(state.completed==2)
 }
 @Test fun waitForMainAndStopAtQuestion(){
  var now=0L
  var state=SessionEngine.State()
  val tasks=java.util.ArrayDeque<Runnable>()
  val sent=mutableListOf<String>()
  var answer:String?=null
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()=answer
  },{SessionEngine.Config("Основная",10)},{state=it},{now},{task,_->tasks.add(task)})
  fun tick(){now+=1000;tasks.remove().run()}
  engine.start();tick()
  check(engine.enqueueQuick("Статус"));check(engine.enqueueQuick("Проверь"))
  tick();tick();check(sent.size==1)
  answer="Готово";tick();tick()
  answer="Выдать доступ?";tick()
  check(!state.running && state.completed==1 && sent==listOf("Основная","Статус"))
  check(engine.quickLabels().isEmpty() && tasks.isEmpty())
 }
 @Test fun standaloneAndFinalTurn(){
  val tasks=java.util.ArrayDeque<Runnable>()
  val sent=mutableListOf<String>()
  var state=SessionEngine.State()
  var issue:String?=null
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun problem()=issue
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Готово"
  },{SessionEngine.Config("Основная",10,1)},{state=it},{0L},{task,_->tasks.add(task)})
  fun tick()=tasks.remove().run()
  check(engine.enqueueQuick("Статус"))
  check(!engine.enqueueQuick("Статус"))
  check(engine.enqueueQuick("Прогресс"))
  repeat(4){tick()}
  check(sent==listOf("Статус","Прогресс") && tasks.isEmpty() && !state.running && state.completed==0)
  engine.start();tick()
  check(engine.enqueueQuick("Статус"))
  repeat(3){tick()}
  check(sent.takeLast(2)==listOf("Основная","Статус") && !state.running && state.completed==1)
  check(engine.enqueueQuick("Проверь CI","Проверь"))
  tick();tick()
  check(sent.last()=="Проверь CI" && state.completed==1 && tasks.isEmpty())
  issue="Черновик"
  check(engine.enqueueQuick("Статус"))
  tick()
  check(!state.running && sent.size==5 && state.completed==1 && state.reason==issue)
 }
 @Test fun hourLongIntervalDoesNotExpirePreparation(){
  var now=0L
  var state=SessionEngine.State()
  val tasks=java.util.ArrayDeque<Runnable>()
  var attempts=0
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String)=if(++attempts==1)SessionEngine.Result.CONFIRMED else SessionEngine.Result.WAIT
   override fun completedResponse()="Готово"
  },{SessionEngine.Config("Продолжай",3600,2,false)},{state=it},{now},{task,_->tasks.add(task)})
  fun tick(t:Long){now=t;tasks.remove().run()}
  engine.start();tick(0);tick(1000);tick(3600999)
  check(attempts==1 && state.remainingSeconds==1)
  tick(3601000)
  check(state.running && attempts==2 && state.completed==1)
  tick(4501001)
  check(!state.running && state.completed==1 && state.reason=="Истекло время ожидания")
 }
 @Test fun unavailableReplyAndQueuedCommandsPreserveElapsedTime(){
  var now=0L
  var missing=false
  var seconds=20
  var state=SessionEngine.State()
  val tasks=java.util.ArrayDeque<Runnable>()
  val sent=mutableListOf<String>()
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Готово"
   override fun intervalProblem()=if(missing)"missing" else null
   override fun recoverableIntervalProblem(reason:String)=reason=="missing"
  },{SessionEngine.Config("Основная",seconds,2,false)},{state=it},{now},{task,_->tasks.add(task)})
  fun tick(t:Long){now=t;tasks.remove().run()}
  engine.start();tick(0);tick(1000)
  missing=true;tick(6000)
  check(engine.enqueueQuick("Статус"));check(engine.enqueueQuick("Прогресс"))
  seconds=12;tick(9000);check(sent.size==1)
  missing=false;tick(11000);tick(11000);tick(13000);tick(13000);tick(15000);tick(15000)
  check(sent==listOf("Основная","Статус","Прогресс"))
  check(state.completed==1 && state.remainingSeconds==7)
  tick(22000);check(state.completed==2 && sent.last()=="Основная")
 }
 @Test fun standaloneQueueIgnoresMainIntervalAndReplyAnchor(){
  val tasks=java.util.ArrayDeque<Runnable>()
  val sent=mutableListOf<String>()
  var state=SessionEngine.State()
  var intervalChecks=0
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Готово"
   override fun intervalProblem():String?{intervalChecks++;return "Недоступен основной ответ"}
  },{SessionEngine.Config("",3600,0,false)},{state=it},{0L},{task,_->tasks.add(task)})
  check(engine.enqueueQuick("Статус"))
  check(engine.enqueueQuick("Прогресс"))
  check(engine.enqueueQuick("Проверь"))
  repeat(6){tasks.remove().run()}
  check(sent==listOf("Статус","Прогресс","Проверь"))
  check(intervalChecks==0 && state.completed==0 && !state.running && tasks.isEmpty())
 }
 @Test fun pendingSendKeepsReplyCadenceAndStopsOnUncertainty(){
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  var state=SessionEngine.State()
  var attempts=0
  var replies=0
  var now=0L
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String)=when(++attempts){
    1,2->SessionEngine.Result.WAIT
    3->SessionEngine.Result.CONFIRMED
    else->SessionEngine.Result.UNCERTAIN
   }
   override fun completedResponse():String?{replies++;return null}
  },{SessionEngine.Config("Продолжай",10,2,false)},{state=it},{now},{task,delay->tasks.add(task to delay)})
  fun tick(delay:Long){val task=tasks.remove();check(task.second==delay);now+=delay;task.first.run()}
  engine.start();tick(0);tick(1000);tick(1000)
  check(attempts==3 && state.completed==1)
  tick(1000);tick(1000)
  check(replies==2 && attempts==3)
  engine.stop();tick(1000)
  engine.start();tick(0)
  check(!state.running && attempts==4 && tasks.isEmpty() && state.completed==0)
 }
 @Test fun independentSendPolling(){
  for(quick in listOf(false,true)){
   val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
   var attempts=0
   val engine=SessionEngine(object:SessionEngine.Adapter{
    override fun attempt(command:String)=if(++attempts==1)SessionEngine.Result.WAIT else SessionEngine.Result.CONFIRMED
    override fun completedResponse():String?=null
   },{SessionEngine.Config("Продолжай",10,sendPollMs=750,quickPollMs=1500)},{},{0L},{task,delay->tasks.add(task to delay)})
   if(quick)check(engine.enqueueQuick("Статус")) else engine.start()
   tasks.remove().first.run()
   val pending=tasks.remove()
   check(pending.second==if(quick)1500L else 750L)
   pending.first.run()
   check(tasks.remove().second==1000L && attempts==2)
  }
 }
 @Test fun missingEditorAfterConfirmedSendDoesNotDuplicate(){
  val tasks=java.util.ArrayDeque<Runnable>()
  var now=0L
  var missing=false
  var attempts=0
  var state=SessionEngine.State()
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun transientFocus()=missing
   override fun problem()=if(missing) "Редактор Chrome временно отсутствует" else null
   override fun attempt(command:String):SessionEngine.Result{attempts++;return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Готово"
  },{SessionEngine.Config("Продолжай",10,2,false)},{state=it},{now},{task,_->tasks.add(task)})
  fun tick(){now+=1000;tasks.remove().run()}
  engine.start();tick()
  check(attempts==1 && state.completed==1)
  missing=true
  repeat(10){tick();check(state.running && attempts==1 && state.completed==1)}
  missing=false;tick()
  check(state.running && attempts==1 && state.completed==1)
 }
}
