package com.projectmanagerpro

import org.junit.Test

class ComposerTest {
 @Test fun chromePlaceholder(){
  val field=Composer("Поручите что угодно",null,false,true,-1,-1)
  check(field.empty(true))
  check(field.copy(value="Запросите внесение дополнительных изменений…").empty(true))
  check(!field.empty(false))
  check(!field.copy(selectionStart=1).empty(true))
  check(!field.copy(chrome=false).empty(true))
 }
 @Test fun preserveDraft(){
  val field=Composer("Мой текст","Поручите что угодно",false,true,0,0)
  check(!field.empty(true))
  check(!field.copy(value=" ").empty(true))
  check(!field.copy(value="Поручите что угодно ещё").empty(true))
  check(field.copy(value="").empty(false))
  check(field.copy(value="Подсказка",showingHint=true).empty(false))
 }
}
