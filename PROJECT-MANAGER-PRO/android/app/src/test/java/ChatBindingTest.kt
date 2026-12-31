package com.projectmanagerpro

import org.junit.Assert.*
import org.junit.Test

class ChatBindingTest {
 private val chrome=Target("com.android.chrome",101)
 private val otherWindow=chrome.copy(id=102)
 private val url="chatgpt.com/c/12345678-1234-1234-1234-123456789abc"
 private val otherChat="chatgpt.com/c/12345678-1234-1234-1234-123456789abd"

 @Test fun exactChatPinSurvivesFocusGapWithoutRetargeting(){
  val b=ChatBinding.capture(chrome,url)!!
  assertTrue(b.matches(chrome,"https://"+url))
  assertFalse(b.matches(Target("com.android.launcher",5),null))
  assertFalse(b.matches(chrome,null))
  assertFalse(b.matches(chrome,otherChat))
  assertFalse(b.matches(otherWindow,url))
  assertTrue(b.matches(chrome,url))
 }

 @Test fun restoreOnlyExactExistingConversationWhileIdle(){
  val b=ChatBinding.capture(chrome,url)!!
  assertEquals(otherWindow,b.restore(otherWindow,url,true)?.target)
  assertNull(b.restore(otherWindow,url,false))
  assertNull(b.restore(otherWindow,otherChat,true))
  assertNull(b.restore(otherWindow,null,true))
  assertNull(b.restore(Target("com.openai.chatgpt",103),url,true))
  assertNull(ChatBinding.capture(chrome,"chatgpt.com")!!.restore(otherWindow,"chatgpt.com",true))
  assertNull(ChatBinding.capture(chrome,"evil.example/c/12345678-1234-1234-1234-123456789abc"))
 }

 @Test fun panelLeaseOnlyRestoresAnIdleStableConversationOnce(){
  val lease=PanelBindingLease()
  val b=ChatBinding.capture(chrome,url)!!
  lease.suspend(b,true)
  assertTrue(lease.pending)
  assertEquals(b,lease.take(true))
  assertNull(lease.take(true))
  lease.suspend(b,false)
  assertNull(lease.take(true))
  lease.suspend(b,true)
  assertNull(lease.take(false))
  assertNull(lease.take(true))
  lease.suspend(b,true);lease.clear()
  assertNull(lease.take(true))
  lease.suspend(ChatBinding.capture(chrome,"chatgpt.com"),true)
  assertNull(lease.take(true))
 }
 @Test fun panelTraceIsBoundedAndDeduplicated(){
  val trace=PanelLifecycleTrace()
  trace.record("attached");trace.record("attached")
  assertEquals("attached",trace.report())
  repeat(13){trace.record("event $it")}
  assertFalse(trace.report().contains("attached"))
  assertEquals(12,trace.report().split(" → ").size)
 }
 @Test fun nativeRequiresSameWindowAndWebApkRemainsUntrusted(){
  val native=Target("com.openai.chatgpt",101)
  val b=ChatBinding.capture(native,null)!!
  assertTrue(b.matches(native,null))
  assertFalse(b.matches(native.copy(id=102),null))
  assertNull(b.restore(native.copy(id=102),null,true))
  assertNull(ChatBinding.capture(Target("org.chromium.webapk.example",101),url))
 }

 @Test fun accessibilityRecoveryRequiresPriorExactIdleConversationAndTwoSpacedSamples(){
  val lease=AccessibilityBindingRecovery()
  val binding=ChatBinding.capture(chrome,url)!!
  lease.save(binding,1000)
  assertTrue(lease.pending)
  assertNull(lease.observe(1100,otherWindow,otherChat,true))
  assertNull(lease.observe(1200,otherWindow,url,false))
  assertNull(lease.observe(1300,otherWindow,url,true))
  assertNull(lease.observe(1500,otherWindow,url,true))
  assertEquals(otherWindow,lease.observe(1800,otherWindow,url,true)?.target)
  assertFalse(lease.pending)
  assertNull(lease.observe(2400,otherWindow,url,true))
 }
 @Test fun accessibilityRecoveryRejectsExpiryInterruptionAndExplicitClear(){
  val lease=AccessibilityBindingRecovery()
  val binding=ChatBinding.capture(chrome,url)!!
  lease.save(binding,0)
  assertNull(lease.observe(15000,chrome,url,true))
  assertFalse(lease.pending)
  lease.save(binding,16000)
  assertNull(lease.observe(16000,chrome,url,true))
  assertNull(lease.observe(16500,chrome,url,false))
  assertNull(lease.observe(17000,chrome,url,true))
  lease.clear()
  assertNull(lease.observe(17500,chrome,url,true))
  lease.save(ChatBinding.capture(chrome,"chatgpt.com"),18000)
  assertFalse(lease.pending)
  lease.save(null,19000)
  assertFalse(lease.pending)
 }
}
