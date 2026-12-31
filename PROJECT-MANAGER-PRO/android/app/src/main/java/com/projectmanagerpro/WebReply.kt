package com.projectmanagerpro

/** Accessibility document order, not screen coordinates. No transcript is persisted. */
data class WebPart(val text:String,val heading:Boolean=false,val button:Boolean=false,val actionable:Boolean=false,val structuralRole:String="",val composerPrefixVerified:Boolean=false)

private val userHeadings=setOf("you said","вы сказали","вы написали","вы")
private val botHeadings=setOf("chatgpt said","chatgpt ответил","chatgpt сказал","chatgpt")
private val feedback=setOf("good response","bad response","хороший ответ","плохой ответ",
 "like response","dislike response","понравился ответ","не понравился ответ",
 "good answer","bad answer","thumbs up","thumbs down","нравится","не нравится",
 "ответ понравился","ответ не понравился","хороший ответ chatgpt","плохой ответ chatgpt","good response button","bad response button","like","dislike","оценить положительно","оценить отрицательно","хороший ответ, кнопка","плохой ответ, кнопка")
private fun normalized(value:String)=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFC).replace(Regex("[\\p{Cf}]"),"").replace(Regex("[\\s\\p{Z}]+")," ").trim()
private fun WebPart.role()=if(heading)normalized(text).trimEnd(':',' ').lowercase(java.util.Locale.ROOT) else ""
private val copyLabels=setOf("copy","copy response","copy answer","копировать","копировать ответ","скопировать ответ","скопировать")
private val shareLabels=setOf("share","поделиться","share response","поделиться ответом")
private val readLabels=setOf("read aloud","прочитать вслух","читать вслух","озвучить","чтение вслух","прочесть вслух")

private fun actionLabel(value:String)=normalized(value).lowercase(java.util.Locale.ROOT)
 .trimEnd('.', ':', ' ').removeSuffix(", button").removeSuffix(", кнопка").trimEnd('.', ':', ' ')
private val promptActions=setOf("копировать сообщение","скопировать сообщение","изменить сообщение",
 "редактировать сообщение","редактировать запрос","изменить запрос","copy message","edit message","edit prompt","copy prompt",
 "редактировать текст","редактировать промпт","изменить подсказку","редактировать подсказку",
 "копировать запрос","скопировать запрос","копировать подсказку","скопировать подсказку",
 "копировать промпт","скопировать промпт","изменить текст","edit text","copy text")
fun isPromptControl(names:List<String>,actionable:Boolean,id:String?):Boolean {
 if(id in setOf("copy-turn-action-button","edit-turn-action-button"))return true
 return actionable && names.any{actionLabel(it) in promptActions || actionLabel(it) in copyLabels}
}
fun isReplyAction(value:String)=actionLabel(value) in feedback || actionLabel(value) in copyLabels || actionLabel(value) in readLabels || actionLabel(value) in shareLabels

fun webReply(parts:List<WebPart>,command:String):String? = parseWebReply(parts,command).answer

data class ReplyInspection(val answer:String?,val reason:String,val compact:Boolean=false)

// Realme may expose the composer immediately after the final Copy control.
// Only a fresh user turn with a clear composer can use this weaker toolbar.
private val addFiles=setOf("добавить файлы и другое","add files and more","добавить файлы","add files")
private val dictateLabels=setOf("диктовать","dictate")
private val voiceLabels=setOf("начать голосовой режим","голосовой режим","start voice mode","use voice mode")
// Chromium may expose a web control as a clickable View with only a tooltip.
internal fun composerAction(value:String):Boolean {
 val name=actionLabel(value)
 return name in addFiles || name in dictateLabels || name in voiceLabels || sendName(name)
}
private val chromeMenu=setOf("настройка и управление google chrome","customize and control google chrome")
private val footer=setOf("chatgpt может допускать ошибки","chatgpt can make mistakes",
 "chatgpt может допускать ошибки. проверяйте важную информацию","chatgpt can make mistakes. check important info")
