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
}
