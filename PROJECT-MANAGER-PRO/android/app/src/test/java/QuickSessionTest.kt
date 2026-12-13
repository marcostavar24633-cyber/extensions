package com.projectmanagerpro
import org.junit.Test
class QuickSessionTest {
 @Test fun quickPreservesCountdown(){
  var now=0L
  var state=SessionEngine.State()
  val queue=java.util.ArrayDeque<Runnable>()
  val sent=mutableListOf<String>()
  var reply:String?="Готово"
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()=reply
  },{SessionEngine.Config("Продолжай",20,10,false)},{state=it},{now},{r,_->queue.add(r)})
  fun tick(t:Long){now=t;queue.remove().run()}
  engine.start();tick(0);tick(1000)
  check(state.completed==1)
  check(engine.enqueueQuick("Статус"))
  tick(6000)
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
}