private data class CompactCheck(val end:Int=-1,val issue:String="")
private fun compactEnd(body:List<WebPart>,observedGeneration:Boolean):CompactCheck {
 val buttons=body.indices.filter{body[it].button}
 val copies=buttons.filter{actionLabel(body[it].text) in copyLabels}
 // Code snippets also have Copy controls. Only a unique final turn action
 // can disambiguate them after a witnessed generation.
 val tagged=copies.singleOrNull{body[it].structuralRole=="кнопка ответа"}
 val index=copies.singleOrNull() ?: tagged?.takeIf{observedGeneration && it==copies.last()}
  ?: return CompactCheck(issue="копирование: "+copies.size)
 if(index<1)return CompactCheck(issue="нет текста перед кнопкой")
 if(!body[index].actionable && !(observedGeneration && body[index].structuralRole=="кнопка ответа"))
  return CompactCheck(issue="копирование без действия")
 val tail=body.drop(index+1)
 val labels=tail.filter{it.button}.map{actionLabel(it.text)}
 if(labels.firstOrNull() !in addFiles)return CompactCheck(issue="нет панели ввода")
 val dictate=labels.indexOfFirst{it in dictateLabels}
 if(dictate !in 1..2)return CompactCheck(issue="не найдена диктовка")
 val last=labels.getOrNull(dictate+1).orEmpty()
 val voice=observedGeneration && last in voiceLabels
 if(!voice && !sendName(last))return CompactCheck(issue="нет кнопки отправки")
 if(labels.count{sendName(it) || it in voiceLabels}!=1)return CompactCheck(issue="неоднозначная панель")
 // Never truncate an answer at a Copy button inside code. Permit only
 // known UI metadata after observing generation and a return to idle.
 for((position,part) in tail.withIndex()){
  if(part.button || normalized(part.text).isBlank())continue
  // Chrome's own overflow menu can be a clickable View after the composer.
  if(observedGeneration && part.actionable && !part.heading && position==tail.lastIndex &&
   actionLabel(part.text) in chromeMenu)continue
  if(!observedGeneration || part.actionable || part.heading || actionLabel(part.text) !in footer)
   return CompactCheck(issue="после копирования есть текст")
 }
 return CompactCheck(index)
}
// Merge only adjacent role aliases. A separated heading may mark a different turn.
private fun compactRoles(raw:List<WebPart>):List<WebPart> {
 val out=ArrayList<WebPart>(raw.size)
 var previous=0
 for(part in raw){
  val role=when(part.role()){in userHeadings->1;in botHeadings->2;else->0}
  if(role==0 || role!=previous)out.add(part)
  previous=role
 }
 return out
}

private val messageClock=Regex("""(?:[01][0-9]|2[0-3]):[0-5][0-9]""")

private fun matchesPrompt(parts:List<String>,expected:String):Boolean {
 if(expected.isBlank())return false
 // A parent may expose the complete prompt again as split leaf nodes.
 // Consume complete copies only, without dropping unmatched suffixes.
 fun copies(nodes:List<String>):Boolean {
  var offset=0
  var exact=true
  var seen=false
  for(node in nodes){
   if(offset>0){
    if(expected.getOrNull(offset)!=' ')return false
    offset++
   }
   if(!expected.regionMatches(offset,node,0,node.length,true))return false
   exact=exact && expected.startsWith(node,offset)
   offset+=node.length
   if(offset==expected.length){
    seen=seen || exact
    offset=0
    exact=true
   }
  }
  return offset==0 && seen
 }
 if(copies(parts) || copies(parts.filterIndexed{i,v->i==0 || parts[i-1]!=v}))return true
 // Require a complete exact copy and an otherwise identical duplicate.
 return parts.size==2 && parts.first()==expected &&
  parts[1].replace(" ","")==expected.replace(" ","") &&
  parts[1].length<expected.length
}

