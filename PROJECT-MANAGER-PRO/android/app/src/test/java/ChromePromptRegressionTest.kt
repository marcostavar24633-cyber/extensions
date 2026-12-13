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
 @Test fun differentCommand(){assertNull(reply("Продолжай разработку другого проекта"))}
 @Test fun mixedNodes(){assertNull(reply("Продолжай разработку","Статус"))}
}
