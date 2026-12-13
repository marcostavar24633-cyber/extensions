package com.projectmanagerpro

import org.junit.Test
import com.projectmanagerpro.ScrollPlan.Action.*

class ScrollPlanTest {
 @Test fun fixedArrowWithArea(){
  val plan=ScrollPlan()
  check(List(5){plan.next(1,true)}==listOf(ARROW,AREA,ARROW,AREA,ARROW))
  plan.reset()
  check(plan.next(1,true)==ARROW)
 }
 @Test fun fixedArrowOnly(){
  val plan=ScrollPlan()
  repeat(3){check(plan.next(1,false)==ARROW)}
 }
 @Test fun ambiguousControls(){
  val plan=ScrollPlan()
  check(plan.next(2,true)==NONE)
  check(plan.next(0,false)==NONE)
  check(plan.next(0,true)==AREA)
  check(plan.next(1,true)==ARROW)
 }
 @Test fun exactControls(){
  check(ScrollControl.matches(listOf("Прокрутить вниз, кнопка…"),null))
  check(ScrollControl.matches(listOf("Scroll to bottom, button."),null))
  check(!ScrollControl.matches(listOf("Send message","Как прокрутить вниз"),null))
 }
}
