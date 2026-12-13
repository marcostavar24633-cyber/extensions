package com.projectmanagerpro

import org.junit.Test
import org.junit.Assert.*

class InfinityTest {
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
  for(text in listOf("Нужно ваше разрешение","Безопасных вариантов больше нет","Требуется доступ","ПРОГРЕСС НЕВОЗМОЖЕН","Удалить данные?"))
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
}
