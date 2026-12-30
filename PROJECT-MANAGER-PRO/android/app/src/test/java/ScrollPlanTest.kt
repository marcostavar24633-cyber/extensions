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

 @Test fun cadenceDefaultAndBounds(){
  check(NativeScrollCadence.DEFAULT_MS==2500)
  check(NativeScrollCadence.clamp(-100)==1000)
  check(NativeScrollCadence.clamp(2500)==2500)
  check(NativeScrollCadence.clamp(25000)==10000)
 }
 @Test fun cadenceSliderMapping(){
  check(NativeScrollCadence.fromProgress(-1)==1000)
  check(NativeScrollCadence.fromProgress(0)==1000)
  check(NativeScrollCadence.fromProgress(3)==2500)
  check(NativeScrollCadence.fromProgress(18)==10000)
  check(NativeScrollCadence.fromProgress(100)==10000)
  check(NativeScrollCadence.progress(1000)==0)
  check(NativeScrollCadence.progress(2500)==3)
  check(NativeScrollCadence.progress(10000)==18)
  check(NativeScrollCadence.progress(2400)==3)
  check(NativeScrollCadence.progress(-100)==0)
  check(NativeScrollCadence.progress(999999)==18)
 }
}
