package com.projectmanagerpro
import org.junit.Assert.*
import org.junit.Test

class NativeReplyReaderTest {
 private fun text(s:String,y:Int)=AxReplyNode(text=s,left=0,top=y,right=280,bottom=y+30)
 private fun btn(s:String,y:Int)=AxReplyNode(control=s,left=0,top=y,right=30,bottom=y+20)
 private fun row(s:String,y:Int,controls:List<String> = listOf("rating"),prompt:String="MODEL_NEXT: STOP"):AxReplyNode {
  val u=AxReplyNode(children=listOf(text(prompt,y),btn("edit",y+32)))
  val body=AxReplyNode(left=0,top=y+60,right=280,bottom=y+90,children=listOf(text(s,y+60)))
  val bar=AxReplyNode(left=0,top=y+95,right=160,bottom=y+115,children=controls.map{btn(it,y+95)})
  return AxReplyNode(left=0,top=y,right=320,bottom=y+115,children=listOf(u,body,bar))
 }
 private fun inspect(vararg rows:AxReplyNode)=NativeReplyReader.inspect(AxReplyNode(children=rows.toList()))
 @Test fun ratingOnlyAndCopyVoice(){
  val a=inspect(row("Old",0),row("MODEL_NEXT: HIGH",130))
  assertEquals("completed",a.state);assertEquals("HIGH",a.target);assertEquals(2,a.panels)
  assertNotNull(a.stamp)
  assertEquals(a.stamp,inspect(row("Old",0),row("MODEL_NEXT: HIGH",130)).stamp)
  assertNotEquals(a.stamp,inspect(row("Old",0),row("MODEL_NEXT: MEDIUM",130)).stamp)
  assertEquals("MEDIUM",inspect(row("Old",0,listOf("copy","voice")),row("MODEL_NEXT: MEDIUM",130,listOf("copy","voice"))).target)
 }
 @Test fun doNotBorrowPromptOrIsolatedCopy(){
  assertNull(inspect(row("Old",0),row("No directive",130)).target)
  assertNotEquals("completed",inspect(row("Old",0,listOf("copy")),row("MODEL_NEXT: HIGH",130,listOf("copy"))).state)
  assertNotEquals("completed",inspect(row("MODEL_NEXT: HIGH",0)).state)
  assertNull(inspect(row("Old",0),row("MODEL_NEXT: HIGH\nMODEL_NEXT: STOP",130)).target)
  assertNull(inspect(row("Old",0),row("MODEL_NEXT: HIGH\nLater text",130)).target)
 }
 @Test fun refuseTailAndGeneration(){
  assertEquals("unconfirmed-tail",inspect(row("Old",0),row("MODEL_NEXT: HIGH",130),text("New unknown tail",270)).state)
  assertEquals("generating",inspect(row("Old",0),row("MODEL_NEXT: HIGH",130),btn("stop",270)).state)
  assertNull(inspect(row("Old",0),row("MODEL_NEXT: HIGH",130,listOf("rating","edit"))).target)
 }
 @Test fun flattenedHorizontalToolbarAndSingleCandidate(){
  val body=AxReplyNode(text="MODEL_NEXT: MEDIUM",left=0,top=10,right=280,bottom=50)
  fun action(k:String,x:Int)=AxReplyNode(control=k,left=x,top=60,right=x+25,bottom=85)
  val row=AxReplyNode(left=0,top=0,right=320,bottom=90,children=listOf(body,action("copy",0),action("rating",35),action("voice",70)))
  val result=inspect(row)
  assertEquals("single-candidate",result.state);assertEquals("MEDIUM",result.target)
  assertTrue(result.controls.contains("voice=1"))
  assertNull(inspect(row,text("New prompt",100)).target)
  assertNull(inspect(AxReplyNode(children=listOf(body,action("copy",0),action("voice",70)))).target)
 }
 @Test fun terminalDirectiveAgreesWithSemanticReader(){
  val old=row("Old",0)
  assertEquals("MEDIUM",inspect(old,row("MODEL_NEXT:\nMEDIUM",130)).target)
  assertNull(inspect(old,row("```\nMODEL_NEXT: HIGH",130)).target)
  assertNull(inspect(old,row("~~~\nMODEL_NEXT: HIGH",130)).target)
  assertNull(inspect(old,row("```\n~~~\nMODEL_NEXT: HIGH",130)).target)
  assertNull(inspect(old,row("> MODEL_NEXT: HIGH",130)).target)
  assertNull(inspect(old,row("MODEL_NEXT: HIGH\nMODEL_NEXT:\nSTOP",130)).target)
  assertEquals("STOP",inspect(old,row("```\nexample\n```\nMODEL_NEXT: STOP",130)).target)
 }
 @Test fun repeatedFlatPanelsMatchWrappedWitnesses(){
  fun flat(s:String,y:Int,kinds:List<String>,xs:List<Int> = kinds.indices.map{it*35},dy:Int=0):AxReplyNode {
   val prompt=AxReplyNode(children=listOf(text("MODEL_NEXT: STOP",y),btn("edit",y+32)))
   val body=AxReplyNode(text=s,left=0,top=y+60,right=280,bottom=y+90)
   val actions=kinds.mapIndexed{i,k->AxReplyNode(control=k,left=xs[i],top=y+95+if(i==0)0 else dy,right=xs[i]+25,bottom=y+115+if(i==0)0 else dy)}
   return AxReplyNode(left=0,top=y,right=320,bottom=y+145,children=listOf(prompt,body)+actions)
  }
  for(kinds in listOf(listOf("copy","voice"),listOf("rating"),listOf("copy","rating"),listOf("rating","rating"))){
   val a=inspect(flat("Old",0,kinds),flat("MODEL_NEXT: HIGH",170,kinds))
   assertEquals(kinds.toString(),"completed",a.state)
   assertEquals("HIGH",a.target)
   assertEquals(2,a.panels)
   assertNull(inspect(flat("MODEL_NEXT: HIGH",0,kinds)).target)
  }
  val pair=listOf("copy","voice")
  for(xs in listOf(listOf(0,200),listOf(0,20))){
   assertNull(inspect(flat("Old",0,pair,xs),flat("MODEL_NEXT: HIGH",170,pair,xs)).target)
  }
  assertNull(inspect(flat("Old",0,pair,dy=12),flat("MODEL_NEXT: HIGH",170,pair,dy=12)).target)
  assertNull(inspect(flat("Old",0,listOf("copy","copy","voice")),flat("MODEL_NEXT: HIGH",170,listOf("copy","copy","voice"))).target)
  assertNull(inspect(flat("Old",0,listOf("copy","rating","edit")),flat("MODEL_NEXT: HIGH",170,listOf("copy","rating","edit"))).target)
  assertNull(inspect(flat("Old",0,pair),flat("MODEL_NEXT: HIGH",170,pair),text("New request",340)).target)
  assertNull(inspect(flat("Old",0,pair),flat("MODEL_NEXT: HIGH",170,pair),btn("stop",340)).target)
 }
 @Test fun controlLabelsAreExact(){
  assertEquals("rating",NativeReplyReader.control(listOf("Оценить ответ"),null))
  assertEquals("voice",NativeReplyReader.control(listOf("Озвучить ответ"),null))
  assertEquals("other",NativeReplyReader.control(listOf("Оценить ответ и отправить"),null))
  assertEquals("edit",NativeReplyReader.control(listOf("Редактировать сообщение"),null))
 }
}
