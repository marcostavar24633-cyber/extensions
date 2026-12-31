package com.projectmanagerpro

import org.junit.Assert.*
import org.junit.Test
import com.projectmanagerpro.PanelWindowRecovery.Action

class PanelWindowRecoveryTest {
 @Test fun attachedIncludingHiddenNeverReattaches(){
  val gate=PanelWindowRecovery()
  repeat(100){assertEquals(Action.KEEP,gate.observe(true,true,false))}
 }
 @Test fun requiresTwoFreshOrdinaryChatSamplesAndDoesNotRetry(){
  val gate=PanelWindowRecovery()
  assertEquals(Action.WAIT,gate.observe(false,true,true))
  assertEquals(Action.WAIT,gate.observe(false,true,false))
  assertEquals(Action.WAIT,gate.observe(false,true,true))
  assertEquals(Action.REATTACH,gate.observe(false,true,true))
  repeat(56){assertEquals(Action.WAIT,gate.observe(false,true,true))}
  assertEquals(Action.STOP,gate.observe(false,true,true))
 }
 @Test fun anotherLossOnlyAfterObservedAttachment(){
  val gate=PanelWindowRecovery()
  assertEquals(Action.WAIT,gate.observe(false,true,true))
  assertEquals(Action.REATTACH,gate.observe(false,true,true))
  assertEquals(Action.KEEP,gate.observe(true,true,false))
  assertEquals(Action.WAIT,gate.observe(false,true,true))
  assertEquals(Action.REATTACH,gate.observe(false,true,true))
 }
 @Test fun disallowedNeverReattaches(){
  val gate=PanelWindowRecovery()
  repeat(100){assertEquals(Action.STOP,gate.observe(false,false,true))}
 }
 @Test fun unseenOrProtectedChatTimesOutWithoutAddingWindow(){
  val gate=PanelWindowRecovery()
  repeat(60){assertEquals(Action.WAIT,gate.observe(false,true,false))}
  assertEquals(Action.STOP,gate.observe(false,true,false))
 }

 @Test fun unboundOrdinaryChromeCanRecoverControlsOnly(){
  fun ordinary(chrome:Boolean=true,trusted:Boolean=true,foreground:Boolean=true,menu:Boolean=false,
   busy:Boolean=false,editors:Int=1,sends:Int=0,clear:Boolean=true)=
   UnboundPanelRecovery.ordinary(chrome,trusted,foreground,menu,busy,editors,sends,clear)
  assertTrue(ordinary())
  assertTrue(ordinary(sends=1))
  assertFalse(ordinary(chrome=false))
  assertFalse(ordinary(trusted=false))
  assertFalse(ordinary(foreground=false))
  assertFalse(ordinary(menu=true))
  assertFalse(ordinary(busy=true))
  assertFalse(ordinary(editors=0))
  assertFalse(ordinary(editors=2))
  assertFalse(ordinary(sends=2))
  assertFalse(ordinary(clear=false))
  val gate=PanelWindowRecovery()
  assertEquals(Action.WAIT,gate.observe(false,true,ordinary()))
  assertEquals(Action.REATTACH,gate.observe(false,true,ordinary()))
  assertEquals(Action.WAIT,gate.observe(false,true,ordinary()))
 }
}
