package com.projectmanagerpro

import org.junit.Test

class SessionTest {
 @Test fun targets(){
  val t=Target("com.android.chrome",4)
  check(t.supported && t!=t.copy(id=5))
  check(Target("org.chromium.webapk.abc",6).supported)
  check(chatOrigin("chatgpt.com/c/abc"))
  for(url in listOf("http://chatgpt.com","https://chatgpt.com@evil.com","chatgpt.com.evil","evil.com/chatgpt.com","chatgpt.com:99",""))check(!chatOrigin(url))
 }
 @Test fun completion(){
  val gate=ResponseGate()
  gate.begin("old")
  check(gate.observe("old",false,5000,false)==null)
  check(gate.observe("new",false,6000,false)==null)
  check(gate.observe("new",true,9000,false)==null)
  check(gate.observe("new",false,10000,false)==null)
  check(gate.observe("longer",false,12000,true)==null)
  check(gate.observe("longer",false,16000,true)==null)
  check(gate.observe("longer",false,17000,true)=="longer")
 }
 @Test fun liveSession(){
  var now=0L
  var config=SessionEngine.Config("one",60,1)
  var state=SessionEngine.State()
  val queue=java.util.ArrayDeque<Runnable>()
  val calls=mutableListOf<String>()
  var answer:String?=null
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{
    calls.add(command)
    return if(calls.size==1)SessionEngine.Result.CONFIRMED else SessionEngine.Result.UNCERTAIN
   }
   override fun completedResponse()=answer
  },{config},{state=it},{now},{r,_->queue.add(r)})
  fun tick(t:Long){now=t;queue.remove().run()}
  engine.start();tick(0);tick(90000)
  check(state.running && state.completed==1 && calls.size==1)
  config=SessionEngine.Config("two",3,2)
  answer="ok";tick(91000);tick(92000)
  check(state.remainingSeconds==2)
  config=config.copy(intervalSeconds=2);tick(93000)
  check(calls==listOf("one","two") && !state.running && queue.isEmpty())
 }
 @Test fun editingAndLostTarget(){
  var problem:String?=null
  var editing=true
  var state=SessionEngine.State()
  val queue=java.util.ArrayDeque<Runnable>()
  var calls=0
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun editing()=editing
   override fun problem()=problem
   override fun attempt(command:String):SessionEngine.Result{
    calls++;return SessionEngine.Result.CONFIRMED
   }
  },{SessionEngine.Config("go",1)},{state=it},{0L},{r,_->queue.add(r)})
  engine.start();queue.remove().run()
  check(calls==0 && state.running)
  editing=false;queue.remove().run()
  check(calls==1 && state.completed==1)
  problem="Окно изменилось";queue.remove().run()
  check(!state.running && state.completed==1 && state.reason==problem)
  engine.start();engine.stop();engine.start()
  problem="Черновик"
  queue.remove().run();check(state.running)
  queue.remove().run();check(!state.running && calls==1)
 }
 @Test fun decisions(){
  val engine=AntiStuckEngine()
  check(engine.evaluate("Удалить?",2,true,false).stop!=null)
  check(engine.evaluate("Продолжить разработку?",2,true).command!=null)
  check(engine.evaluate("Продолжить разработку?",2,true).stop!=null)
  engine.evaluate("Ошибка 1",2)
  check(engine.evaluate("Ошибка 2",2).command==null)
  check(engine.evaluate("Ошибка 2",2).command!=null)
 }
}
