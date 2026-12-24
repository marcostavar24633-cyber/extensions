package com.projectmanagerpro

import org.junit.Test
import org.junit.Assert.*

class InfinityTest {
 @Test fun noRepeatedSuggestionsInTwoThousandTurns(){
  val search=Recovery.Search()
  val seen=mutableSetOf<String>()
  repeat(2000){
   val suggestion=search.guidance(it%5+1).substringAfter("Пакет ").substringAfter(", ")
   assertTrue(seen.add(suggestion))
  }
  search.clear()
  assertTrue(search.guidance(1).contains("поиск №1."))
 }
 @Test fun ambiguousRepeatCountsOnce(){
  val e=AntiStuckEngine()
  e.evaluate("Одинаковый ответ",2,turn=1)
  repeat(3){e.evaluate("Одинаковый ответ",2,turn=2)}
  assertEquals(1,e.stalls)
  assertEquals("повтор ответа",e.reason)
 }
 @Test fun differentPromises(){
  val e=AntiStuckEngine()
  listOf("Сначала подготовлю изменения","Я запущу тесты","Следующий шаг — сборка","Теперь внесу правки").forEachIndexed{i,response->
   assertEquals(i+1,e.evaluate(response,3,infinity=true).step)
  }
 }
 @Test fun unverifiedReportsAndSafety(){
  val e=AntiStuckEngine()
  repeat(12){i->
   val d=e.evaluate("Исправил файл $i. Прошли ${i+1} тестов",3,github=true,infinity=true)
   assertEquals(i%5+1,d.step)
   assertEquals(i/5+1,e.cycle)
   assertEquals(i>0 && i%5==0,d.newCycle)
   assertTrue(e.reason.contains("GitHub"))
  }
  e.evaluate("Готово",3,github=true,verifiedChange=true,infinity=true)
  assertEquals(0,e.stalls)
  assertEquals("",e.reason)
  assertEquals(1,e.cycle)
  for(text in listOf("Нужно ваше разрешение","Безопасных вариантов больше нет","Требуется доступ","Предоставьте доступ","Жду вашего разрешения","Нет безопасных задач","ПРОГРЕСС НЕВОЗМОЖЕН","Удалить данные?"))
   assertNotNull(e.evaluate(text,3,github=true,infinity=true,verifiedChange=true).stop)
 }
 @Test fun cycleClockAndCustomCommands(){
  val queue=java.util.ArrayDeque<Pair<Runnable,Long>>()
  val sends=mutableListOf<Pair<Long,String>>()
  var now=0L
  var state=SessionEngine.State()
  val config=SessionEngine.Config("Цель",2,infinity=true,commands=(1..5).map{"Замена-$it"})
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{
    sends.add(now to command)
    return SessionEngine.Result.CONFIRMED
   }
   override fun completedResponse()="Нет изменений"
  },{config},{state=it},{now},{r,d->queue.add(r to d)})
  session.start()
  repeat(120){
   if(sends.size<7){val (r,d)=queue.remove();now+=d;r.run()}
  }
  assertEquals(7,sends.size)
  for(i in 1..5)assertTrue(sends[i].second.contains("Замена-$i"))
  assertNotEquals(sends[1].second,sends[6].second)
  assertEquals(61000L,sends[6].first-sends[5].first)
  assertEquals(2,state.cycle)
  assertEquals(1,state.level)
 }

 @Test fun noResultEvenWithUnrelatedWording(){
  val e=AntiStuckEngine()
  listOf("Изучаю структуру","Осталось разобраться с очередью","Перехожу к сборке").forEachIndexed{i,response->
   assertEquals(i+1,e.evaluate(response,3,infinity=true).step)
  }
 }
 @Test fun freshCheckWaitsAndRejectsRevertedTree(){
  var now=0L
  var state=SessionEngine.State()
  val queue=java.util.ArrayDeque<Pair<Runnable,Long>>()
  var finish:(()->Unit)?=null
  var sends=0
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun refreshFiles(done:()->Unit){finish=done}
   override fun attempt(command:String):SessionEngine.Result{
    sends++
    return SessionEngine.Result.CONFIRMED
   }
   override fun completedResponse()="Исправил сборку, тесты прошли"
  },{SessionEngine.Config("Цель",1,github=true,infinity=true)},{state=it},{now},{r,d->queue.add(r to d)})
  fun tick(){val(r,d)=queue.remove();now+=d;r.run()}
  val a=VerifiedProgress.Snapshot("org/project","main","a".repeat(40),tree="b".repeat(40))
  val b=a.copy(sha="c".repeat(40),tree="d".repeat(40),parents=setOf(a.sha))
  val revert=a.copy(sha="e".repeat(40),parents=setOf(b.sha))
  session.start()
  tick()
  assertEquals(0,sends)
  session.observeGitHub(a)
  tick();tick()
  session.observeGitHub(b)
  repeat(4){tick()}
  assertEquals(1,sends)
  session.observeGitHub(revert)
  finish!!();tick()
  assertEquals(1,state.stalls)
  tick();tick()
  session.observeGitHub(b.copy(parents=emptySet(),comparedBase=revert.sha))
  finish!!();tick()
  assertEquals(0,state.stalls)
  tick();tick()
  session.observeGitHub(null)
  finish!!();tick()
  assertEquals(1,state.stalls)
 }
 @Test fun searchBatchBoundaryAndReset(){
  val search=Recovery.Search()
  val first=search.guidance(1)
  repeat(998){search.guidance(1)}
  assertTrue(search.guidance(1).contains("поиск №1000. Пакет 1,"))
  val next=search.guidance(1)
  assertTrue(next.contains("поиск №1001. Пакет 2,"))
  assertTrue(next.contains("наблюдаемость"))
  assertNotEquals(first.substringAfter("Пакет 1, "),next.substringAfter("Пакет 2, "))
  repeat(999){search.guidance(1)}
  assertTrue(search.guidance(1).contains("поиск №2001. Пакет 3, основной сценарий"))
  search.clear()
  assertEquals(first,search.guidance(1))
 }

 @Test fun recoveryJournalTracksVerifiedResultsAndResets(){
  val e=AntiStuckEngine()
  e.evaluate("Нет изменений",3,github=true,infinity=true)
  assertEquals(listOf("suggested"),e.recoveryAttempts().map{it.outcome})
  e.evaluate("Исправил файл",3,github=true,infinity=true)
  assertEquals(listOf("unverified","suggested"),e.recoveryAttempts().map{it.outcome})
  e.evaluate("Готово",3,github=true,infinity=true,verifiedChange=true)
  assertEquals(listOf("unverified","verified"),e.recoveryAttempts().map{it.outcome})
  e.reset(false)
  assertEquals(2,e.recoveryAttempts().size)
  e.reset()
  assertTrue(e.recoveryAttempts().isEmpty())
 }
 @Test fun recoveryJournalMemoryIsBounded(){
  val search=Recovery.Search()
  repeat(2005){search.guidance(1);search.recordOutcome(false)}
  val attempts=search.recentAttempts()
  assertEquals(2000,attempts.size)
  assertEquals(6L,attempts.first().number)
  assertEquals(2005L,attempts.last().number)
  assertTrue(attempts.all{it.outcome=="unverified"})
 }
 @Test fun duplicateTurnCannotOverwriteRecoveryOutcome(){
  val e=AntiStuckEngine()
  e.evaluate("Нет изменений",3,turn=1,github=true,infinity=true)
  e.evaluate("Нет изменений",3,turn=2,github=true,infinity=true)
  val before=e.recoveryAttempts()
  e.evaluate("Готово",3,turn=2,github=true,infinity=true,verifiedChange=true)
  e.evaluate("Готово",3,turn=1,github=true,infinity=true,verifiedChange=true)
  assertEquals(before,e.recoveryAttempts())
  e.evaluate("Готово",3,turn=3,github=true,infinity=true,verifiedChange=true)
  assertEquals(listOf("unverified","verified"),e.recoveryAttempts().map{it.outcome})
 }
 @Test fun repeatedSearchDefersUnverifiedOutcome(){
  for(verified in listOf(false,true)){
   val search=Recovery.Search()
   search.guidance(1)
   val first=search.recentAttempts().last()
   search.recordOutcome(verified)
   repeat(1999){search.guidance(1)}
   val seen=mutableSetOf<Triple<String,String,String>>()
   repeat(2000){i->
    search.guidance(1)
    val a=search.recentAttempts().last()
    val key=Triple(a.area,a.scope,a.method)
    assertTrue(seen.add(key))
    val original=key==Triple(first.area,first.scope,first.method)
    assertEquals(if(verified)i==0 else i==1999,original)
   }
   assertEquals(2000,seen.size)
  }
 }
 @Test fun deferredFailureSurvivesJournalEviction(){
  val search=Recovery.Search()
  search.guidance(1)
  search.recordOutcome(false)
  repeat(3998){search.guidance(1)}
  assertTrue(search.recentAttempts().none{it.number==1L})
  val retry=search.guidance(1)
  assertTrue(retry.contains("поиск №1)"))
  search.recordOutcome(true)
  val next=search.guidance(1)
  assertTrue(next.contains("основной сценарий"))
  assertFalse(next.contains("Комбинация уже не дала"))
  search.clear()
  assertFalse(search.guidance(1).contains("Комбинация уже не дала"))
 }
 @Test fun allUnverifiedCombinationsStillAllowNextCycle(){
  val search=Recovery.Search()
  repeat(2000){search.guidance(1);search.recordOutcome(false)}
  val next=search.guidance(1)
  assertTrue(next.contains("поиск №2001"))
  assertTrue(next.contains("Комбинация уже не дала подтверждённого результата"))
 }
 @Test fun resolvedSearchOutcomeCannotBeOverwritten(){
  val search=Recovery.Search()
  search.recordOutcome(true)
  assertTrue(search.recentAttempts().isEmpty())
  for(verified in listOf(false,true)){
   search.guidance(1)
   search.recordOutcome(verified)
   val before=search.recentAttempts()
   search.recordOutcome(!verified)
   assertEquals(before,search.recentAttempts())
  }
 }
}
