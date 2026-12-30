package com.projectmanagerpro

import org.junit.Test
import org.junit.Assert.*

class RealmeClockTest {
 private val command="Продолжай"
 private val prompt=WebPart(command)
 private val clock=WebPart("16:59")
 private val copy=WebPart("Копировать",button=true,actionable=true)
 private val reply="Разработка не выполнена. Новых коммитов нет, изменения в исходный код не внесены. Тесты не запускались. Прогресс отсутствует."
 private fun turn(nodes:List<WebPart>,body:String=reply)=listOf(WebPart("Вы сказали:",true))+nodes+
  listOf(WebPart("ChatGPT сказал:",true),WebPart(body),copy,WebPart("Поделиться",button=true,actionable=true))
 @Test fun clockAfterExactPrompt(){
  for(time in listOf("16:59","00:00","23:59","\u200e16:59")){
   val stamp=WebPart(time)
   for(nodes in listOf(listOf(prompt,stamp),listOf(prompt,copy,stamp),listOf(prompt,stamp,copy))){
    assertEquals(reply,webReply(turn(nodes),command))
   }
  }
 }
 @Test fun ambiguousTimesAreNotMetadata(){
  for(extra in listOf("24:00","16:60","16:59 текст","16:59:32","16:5","текст","17:00 завтра"))
   assertNull(webReply(turn(listOf(prompt,WebPart(extra))),command))
  for(nodes in listOf(listOf(clock),listOf(clock,prompt),listOf(prompt,clock,clock),
   listOf(prompt,clock.copy(heading=true)),listOf(prompt,clock.copy(actionable=true)),
   listOf(WebPart("Продолжай 16:59")),listOf(prompt,WebPart("ещё"),clock)))
   assertNull(webReply(turn(nodes),command))
  assertEquals(reply,webReply(turn(listOf(prompt,clock)),"Продолжай 16:59"))
  assertNull(webReply(turn(listOf(prompt,clock)).dropLast(1),command))
 }
 @Test fun completedTurnStartsTimerAndSendsExactlyOnce(){
  var now=0L
  val gate=ResponseGate()
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  val sent=mutableListOf<String>()
  var state=SessionEngine.State()
  var parts=emptyList<WebPart>()
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{
    gate.begin(webReply(parts,command),userTurns(parts));sent.add(command)
    return SessionEngine.Result.CONFIRMED
   }
   override fun completedResponse()=gate.observe(webReply(parts,sent.last()),false,now,false,userTurns(parts))
  },{SessionEngine.Config(command,3,5)},{state=it},{now},{r,d->tasks.add(r to d)})
  fun tick(){val(r,d)=tasks.removeFirst();now+=d;r.run()}
  session.start();tick()
  parts=turn(listOf(prompt,clock)).dropLast(1)
  repeat(4){tick()};assertEquals(0,state.stalls)
  parts=turn(listOf(prompt,clock))
  repeat(3){tick()};assertEquals(1,state.stalls);assertEquals(3,state.remainingSeconds)
  repeat(2){tick()};assertEquals(1,sent.size)
  tick();assertEquals(2,sent.size);assertEquals(command,sent.first());assertTrue(sent.last().startsWith(command));assertTrue(sent.last().contains("конкретную незавершённую задачу"))
  repeat(4){tick()};assertEquals(1,state.stalls)
  parts=parts+turn(listOf(WebPart(sent.last()),WebPart("17:00")),"Продвинуться по проекту не удалось. За текущую итерацию никаких правок не сделано. Сборка не выполнена, результаты тестирования отсутствуют.")
  repeat(3){tick()};assertEquals(2,state.stalls)
  repeat(3){tick()};assertEquals(3,sent.size);assertTrue(sent.last().contains("диагностику"))
 }
 @Test fun activeCiExtendsIntervalButCompletionRestoresUserSetting(){
  var now=0L
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  val sent=mutableListOf<String>()
  var state=SessionEngine.State()
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()="Работа выполнена"
  },{SessionEngine.Config(command,3,5,antiStuck=false,ciWaitSeconds=60)},{state=it},{now},{r,d->tasks.add(r to d)})
  fun tick(){val(r,d)=tasks.removeFirst();now+=d;r.run()}
  session.start();tick()
  val ci=VerifiedProgress.Snapshot("owner/repo","main","a".repeat(40),1,null,"in_progress")
  session.observeGitHub(ci)
  tick();assertEquals(60,state.remainingSeconds)
  repeat(4){tick()};assertEquals(1,sent.size)
  session.observeGitHub(ci.copy(status="completed",conclusion="success"))
  tick();assertEquals(2,sent.size)
 }
}