fun parseWebReply(parts:List<WebPart>,command:String,freshAndClear:Boolean=false,observedGeneration:Boolean=false,baselineOnly:Boolean=false):ReplyInspection {
 val compact=compactRoles(parts)
 if(!baselineOnly && command.isBlank())return ReplyInspection(null,"нет отправленной команды")
 val lastUser=compact.indexOfLast{it.role() in userHeadings}
 if(lastUser<0)return ReplyInspection(null,"не найден заголовок пользователя")
 val turn=compact.drop(lastUser+1)
 val bot=turn.indexOfFirst{it.role() in botHeadings}
 if(bot<1 || turn.drop(bot+1).any{it.role() in botHeadings})return ReplyInspection(null,"неоднозначный заголовок ответа")
 val promptRegion=turn.take(bot)
 val boundary=promptRegion.indexOfFirst{it.button && (actionLabel(it.text) in promptActions || actionLabel(it.text) in copyLabels)}
 // Only a narrowly recognized processing-time label after prompt controls is metadata.
 val timing=Regex("""Обработка заняла [0-9]+ ?(?:s|с|сек\.?|секунд[уы]?|мин\.?)(?: [0-9]+ (?:с|сек\.?))?""",RegexOption.IGNORE_CASE)
 val promptNodes=promptRegion.filterIndexed{i,part->
  !part.button && normalized(part.text).isNotBlank() &&
   !(boundary>=0 && i>boundary && !part.heading && !part.actionable && (timing.matches(normalized(part.text)) || normalized(part.text).equals("Обработка заняла несколько секунд",ignoreCase=true)))
 }
 val promptParts=promptNodes.map{normalized(it.text)}
 val expected=normalized(command)
 // Chrome can expose duplicate text nodes and invisible formatting marks.
 // Accept only exact command text, never an arbitrary substring.
 val prompt=promptParts.joinToString(" ")
 // Realme Chrome can append a separate HH:mm node to the user turn.
 // Prefer the full match so an intentional time in the command is preserved.
 val matched=matchesPrompt(promptParts,expected)
 val stamp=promptNodes.lastOrNull()
 val clockSuffix=!matched && promptParts.size>=2 && stamp!=null &&
  !stamp.heading && !stamp.actionable && messageClock.matches(promptParts.last()) &&
  matchesPrompt(promptParts.dropLast(1),expected)
 if(!baselineOnly && !matched && !clockSuffix){
  val other=promptParts.firstOrNull{!it.equals(expected,true)}
  // Only report structural categories. Never log the prompt or extra text.
  val index=promptParts.indexOfFirst{it!=expected}
  val extra=promptNodes.getOrNull(index)
  val category=when{
   extra==null -> "нет"
   extra.heading -> "заголовок"
   extra.actionable -> "действие"
   isPromptControl(listOf(extra.text),true,null) -> "метка без действия"
   normalized(extra.text).replace(" ","")==expected.replace(" ","") -> "пробелы"
   expected.startsWith(normalized(extra.text)) -> "начало"
   expected.endsWith(normalized(extra.text)) -> "окончание"
   else -> "текст"
  }
  val shape=when{
   other==null -> "нет отличающейся части"
   other.length!=expected.length -> "другая длина"
   else -> "различий по позициям "+other.indices.count{other[it]!=expected[it]}
  }
  return ReplyInspection(null,"команда не совпадает · частей: "+promptParts.size+" · длина: "+prompt.length+"/"+expected.length+
   " · точных: "+promptParts.count{it==expected}+" · "+shape+" · узел "+(index+1)+"/"+(promptParts.getOrNull(index)?.length ?: 0)+" · "+category+" · граница управления "+boundary+" · роль "+(extra?.structuralRole?.ifBlank{"неизвестна"} ?: "нет"))
 }
 val body=turn.drop(bot+1)
 val standard=standardCompletionIndex(body)
 val check=if(standard<0 && freshAndClear && !baselineOnly)compactEnd(body,observedGeneration) else CompactCheck(standard)
 val end=check.end
 if(end<1)return ReplyInspection(null,"не найдены действия завершённого ответа"+if(check.issue.isEmpty())"" else " · "+check.issue)
 val answer=body.take(end).filterNot{it.button}.joinToString("\n"){it.text}.takeIf{it.isNotBlank()}
 return ReplyInspection(answer,if(answer==null)"пустой ответ" else "ответ найден",compact=standard<0 && answer!=null)
}

