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
 @Test fun realme401GenerationThenIdleWithFooter(){
  val gate=ResponseGate()
  gate.begin(null,20)
  val footer=WebPart("ChatGPT может допускать ошибки.")
  val parts=turn+toolbar+footer
  val old=parseWebReply(parts,command,true,false)
  assertNull(old.answer)
  assertTrue(old.reason.contains("после копирования есть текст"))
  assertNull(gate.observe(null,true,5000,true,21))
  val parsed=parseWebReply(parts,command,gate.newUserTurn(21),true)
  assertEquals(reply,parsed.answer)
  assertTrue(parsed.compact)
  assertNull(gate.observe(parsed.answer,false,9000,parsed.compact,21))
  assertNull(gate.observe(parsed.answer,false,11000,parsed.compact,21))
  assertEquals(reply,gate.observe(parsed.answer,false,14000,parsed.compact,21))
  assertNull(parseWebReply(parts,command,false,true).answer)
  assertNull(parseWebReply(parts+WebPart("Остальная часть ответа"),command,true,true).answer)
 }
 @Test fun voiceModeAndNestedCopyRequireGeneration(){
  val buttons=toolbar.toMutableList()
  buttons[0]=buttons.first().copy(actionable=false,structuralRole="кнопка ответа")
  buttons[4]=buttons[4].copy(text="Начать голосовой режим")
  assertNull(parseWebReply(turn+buttons,command,true,false).answer)
  assertEquals(reply,parseWebReply(turn+buttons,command,true,true).answer)
  assertNull(parseWebReply(turn+buttons.take(1),command,true,true).answer)
  assertNull(parseWebReply(turn+buttons+toolbar[4],command,true,true).answer)
 }
 @Test fun threeCharacterDraftBlocksNextSend(){
  var now=0L
  var state=SessionEngine.State()
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  var sends=0
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sends++;return SessionEngine.Result.CONFIRMED}
   override fun problem()=if(now>=31000)"Возможный черновик · символов 3" else null
   override fun editing()=now in 26000L..28999L
   override fun completedResponse():String?=null
  },{SessionEngine.Config(command,5,10)},{state=it},{now},{r,d->tasks.add(r to d)})
  session.start()
  repeat(50){if(tasks.isNotEmpty()){val(r,d)=tasks.removeFirst();now+=d;r.run()}}
  assertEquals(1,sends);assertEquals(1,state.completed);assertEquals(0,state.stalls)
  assertFalse(state.running);assertTrue(state.reason.contains("черновик"))
 }
 @Test fun editingBreaksStableObservation(){
  var now=0L
  var state=SessionEngine.State()
  val queue=java.util.ArrayDeque<Runnable>()
  val gate=ResponseGate()
  gate.begin(null,0)
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String)=SessionEngine.Result.CONFIRMED
   override fun editing()=now==26000L
   override fun interruptObservation()=gate.interruptObservation()
   override fun completedResponse()=gate.observe(reply,false,now,true,1)
  },{SessionEngine.Config(command,5,10)},{state=it},{now},{r,_->queue.add(r)})
  fun tick(t:Long){now=t;queue.removeFirst().run()}
  session.start();tick(0);tick(25000);tick(26000);tick(31000)
  assertEquals(0,state.stalls)
  tick(36000);assertEquals(1,state.stalls);assertEquals(5,state.remainingSeconds)
 }
}
