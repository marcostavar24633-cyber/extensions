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
 @Test fun realmeTwoEqualLengthNodes(){
  val command="Продолжай разработку"
  val label="Копировать сообщение"
  assertEquals(20,command.length)
  assertEquals(command.length,label.length)
  fun inspect(value:String,actionable:Boolean):ReplyInspection {
   val parts=listOf(WebPart("Вы сказали",true),WebPart(command),
    WebPart(value,button=isPromptControl(listOf(value),actionable,null)),
    WebPart("ChatGPT сказал",true),WebPart("Готово"),WebPart("Нравится",button=true))
   return parseWebReply(parts,command)
  }
  assertEquals("Готово",inspect(label,true).answer)
  assertNull(inspect(label,false).answer)
  val ambiguous=inspect("x".repeat(20),true)
  assertNull(ambiguous.answer)
  assertTrue(ambiguous.reason.contains("41/20"))
  assertFalse(ambiguous.reason.contains("xxx"))
 }
 @Test fun previousTurnRemainsEligibleForScrollingOnly(){
  val gate=ResponseGate()
  gate.begin("Готово",4)
  assertFalse(gate.eligible("Готово",4))
  assertFalse(gate.eligible("Перерисованный текст",4))
  assertFalse(gate.eligible("Готово",null))
  assertTrue(gate.eligible("Готово",5))
  assertNull(gate.observe("Готово",false,1000,false,5))
  assertEquals("Готово",gate.observe("Готово",false,3000,false,5))
 }
 @Test fun extraTurnBreaksStabilityEvenIfTextMatches(){
  val gate=ResponseGate()
  gate.begin(null,0)
  assertNull(gate.observe("Ready",false,0,false,1))
  assertNull(gate.observe("Ready",false,2100,false,2))
  assertNull(gate.observe("Ready",false,2200,false,1))
  assertEquals("Ready",gate.observe("Ready",false,4200,false,1))
 }
 @Test fun unknownBaselineNeedsConsistentSamples(){
  val gate=ResponseGate()
  gate.begin(null)
  assertNull(gate.observe("Ready",false,0,true,8))
  assertNull(gate.observe("Ready",false,5000,true,9))
  assertEquals("Ready",gate.observe("Ready",false,10000,true,9))
 }
 @Test fun realmeFortyOverTwenty(){
  val command="Продолжай разработку"
  fun inspect(label:String,click:Boolean):ReplyInspection{
   check(label.length==19)
   val extra=WebPart(label,button=isPromptControl(listOf(label),click,null),actionable=click)
   return parseWebReply(listOf(WebPart("Вы сказали",true),WebPart(command),extra,
    WebPart("ChatGPT сказал",true),WebPart("Готово"),WebPart("Хороший ответ",button=true)),command)
  }
  for(label in listOf("Редактировать текст","Скопировать, кнопка","Изменить сообщение.")){
   assertEquals("Готово",inspect(label,true).answer)
   assertNull(inspect(label,false).answer)
  }
  val unknown=inspect("x".repeat(19),true)
  assertNull(unknown.answer)
  assertTrue(unknown.reason.contains("40/20"))
  assertTrue(unknown.reason.contains("2/19 · действие"))
  assertFalse(unknown.reason.contains("xxx"))
  assertEquals("Готово",inspect("Продолжайразработку",false).answer)
  assertNull(inspect("Продолжайразработкx",false).answer)
 }
 @Test fun processingDurationAfterPromptControls(){
  val command="Продолжай разработку"
  val prefix=listOf(WebPart("Вы сказали",true),WebPart(command))
  val controls=listOf(WebPart("Копировать сообщение",button=true),WebPart("Редактировать сообщение",button=true))
  val end=listOf(WebPart("ChatGPT сказал",true),WebPart("Готово"),WebPart("Хороший ответ",button=true))
  for(label in listOf("Обработка заняла 9 с","Обработка заняла 20 с","Обработка заняла 20 сек.","Обработка заняла 14s","Обработка заняла 9s","Обработка заняла несколько секунд")){
   assertEquals("Готово",webReply(prefix+controls+WebPart(label)+end,command))
   assertNull(webReply(prefix+WebPart(label)+controls+end,command))
   assertNull(webReply(prefix+controls+WebPart(label)+end.dropLast(1),command))
  }
  assertNull(webReply(prefix+controls+WebPart("Посторонний текст")+end,command))
  assertNull(webReply(prefix+controls+WebPart("Обработка заняла 20 с")+end,"Статус"))
 }
 @Test fun processingDurationCannotReplaceCommandOrCompletion(){
  val command="Продолжай разработку"
  val timing=WebPart("Обработка заняла несколько секунд")
  val user=WebPart("Вы сказали",true)
  val control=WebPart("Копировать сообщение",button=true)
  val end=listOf(WebPart("ChatGPT сказал",true),WebPart("Готово"),WebPart("Хороший ответ",button=true))
  assertNull(webReply(listOf(user,control,timing)+end,command))
  assertNull(webReply(listOf(user,WebPart(command),timing)+end,command))
  assertNull(webReply(listOf(user,WebPart(command),control,timing,WebPart("Статус"))+end,command))
  assertNull(webReply(listOf(user,WebPart(command),control,timing.copy(actionable=true))+end,command))
  assertNull(webReply(listOf(user,WebPart(command),control,timing.copy(heading=true))+end,command))
 }
 @Test fun realmeGenericCopyBoundary(){
  val command="Что уже опубликовано"
  val prefix=listOf(WebPart("Вы сказали",true),WebPart(command))
  val timing=WebPart("Обработка заняла 7s")
  val end=listOf(WebPart("ChatGPT сказал",true),WebPart("Готово"),WebPart("Хороший ответ",button=true))
  for(label in listOf("Копировать","Скопировать","Copy")){
   assertEquals("Готово",webReply(prefix+WebPart(label,button=true)+timing+end,command))
   assertNull(webReply(prefix+WebPart(label)+timing+end,command))
  }
  assertNull(webReply(prefix+WebPart("Поделиться",button=true)+timing+end,command))
 }
 @Test fun realmeCompactReplyToolbar(){
  val prefix=listOf(WebPart("Вы сказали",true),WebPart("Продолжай разработку"),
   WebPart("ChatGPT сказал",true),WebPart("Готово"))
  val copy=WebPart("Копировать",button=true,actionable=true)
  val share=WebPart("Поделиться",button=true,actionable=true)
  fun parse(parts:List<WebPart>)=webReply(parts,"Продолжай разработку")
  assertEquals("Готово",parse(prefix+copy+share))
  assertNull(parse(prefix+copy))
  assertNull(parse(prefix+share))
  assertNull(parse(prefix+copy+share.copy(actionable=false)))
  assertNull(parse(prefix+copy+WebPart("Текст")+share))
  assertNull(parse(prefix+share+copy))
  assertNull(parse(prefix+copy+share+WebPart("ChatGPT сказал",true)))
  assertEquals("Готово",parse(prefix+copy+share+WebPart("Добавить файлы и другое",button=true)))
 }
}