// Shared completion witnesses; the legacy automation gate uses the same
// selection logic as before. Manual advisory fallback adds a separate tail check.
private fun standardCompletionIndex(body:List<WebPart>):Int {
 val direct=body.indexOfFirst{it.button && actionLabel(it.text) in feedback}
 // A code block may expose its own Copy button. Prefer the last copy
 // preceding a response-level read-aloud action, never an isolated copy.
 val read=body.indexOfLast{it.button && actionLabel(it.text) in readLabels}
 val copy=if(read>0)body.take(read).indexOfLast{it.button && actionLabel(it.text) in copyLabels} else -1
 // Compact Chrome response toolbar: adjacent actionable Copy + Share.
 val shared=body.indices.lastOrNull{i->i>0 && body[i].button && body[i].actionable &&
  actionLabel(body[i].text) in shareLabels && body[i-1].button && body[i-1].actionable &&
  actionLabel(body[i-1].text) in copyLabels &&
  body.drop(i+1).none{it.role() in botHeadings || it.role() in userHeadings}}?.minus(1) ?: -1
 val standard=if(direct>=0)direct else if(copy>=0)copy else shared
 return standard
}

/** Manual-only tree projection. The path consists of child indices, never UI text or saved IDs. */
internal data class ManualReplyPart(val part:WebPart,val path:List<Int>,val visible:Boolean=true,val actionVerified:Boolean=part.actionable)

/** A previously unknown label may belong to the composer only when its action
 * is a sibling of a verified composer action in a small, isolated common
 * container containing the actual empty editor, Files and Dictate. No text
 * matching, geometry guessing, transcript filtering or automatic send. */
internal fun markManualComposerPrefix(projection:List<ManualReplyPart>):List<WebPart> {
 val parts=projection.map{it.part}
 val editors=parts.indices.filter{parts[it].structuralRole=="semantic-composer"}
 val files=parts.indices.filter{parts[it].button&&parts[it].actionable&&actionLabel(parts[it].text) in addFiles}
 val dictation=parts.indices.filter{parts[it].button&&parts[it].actionable&&actionLabel(parts[it].text) in dictateLabels}
 if(editors.size!=1||files.size!=1||dictation.size!=1||files.single()>=dictation.single())return parts
 val anchors=editors+files+dictation
 if(anchors.any{!projection[it].visible}||(files+dictation).any{!projection[it].actionVerified})return parts
 val scope=anchors.map{projection[it].path}.reduce{left,right->
  left.take(left.zip(right).takeWhile{(a,b)->a==b}.size)
 }
 if(scope.isEmpty())return parts
 val members=projection.indices.filter{projection[it].path.take(scope.size)==scope}
 if(members.size !in 3..16 || members.last()-members.first()+1!=members.size)return parts
 // Do not mistake a broad transcript ancestor for a composer container.
 if(members.any{i->parts[i].let{it.heading||it.button&&(isReplyAction(it.text)||isPromptControl(listOf(it.text),it.actionable,null))}})return parts
 val firstAnchor=anchors.minOrNull()!!
 val prefix=members.filter{it<firstAnchor&&!parts[it].button&&normalized(parts[it].text).isNotBlank()}
 val index=prefix.singleOrNull() ?: return parts
 val item=parts[index]
 // A plain leaf is not evidence. A child of a clickable action is allowed
 // only when the action itself shares a parent with Files or Dictate.
 fun actionPath(i:Int)=projection[i].path.let{path->
  if(!parts[i].actionable&&parts[i].structuralRole=="дочерний узел действия")path.dropLast(1) else path
 }
 if(!projection[index].visible||!projection[index].actionVerified||(!item.actionable&&item.structuralRole!="дочерний узел действия"))return parts
 val path=actionPath(index)
 val parent=path.dropLast(1)
 if(path.size<=scope.size||parent.take(scope.size)!=scope)return parts
 if((files+dictation).none{i->projection[i].path.dropLast(1)==parent})return parts
 return parts.mapIndexed{i,part->if(i==index)part.copy(composerPrefixVerified=true) else part}
}

