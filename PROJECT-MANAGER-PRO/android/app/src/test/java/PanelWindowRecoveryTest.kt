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
}
