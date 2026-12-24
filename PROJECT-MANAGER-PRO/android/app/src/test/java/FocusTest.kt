package com.projectmanagerpro

import org.junit.Test

class FocusTest {
 @Test fun androidClickIsNotDelivery(){
  check(receipt(1000,true,false)==Receipt.WAIT_TEXT)
  check(receipt(2000,true,true)==Receipt.WAIT_TEXT)
  check(receipt(3000,false,false)==Receipt.WAIT_RESPONSE)
  check(receipt(4000,false,true)==Receipt.CONFIRMED)
  check(receipt(20000,true,false)==Receipt.TIMEOUT_TEXT)
  check(receipt(20000,false,false)==Receipt.TIMEOUT_RESPONSE)
 }
 private var now=0L
 private var lost=false
 private var keyboard=true
 private var calls=0
 private var state=SessionEngine.State()
 private val queue=java.util.ArrayDeque<Runnable>()
 private val engine=SessionEngine(object:SessionEngine.Adapter{
  override fun problem()=if(lost)"focus" else null
  override fun transientFocus()=keyboard
  override fun attempt(command:String):SessionEngine.Result{
   calls++
   return if(calls==1)SessionEngine.Result.WAIT else SessionEngine.Result.CONFIRMED
  }
 },{SessionEngine.Config("Продолжай разработку",2)},{state=it},{now},{r,_->queue.add(r)})
 private fun tick(t:Long){now=t;queue.remove().run()}
 @Test fun keyboardAfterClick(){
  engine.start();tick(0)
  lost=true;tick(1000);tick(3500)
  check(state.running && calls==1 && state.completed==0)
  lost=false;tick(3750)
  check(calls==2 && state.completed==1)
 }
 @Test fun timeout(){
  engine.start();lost=true;tick(0);tick(59999)
  check(state.running && calls==0)
  tick(60000)
  check(!state.running && calls==0 && queue.isEmpty())
 }
 @Test fun anotherApp(){
  engine.start();lost=true;keyboard=false;tick(0)
  check(!state.running && calls==0)
 }
 @Test fun focusGapBreaksStabilityAndPausesCountdown(){
  val gate=ResponseGate()
  gate.begin("Previous",1)
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun transientFocus()=lost
   override fun problem()=if(lost)"focus" else null
   override fun interruptObservation()=gate.interruptObservation()
   override fun completedResponse()=gate.observe("Ready",false,now,false,2)
   override fun attempt(command:String):SessionEngine.Result{calls++;return SessionEngine.Result.CONFIRMED}
  },{SessionEngine.Config("Continue",10,2,false)},{state=it},{now},{r,_->queue.add(r)})
  session.start();tick(0);tick(1000)
  lost=true;tick(2000);lost=false;tick(8000)
  check(state.remainingSeconds==0 && calls==1)
  tick(10000);check(state.remainingSeconds==10)
  lost=true;tick(14000);lost=false;tick(24000)
  check(state.remainingSeconds==6 && calls==1)
  tick(30000);check(calls==2 && state.completed==2)
 }
}
