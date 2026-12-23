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
 @Test fun confirmedFiveLevelSliderOnly(){
  assertEquals(1f,ModelPickerPolicy.target("6.2 Sol Instant",0f,4f,0f,SolLevel.MEDIUM))
  assertEquals(0f,ModelPickerPolicy.target("6.2 Sol Средний",0f,4f,1f,SolLevel.INSTANT))
  assertNull(ModelPickerPolicy.target("6.2 Sol Instant",0f,4f,1f,SolLevel.MEDIUM))
  assertNull(ModelPickerPolicy.target("6.2 Sol Instant",0f,100f,0f,SolLevel.MEDIUM))
  assertNull(ModelPickerPolicy.target("6.2 Sol Instant",1f,5f,1f,SolLevel.MEDIUM))
  assertNull(ModelPickerPolicy.target("6.2 Sol Instant",0f,4f,Float.NaN,SolLevel.MEDIUM))
 }
}
