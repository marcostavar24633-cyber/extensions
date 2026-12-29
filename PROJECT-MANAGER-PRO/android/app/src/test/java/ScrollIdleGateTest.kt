package com.projectmanagerpro

import org.junit.Assert.*
import org.junit.Test

class ScrollIdleGateTest {
 @Test fun startupWaitsTenFullSeconds(){
  val gate=ScrollIdleGate()
  assertFalse(gate.ready("chat-a",100L))
  assertFalse(gate.ready("chat-a",10_099L))
  assertTrue(gate.ready("chat-a",10_100L))
  assertTrue(gate.ready("chat-a",10_900L))
 }
 @Test fun eachGestureRestartsDelayAndHoldingNeverScrolls(){
  val gate=ScrollIdleGate()
  gate.ready("chat-a",0L)
  assertTrue(gate.ready("chat-a",10_000L))
  gate.touch(10_100L,true)
  assertFalse(gate.ready("chat-a",35_000L))
  gate.touch(35_100L,false)
  assertFalse(gate.ready("chat-a",45_099L))
  gate.activity(45_100L)
  assertFalse(gate.ready("chat-a",55_099L))
  assertTrue(gate.ready("chat-a",55_100L))
 }
 @Test fun contextChangeDisableAndFocusGapRequireFreshIdle(){
  val gate=ScrollIdleGate()
  gate.ready("chat-a",0L)
  assertTrue(gate.ready("chat-a",10_000L))
  assertFalse(gate.ready(null,10_100L))
  assertFalse(gate.ready("chat-a",50_000L))
  assertFalse(gate.ready("chat-a",59_999L))
  assertTrue(gate.ready("chat-a",60_000L))
  assertFalse(gate.ready("chat-b",60_001L))
  assertFalse(gate.ready("chat-b",70_000L))
  assertTrue(gate.ready("chat-b",70_001L))
  gate.reset(70_500L)
  assertFalse(gate.ready("chat-b",90_000L))
  assertTrue(gate.ready("chat-b",100_000L))
 }
 @Test fun cancellationReleasesHoldButNotIdleDeadline(){
  val gate=ScrollIdleGate()
  gate.ready("chat",0L)
  gate.touch(200L,true)
  gate.touch(400L,false)
  assertFalse(gate.ready("chat",10_399L))
  assertTrue(gate.ready("chat",10_400L))
 }
}