internal fun semanticReplyCandidate(parts:List<WebPart>,native:AxReplyResult):AxReplyResult {
 fun result(state:String, target:String?=null,stamp:String?=null,extra:String="",fragment:String?=null)=
  AxReplyResult(state,target,native.panels,stamp,listOf(native.controls,extra).filter{it.isNotBlank()}.joinToString(" · "),fragment)
 val roles=compactRoles(parts)
 val lastUser=roles.indexOfLast{it.role() in userHeadings}
 if(lastUser<0)return result("semantic-user")
 val turn=roles.drop(lastUser+1)
 val bot=turn.indexOfFirst{it.role() in botHeadings}
 if(bot<1||turn.drop(bot+1).any{it.role() in botHeadings})return result("semantic-assistant")
 val body=turn.drop(bot+1)
 val end=standardCompletionIndex(body)
 val summary="роли: "+userTurns(parts)+" · "+toolbarSummary(parts)
 val parsed=parseWebReply(parts,"",baselineOnly=true)
 val answer=parsed.answer ?: return result("semantic-boundary",extra=summary)
 if(end<1||answer.length>100000)return result("semantic-boundary",extra=summary)
 // A unique visible known editor is projected as a content-free sentinel.
 // Require two distinct known composer actions near it, and reject unexplained
 // text before the composer zone. Everything here is manual advisory only.
 val tail=body.drop(end)
 val editors=tail.indices.filter{tail[it].structuralRole=="semantic-composer"}
 val files=tail.indices.filter{tail[it].button&&tail[it].actionable&&actionLabel(tail[it].text) in addFiles}
 val dictation=tail.indices.filter{tail[it].button&&tail[it].actionable&&actionLabel(tail[it].text) in dictateLabels}
 val anchors=editors+files+dictation
 val start=if(editors.size==1&&files.size==1&&dictation.size==1&&
   files.single()<dictation.single()&&(anchors.maxOrNull()!! - anchors.minOrNull()!!) <= 16)anchors.minOrNull()!! else -1

 fun verifiedPrefix(i:Int,p:WebPart)=start>=1&&i<start&&p.composerPrefixVerified&&!p.heading&&!p.button&&
   (p.actionable||p.structuralRole=="дочерний узел действия")
 fun unknown(i:Int,p:WebPart)=p.heading||(!p.button&&normalized(p.text).isNotBlank()&&
   actionLabel(p.text) !in footer&&!(p.actionable&&actionLabel(p.text) in chromeMenu)&&!verifiedPrefix(i,p))
 val composerBound=start>=1&&(0 until start).none{unknown(it,tail[it])}
 val firstUnknown=tail.indices.firstOrNull{unknown(it,tail[it])} ?: -1
 val unknownCategory=tail.getOrNull(firstUnknown)?.let{when{
  it.heading->"heading"
  it.actionable->"action"
  it.structuralRole=="дочерний узел действия"->"action-child"
  else->"plain"
 }} ?: "none"
 val tailInfo=summary+" · редактор: "+editors.size+" · файлы: "+files.size+
  " · диктовка: "+dictation.size+" · граница: "+start+" · неизвестный узел: "+firstUnknown+
  " · тип: "+unknownCategory+" · подтверждённый префикс: "+tail.indices.count{verifiedPrefix(it,tail[it])}
 val tailConfirmed=firstUnknown<0||composerBound
 val directive=terminalDirective(listOf(answer))
 val target=directive.target
 val diagnostic=tailInfo+" · команд: "+directive.count+" · конечная: "+(target!=null)
 val stamp=java.security.MessageDigest.getInstance("SHA-256").digest(answer.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
 if(!tailConfirmed){
  // The text before the response toolbar was extracted, but the transcript
  // tail is not proven. Expose a fixed fragment marker separately, never
  // as a recommendation or a completion signal for the automation gate.
  return result("semantic-fragment",stamp=stamp,extra=diagnostic,fragment=target)
 }
 return result("semantic-candidate",target,stamp,diagnostic)
}

fun userTurns(parts:List<WebPart>)=compactRoles(parts).count{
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

// Report only known control categories, never user-defined labels or chat data.
internal fun toolbarSummary(parts:List<WebPart>):String {
 val start=parts.indexOfLast{it.role() in botHeadings || it.role() in userHeadings}
 if(start<0 || parts[start].role() !in botHeadings)return "Нет последнего ответа"
 val actions=parts.drop(start+1).filter{it.button}.takeLast(12).map{
  val label=actionLabel(it.text)
  when{
   label in copyLabels->if(it.actionable)"копия" else "копия без клика"
   label in shareLabels->"поделиться"
   label in readLabels->"озвучить"
   label in feedback->"оценка"
   label in addFiles->"файлы"
   label in dictateLabels->"диктовка"
   label in voiceLabels->"голос"
   sendName(label)->"отправка"
   else->"?"
  }
 }
 return "Панель: "+actions.joinToString(" › ").ifEmpty{"нет кнопок"}
}
