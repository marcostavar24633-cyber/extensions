package com.projectmanagerpro

import org.junit.Assert.*
import org.junit.Test

class ModelPickerPolicyTest {
 @Test fun exactKnownLabelsOnly(){
  assertEquals(SolLevel.INSTANT,SolLevel.parse("6.2 Sol Instant"))
  assertEquals(SolLevel.MEDIUM,SolLevel.parse("6.2 Sol Средний"))
  assertEquals(SolLevel.MEDIUM,SolLevel.parse("6.2 Sol Medium"))
  assertNull(SolLevel.parse("Выбрать 6.2 Sol Instant"))
  assertNull(SolLevel.parse("6.3 Astra"))
  assertNull(SolLevel.parse("6.2 Sol High"))
 }
 @Test fun exactMenuOpenerOnly(){
  assertTrue(ModelPickerPolicy.isOpener("Выбрать модель"))
  assertTrue(ModelPickerPolicy.isOpener(" Select model "))
  assertTrue(ModelPickerPolicy.isOpener("Choose model"))
  assertFalse(ModelPickerPolicy.isOpener("6.2 Sol Instant"))
  assertFalse(ModelPickerPolicy.isOpener("Выбрать модель 6.2 Sol"))
  assertFalse(ModelPickerPolicy.isOpener("Отправить"))
 }
 @Test fun composerButtonNeedsExactAccessibleNameAndClick(){
  fun button(vararg labels:String)=ModelPickerPolicy.isComposerModelButton(true,true,labels.toList())
  assertTrue(button("Выбрать модель"))
  assertTrue(button("Instant","Select model"))
  assertTrue(button("6.2 Sol Средний"))
  assertFalse(button("Instant"))
  assertFalse(button("6.3 Astra"))
  assertFalse(button("Ответ: Выбрать модель"))
  assertFalse(ModelPickerPolicy.isComposerModelButton(false,true,listOf("Select model")))
  assertFalse(ModelPickerPolicy.isComposerModelButton(true,false,listOf("Select model")))
 }
 @Test fun confirmedFiveLevelSliderOnly(){
  assertEquals(1f,ModelPickerPolicy.target("6.2 Sol Instant",0f,4f,0f,SolLevel.MEDIUM))
  assertEquals(0f,ModelPickerPolicy.target("6.2 Sol Средний",0f,4f,1f,SolLevel.INSTANT))
  assertNull(ModelPickerPolicy.target("6.2 Sol Instant",0f,4f,1f,SolLevel.MEDIUM))
  assertNull(ModelPickerPolicy.target("6.2 Sol Instant",0f,100f,0f,SolLevel.MEDIUM))
  assertNull(ModelPickerPolicy.target("6.2 Sol Instant",1f,5f,1f,SolLevel.MEDIUM))
  assertNull(ModelPickerPolicy.target("6.2 Sol Instant",0f,4f,Float.NaN,SolLevel.MEDIUM))
 }
 @Test fun physicalDragUsesLiveBoundsInBothDirections(){
  val bounds=ModelBounds(100,300,340,340)
  val window=ModelBounds(0,0,500,700)
  val forward=ModelDragPolicy.plan(bounds,window,SolLevel.INSTANT,0f,4f,0f,SolLevel.MEDIUM,emptyList())
  assertEquals(ModelDrag(120f,170f,320f),forward)
  assertEquals(ModelDrag(170f,120f,320f),
   ModelDragPolicy.plan(bounds,window,SolLevel.MEDIUM,0f,4f,1f,SolLevel.INSTANT,emptyList()))
  assertEquals(ModelDrag(140f,190f,330f),
   ModelDragPolicy.plan(ModelBounds(120,310,360,350),window,SolLevel.INSTANT,0f,4f,0f,SolLevel.MEDIUM,emptyList()))
 }
 @Test fun rejectsObstaclesAndAmbiguousGeometry(){
  val b=ModelBounds(100,300,340,340)
  val w=ModelBounds(0,0,500,700)
  fun plan(bounds:ModelBounds=b,window:ModelBounds=w,obstacles:List<ModelBounds> = emptyList(),
           current:Float=0f,max:Float=4f,requested:SolLevel=SolLevel.MEDIUM)=
    ModelDragPolicy.plan(bounds,window,SolLevel.INSTANT,0f,max,current,requested,obstacles)
  assertNull(plan(obstacles=listOf(ModelBounds(130,310,150,320))))
  assertNotNull(plan(obstacles=listOf(ModelBounds(0,0,90,90))))
  assertNull(plan(bounds=ModelBounds(100,300,130,600)))
  assertNull(plan(bounds=ModelBounds(100,300,340,300)))
  assertNull(plan(bounds=ModelBounds(-1,300,340,340)))
  assertNull(plan(window=ModelBounds(0,0,300,700)))
  assertNull(plan(current=1f))
  assertNull(plan(max=100f))
  assertNull(plan(requested=SolLevel.INSTANT))
 }
 @Test fun menuPollingIsBounded(){
  assertTrue(ModelMenuSafety.canWait(350,1))
  assertTrue(ModelMenuSafety.canWait(6650,19))
  assertFalse(ModelMenuSafety.canWait(7000,19))
  assertFalse(ModelMenuSafety.canWait(500,20))
  assertFalse(ModelMenuSafety.canWait(-1,1))
 }
 @Test fun menuCanCoverPreviouslyCheckedEditor(){
  fun allowed(age:Long=5000,unchanged:Boolean=true,editors:Int=0,empty:Boolean=false,
              busy:Boolean=false,keyboard:Boolean=false,menu:Boolean=true)=
   ModelMenuSafety.permits(age,unchanged,editors,empty,busy,keyboard,menu)
  assertTrue(allowed())
  assertTrue(allowed(editors=1,empty=true))
  assertFalse(allowed(editors=1))
  assertFalse(allowed(editors=2,empty=true))
  assertFalse(allowed(unchanged=false))
  assertFalse(allowed(age=10001))
  assertFalse(allowed(age=-1))
  assertFalse(allowed(busy=true))
  assertFalse(allowed(keyboard=true))
  assertFalse(allowed(menu=false))
 }
}

