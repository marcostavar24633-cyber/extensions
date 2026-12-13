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
}
