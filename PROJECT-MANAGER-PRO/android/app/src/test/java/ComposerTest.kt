package com.projectmanagerpro

import org.junit.Test

class ComposerTest {
 @Test fun realmeBeforeSendAppears(){
  val field=Composer("\n",null,false,true,0,0)
  check(field.canPrepare(0,false,false))
  check(field.canPrepare(1,true,false))
  check(!field.canPrepare(1,false,false))
  check(!field.canPrepare(2,true,true))
  check(!field.copy(chrome=false).canPrepare(0,false,true))
  check(!field.copy(selectionStart=-1,selectionEnd=-1).canPrepare(0,false,true))
  check(!field.copy(selectionEnd=1).canPrepare(0,false,true))
  for(text in listOf("а"," ","\n\n","текст\n","\n1")){
   check(!field.copy(value=text).canPrepare(0,false,true))
  }
  check(field.copy(value="").canPrepare(0,false,knownHint("Спросить ChatGPT")))
  check(!field.copy(value="").canPrepare(0,false,false))
 }
 @Test fun manualReaderUsesTheSameUniqueEmptyField(){
  val field=Composer("\n",null,false,true,0,0)
  check(field.manualReplyWitness(1,0,false,false,true))
  check(field.copy(selectionStart=1,selectionEnd=1).manualReplyWitness(1,0,false,false,true))
  check(field.manualReplyWitness(1,1,true,false,true))
  check(!field.manualReplyWitness(0,0,false,false,true))
  check(!field.manualReplyWitness(2,0,false,false,true))
  check(!field.manualReplyWitness(1,0,false,false,false))
  check(!field.manualReplyWitness(1,2,true,false,true))
  check(!field.copy(value="Draft").manualReplyWitness(1,0,false,false,true))
  check(!field.copy(selectionEnd=1).manualReplyWitness(1,0,false,false,true))
  check(!field.copy(chrome=false).manualReplyWitness(1,0,false,false,true))
 }
 @Test fun chromePlaceholder(){
  val field=Composer("Поручите что угодно",null,false,true,-1,-1)
  check(field.empty(true))
  check(field.copy(value="Запросите внесение дополнительных изменений…").empty(true))
  check(!field.empty(false))
  check(!field.copy(selectionStart=1).empty(true))
  check(!field.copy(chrome=false).empty(true))
 }
 @Test fun realmeEmptyEditor(){
  for(marker in listOf("\n","\r","\u200B","\uFEFF","\u00A0","\u2028","\u2029")){
   val field=Composer(marker,null,false,true,0,0)
   check(field.empty(true))
   check(!field.empty(false))
   check(!field.copy(chrome=false).empty(true))
   check(!field.copy(selectionEnd=1).empty(true))
   check(!field.copy(selectionStart=-1,selectionEnd=-1).empty(true))
   check(!field.copy(value=marker+"я").empty(true))
  }
 }
 @Test fun oneCharacterDraft(){
  for(value in listOf("а","1","?"," ","\t","\uFFFC","\n\n")){
   val field=Composer(value,null,false,true,0,0)
   check(!field.empty(true))
   check(!field.diagnostic().contains("U+"))
  }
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
