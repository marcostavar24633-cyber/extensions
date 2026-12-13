package com.projectmanagerpro

/** Accessibility document order, not screen coordinates. No transcript is persisted. */
data class WebPart(val text:String,val heading:Boolean=false,val button:Boolean=false)

private val userHeadings=setOf("you said","вы сказали","вы написали","вы")
private val botHeadings=setOf("chatgpt said","chatgpt ответил","chatgpt сказал","chatgpt")
private val feedback=setOf("good response","bad response","хороший ответ","плохой ответ",
 "like response","dislike response","понравился ответ","не понравился ответ",
 "good answer","bad answer","thumbs up","thumbs down","нравится","не нравится",
 "ответ понравился","ответ не понравился","хороший ответ chatgpt","плохой ответ chatgpt")
private fun normalized(value:String)=value.replace(Regex("[\\s\\u00a0\\u200b]+")," ").trim()
private val copyLabels=setOf("copy","copy response","copy answer","копировать","копировать ответ","скопировать ответ","скопировать")
private val readLabels=setOf("read aloud","прочитать вслух","читать вслух","озвучить","чтение вслух","прочесть вслух")

fun webReply(parts:List<WebPart>,command:String):String? {
 if(command.isBlank())return null
 fun WebPart.role()=if(heading)normalized(text).removeSuffix(":").lowercase() else ""
 val lastUser=parts.indexOfLast{it.role() in userHeadings}
 if(lastUser<0)return null
 val turn=parts.drop(lastUser+1)
 val bot=turn.indexOfFirst{it.role() in botHeadings}
 if(bot<1 || turn.drop(bot+1).any{it.role() in botHeadings})return null
 val prompt=turn.take(bot).filterNot{it.button}.joinToString("\n"){it.text}
 if(normalized(prompt)!=normalized(command))return null
 val body=turn.drop(bot+1)
 val end=body.indexOfFirst{it.button && normalized(it.text).lowercase() in feedback}.let { direct ->
  if(direct>=0)direct else body.indexOfFirst{it.button && normalized(it.text).lowercase() in copyLabels}.takeIf { copy ->
   copy>=1 && body.drop(copy+1).any{it.button && normalized(it.text).lowercase() in readLabels}
  } ?: -1
 }
 if(end<1)return null
 return body.take(end).filterNot{it.button}.joinToString("\n"){it.text}.takeIf{it.isNotBlank()}
}

fun userTurns(parts:List<WebPart>)=parts.count{
 it.heading && it.text.trim().removeSuffix(":").lowercase() in userHeadings
}

// A short reply can finish between two polls. Require exactly one additional
// user turn and the same completed response on two separate observations.
class FastReply {
 private var before:Int?=null
 private var sample:String?=null
 fun begin(count:Int?){before=count;sample=null}
 fun observe(count:Int?,answer:String?,empty:Boolean):Boolean {
  val baseline=before
  if(!empty || baseline==null || count!=baseline+1 || answer.isNullOrBlank()){
   sample=null
   return false
  }
  val repeated=sample==answer
  sample=answer
  return repeated
 }
}
