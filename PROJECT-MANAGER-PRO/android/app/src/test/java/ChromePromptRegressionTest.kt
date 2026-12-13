package com.projectmanagerpro

import org.junit.Assert.*
import org.junit.Test

class ChromePromptRegressionTest {
 private fun reply(vararg prompt:String):String? {
  val parts=listOf(WebPart("Вы сказали",heading=true))+prompt.map{WebPart(it)}+
   listOf(WebPart("ChatGPT сказал",heading=true),WebPart("Готово"),WebPart("Хороший ответ",button=true))
  return webReply(parts,"Продолжай разработку")
 }
 @Test fun duplicateNodes(){assertEquals("Готово",reply("Продолжай разработку","Продолжай разработку"))}
 @Test fun splitNodes(){assertEquals("Готово",reply("Продолжай","разработку"))}
 @Test fun invisibleMarks(){assertEquals("Готово",reply("Продолжай\u200e разработку\ufeff"))}
 @Test fun duplicateWithFormatting(){assertEquals("Готово",reply("Продолжай разработку","Продолжай\u2060\u202fразработку"))}
 @Test fun duplicateWithCase(){assertEquals("Готово",reply("Продолжай разработку","ПРОДОЛЖАЙ РАЗРАБОТКУ"))}
 @Test fun differentCommand(){assertNull(reply("Продолжай разработку другого проекта"))}
 @Test fun mixedNodes(){assertNull(reply("Продолжай разработку","Статус"))}
 @Test fun splitCopies(){
  assertEquals("Готово",reply("Продолжай разработку","Продолжай","разработку"))
  assertEquals("Готово",reply("Продолжай","Продолжай","разработку","разработку"))
  assertNull(reply("Продолжай","разработку","Продолжай"))
 }
 @Test fun roleAliases(){
  val parts=listOf(WebPart("Вы",true),WebPart("Вы сказали:",true),WebPart("Статус"),
   WebPart("ChatGPT",true),WebPart("ChatGPT сказал:",true),WebPart("Готово"),WebPart("Нравится",button=true))
  assertEquals(1,userTurns(parts))
  assertEquals("Готово",webReply(parts,"Статус"))
  assertNull(webReply(parts+WebPart("ChatGPT",true),"Статус"))
 }
 @Test fun sameAnswerRequiresNewTurnAndStability(){
  val gate=ResponseGate()
  gate.begin("Готово",1)
  for(count in listOf(null,1,3,2))assertNull(gate.observe("Готово",false,1000,false,count))
  assertNull(gate.observe("Готово",false,2900,false,2))
  assertEquals("Готово",gate.observe("Готово",false,3000,false,2))
 }
}
