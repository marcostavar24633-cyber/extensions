package com.projectmanagerpro

import org.junit.Assert.*
import org.junit.Test

class BrowserModelPolicyTest {
 @Test fun exactOriginsOnly(){
  assertTrue(BrowserModelPolicy.chat("https://chatgpt.com/c/test"))
  assertTrue(BrowserModelPolicy.chat("https://chatgpt.com:443/c/test"))
  assertEquals("auth.openai.com",BrowserModelPolicy.origin("https://auth.openai.com/log-in"))
  assertFalse(BrowserModelPolicy.chat("https://auth.openai.com/log-in"))
  listOf("https://chatgpt.com.evil.test/","https://evil.test/chatgpt.com","https://chatgpt.com@evil.test/",
   "https://evil@chatgpt.com/","http://chatgpt.com/","https://chatgpt.com:444/","https://chatgpt.com./",
   "file:///data/local/tmp/x","javascript:alert(1)","https://accounts.google.com/","https://%63hatgpt.com/"
  ).forEach{assertNull(it,BrowserModelPolicy.origin(it))}
 }
 @Test fun onlyFixedStatusesCanLeaveDom(){
  assertEquals("Подтверждено: medium",BrowserModelPolicy.safeStatus("Подтверждено: medium"))
  assertEquals("DOM: меню=1; ползунки=1; варианты=0; модель=unknown",
   BrowserModelPolicy.safeStatus("DOM: меню=1; ползунки=1; варианты=0; модель=unknown"))
  listOf("Не распознан адрес открытого чата.","Чат не виден.","Чат не в фокусе.",
    "Редактор не распознан.","Редактор содержит текст.","Ответ генерируется.").forEach{
    assertEquals(it,BrowserModelPolicy.safeStatus(it))
  }
  assertNull(BrowserModelPolicy.safeStatus("Любой текст чата"))
  assertNull(BrowserModelPolicy.safeStatus("DOM: меню=100; ползунки=1; варианты=0; модель=unknown"))
  assertNull(BrowserModelPolicy.safeStatus("https://chatgpt.com/c/private"))
 }
}
