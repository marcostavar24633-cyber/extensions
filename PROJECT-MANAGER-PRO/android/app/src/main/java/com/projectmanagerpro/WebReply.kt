package com.projectmanagerpro

/** Accessibility document order, not screen coordinates. No transcript is persisted. */
data class WebPart(val text:String,val heading:Boolean=false,val button:Boolean=false)

private val userHeadings=setOf("you said","вы сказали","вы написали","вы")
private val botHeadings=setOf("chatgpt said","chatgpt ответил","chatgpt сказал","chatgpt")
private val feedback=setOf("good response","bad response","хороший ответ","плохой ответ",
 "like response","dislike response","понравился ответ","не понравился ответ",
 "good answer","bad answer","thumbs up","thumbs down","нравится","не нравится",
 "ответ понравился","ответ не понравился","хороший ответ chatgpt","плохой ответ chatgpt","good response button","bad response button","like","dislike","оценить положительно","оценить отрицательно","хороший ответ, кнопка","плохой ответ, кнопка")
private fun normalized(value:String)=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFC).replace(Regex("[\\p{Cf}]"),"").replace(Regex("[\\s\\p{Z}]+")," ").trim()
private fun WebPart.role()=if(heading)normalized(text).trimEnd(':',' ').lowercase(java.util.Locale.ROOT) else ""
private val copyLabels=setOf("copy","copy response","copy answer","копировать","копировать ответ","скопировать ответ","скопировать")
private val readLabels=setOf("read aloud","прочитать вслух","читать вслух","озвучить","чтение вслух","прочесть вслух")

private fun actionLabel(value:String)=normalized(value).lowercase(java.util.Locale.ROOT)
 .removeSuffix(", button").removeSuffix(", кнопка").trimEnd('.', ':', ' ')
fun isReplyAction(value:String)=actionLabel(value) in feedback || actionLabel(value) in copyLabels || actionLabel(value) in readLabels

fun webReply(parts:List<WebPart>,command:String):String? = parseWebReply(parts,command).answer

data class ReplyInspection(val answer:String?,val reason:String)
fun parseWebReply(parts:List<WebPart>,command:String):ReplyInspection {
 if(command.isBlank())return ReplyInspection(null,"нет отправленной команды")
 val lastUser=parts.indexOfLast{it.role() in userHeadings}
 if(lastUser<0)return ReplyInspection(null,"не найден заголовок пользователя")
 val turn=parts.drop(lastUser+1)
 val bot=turn.indexOfFirst{it.role() in botHeadings}
 if(bot<1 || turn.drop(bot+1).any{it.role() in botHeadings})return ReplyInspection(null,"неоднозначный заголовок ответа")
 val promptParts=turn.take(bot).filterNot{it.button}.map{normalized(it.text)}.filter{it.isNotBlank()}
 val expected=normalized(command)
 // Chrome can expose duplicate text nodes and invisible formatting marks.
 // Accept only exact command text, never an arbitrary substring.
 val prompt=promptParts.joinToString(" ")
 val duplicated=promptParts.size>1 && promptParts.any{it==expected} && promptParts.all{it.equals(expected,ignoreCase=true)}
 if(prompt!=expected && !duplicated)return ReplyInspection(null,"команда не совпадает · частей: "+promptParts.size+" · длина: "+prompt.length+"/"+expected.length+" · точных: "+promptParts.count{it==expected}+" · размеры: "+promptParts.joinToString(","){it.length.toString()})
 val body=turn.drop(bot+1)
 val direct=body.indexOfFirst{it.button && actionLabel(it.text) in feedback}
 // A code block may expose its own Copy button. Prefer the last copy
 // preceding a response-level read-aloud action, never an isolated copy.
 val read=body.indexOfLast{it.button && actionLabel(it.text) in readLabels}
 val copy=if(read>0)body.take(read).indexOfLast{it.button && actionLabel(it.text) in copyLabels} else -1
 val end=if(direct>=0)direct else copy
 if(end<1)return ReplyInspection(null,"не найдены действия завершённого ответа")
 val answer=body.take(end).filterNot{it.button}.joinToString("\n"){it.text}.takeIf{it.isNotBlank()}
 return ReplyInspection(answer,if(answer==null)"пустой ответ" else "ответ найден")
}

fun userTurns(parts:List<WebPart>)=parts.count{
 it.role() in userHeadings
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
