package com.projectmanagerpro
import org.junit.Test
import org.junit.Assert.*
class SessionRecoveryRegressionTest {
 @Test fun tenSequentialSends(){
  var now=0L
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  var sent=0
  var state=SessionEngine.State()
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent++;return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Completed distinct response number "+sent
  },{SessionEngine.Config("Continue",1,10,false)},{state=it},{now},{r,d->tasks.add(r to d)})
  engine.start()
  repeat(100){if(tasks.isNotEmpty()){val (r,d)=tasks.removeFirst();now+=d;r.run()}}
  assertEquals(10,sent);assertEquals(10,state.completed);assertFalse(state.running)
 }
 @Test fun missingResponseDuringIntervalDoesNotResend(){
  var now=0L
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  var sent=0
  var state=SessionEngine.State()
  var missing=true
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent++;return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Response "+sent
   override fun recoverableIntervalProblem(reason:String)=reason=="Unavailable"
   override fun intervalProblem()=if(missing)"Unavailable" else null
  },{SessionEngine.Config("Continue",1,2,false)},{state=it},{now},{r,d->tasks.add(r to d)})
  fun tick(){val(r,d)=tasks.removeFirst();now+=d;r.run()}
  engine.start();repeat(8){tick()}
  assertEquals(1,sent);assertTrue(state.running);assertEquals(1,state.completed)
  missing=false
  repeat(20){if(tasks.isNotEmpty())tick()}
  assertEquals(2,sent);assertEquals(2,state.completed);assertFalse(state.running)
 }
 @Test fun overlayAfterFirstSendPausesUntilChatReturns(){
  var now=0L
  var overlay=false
  var sent=0
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  var state=SessionEngine.State()
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun problem()=if(overlay)"overlay" else null
   override fun transientFocus()=overlay
   override fun attempt(command:String):SessionEngine.Result{sent++;return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Response "+sent
  },{SessionEngine.Config("Continue",1,2,false)},{state=it},{now},{r,d->tasks.add(r to d)})
  fun tick(){val(r,d)=tasks.removeFirst();now+=d;r.run()}
  engine.start();tick();overlay=true
  repeat(20){tick()}
  assertTrue(state.running);assertEquals(1,state.completed);assertEquals(1,sent)
  overlay=false
  repeat(20){if(tasks.isNotEmpty())tick()}
  assertEquals(2,sent);assertEquals(2,state.completed);assertFalse(state.running)
 }

 @Test fun activeCiDoesNotOverrideConfiguredInterval(){
  var now=0L
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  val sends=mutableListOf<Long>()
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sends.add(now);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Response "+sends.size
  },{SessionEngine.Config("Continue",1,2,false)},{},{now},{r,d->tasks.add(r to d)})
  engine.start()
  engine.observeGitHub(VerifiedProgress.Snapshot("owner/repo","main","a".repeat(40),status="in_progress"))
  repeat(12){if(tasks.isNotEmpty()){val(r,d)=tasks.removeFirst();now+=d;r.run()}}
  assertEquals(2,sends.size)
  assertTrue(sends[1]-sends[0] in 1000L..3000L)
 }
 @Test fun ciDelayBoundaryValues(){
  assertEquals(1,effectiveSessionDelay(1,0,true))
  assertEquals(1,effectiveSessionDelay(0,-1,true))
  assertEquals(60,effectiveSessionDelay(1,60,true))
  assertEquals(120,effectiveSessionDelay(120,60,true))
  assertEquals(1,effectiveSessionDelay(1,3600,false))
  assertEquals(3600,effectiveSessionDelay(1,Int.MAX_VALUE,true))
  assertEquals(3600,effectiveSessionDelay(Int.MAX_VALUE,0,false))
 }
}
