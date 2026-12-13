package com.projectmanagerpro

import org.junit.Test
import org.junit.Assert.*

class CompactToolbarTest {
 private val command="Продолжай"
 private val reply="Изменений в проекте нет. Новых коммитов не появилось."
 private val turn=listOf(WebPart("Вы сказали:",true),WebPart(command),WebPart("17:00"),
  WebPart("ChatGPT сказал:",true),WebPart(reply))
 private val toolbar=listOf("Копировать","Добавить файлы и другое","GPT-6.3 Astra   Лёгкое",
  "Диктовать","Отправить","Настройка и управление Google Chrome").map{WebPart(it,button=true,actionable=true)}
 @Test fun requiresFreshTurnAndFiveStableSeconds(){
  val gate=ResponseGate()
  gate.begin(null,3)
  val parts=turn+toolbar
  for(count in listOf(2,3,5,null))assertNull(parseWebReply(parts,command,gate.newUserTurn(count)).answer)
  val result=parseWebReply(parts,command,gate.newUserTurn(4))
  assertTrue(result.compact);assertEquals(reply,result.answer)
  fun poll(t:Long,busy:Boolean=false)=gate.observe(result.answer,busy,t,result.compact,4)
  assertNull(poll(0));assertNull(poll(3000,true));assertNull(poll(4000))
  assertNull(poll(8999));assertEquals(reply,poll(9000))
 }
 @Test fun pastedDiagnosticIsNotTheCommand(){
  val previous=turn.toMutableList()
  previous[1]=WebPart("Узел 1: Продолжай \nУзел 2: 16:59")
  assertNull(parseWebReply(previous+toolbar,command,true).answer)
  assertEquals(reply,parseWebReply(previous+toolbar+turn+toolbar,command,true).answer)
 }
 @Test fun rejectPartialOrAmbiguousToolbars(){
  for(tail in listOf(toolbar.take(1),toolbar.take(4),toolbar.drop(1),toolbar+toolbar,
   listOf(toolbar.first().copy(actionable=false))+toolbar.drop(1),
   toolbar.take(1)+WebPart("Ещё идёт ответ")+toolbar.drop(1))){
   assertNull(parseWebReply(turn+tail,command,true).answer)
  }
  assertNull(parseWebReply(turn+toolbar,command,false).answer)
  assertNull(parseWebReply(turn.dropLast(1)+toolbar,command,true).answer)
 }
}
