package com.projectmanagerpro
import org.junit.Assert.*
import org.junit.Test
class QuickCommandsTest {
 @Test fun singleFlight(){
  val q=QuickCommands()
  assertTrue(q.enqueue("Статус"));assertTrue(q.enqueue("Прогресс"))
  assertFalse(q.enqueue("Статус"));assertEquals("Статус",q.claim())
  assertEquals("Статус",q.claim());assertFalse(q.enqueue("Статус"))
  q.confirmed();assertEquals("Прогресс",q.claim());q.confirmed();assertNull(q.claim())
 }
 @Test fun boundedAndCleared(){
  val q=QuickCommands()
  repeat(5){assertTrue(q.enqueue("Команда "+it))}
  assertFalse(q.enqueue("Лишняя"));q.claim();assertEquals(5,q.size)
  q.clear();assertEquals(0,q.size);assertNull(q.claim());assertFalse(q.enqueue(" "))
 }
 @Test fun allFiveLabelsAndPayloads(){
  val q=QuickCommands()
  val names=listOf("Статус","Прогресс","Продолжай","Проверь","Собирай")
  assertEquals(names,QuickCommands.presets)
  names.forEach{assertTrue(q.enqueue("Команда $it",it))}
  names.forEachIndexed{i,name->
   assertEquals("Команда $name",q.claim())
   assertEquals(names.drop(i),q.labels())
   assertFalse(q.enqueue("Команда $name","Другое имя"))
   q.confirmed()
  }
  assertTrue(q.labels().isEmpty())
 }
 @Test fun editorValidation(){
  assertNull(QuickCommands.entry(" ","ответ"))
  assertNull(QuickCommands.entry("я".repeat(25),"ответ"))
  assertNull(QuickCommands.entry("Тест"," "))
  assertNull(QuickCommands.entry("Тест","x".repeat(16001)))
  assertEquals(QuickCommands.Entry("CI","Проверь CI"),QuickCommands.entry(" CI "," Проверь CI "))
 }
}
