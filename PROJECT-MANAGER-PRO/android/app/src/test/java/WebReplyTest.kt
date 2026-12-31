package com.projectmanagerpro
import org.junit.Test

class WebReplyTest {
 private val command="Продолжай разработку"
 private val turn=listOf(WebPart("Вы сказали:",heading=true),WebPart(command),
  WebPart("ChatGPT сказал:",heading=true),WebPart("Сборка"),WebPart("готова"),
  WebPart("Копировать",button=true),WebPart("Хороший ответ",button=true))
 @Test fun readsOnlyLatest(){
  check(webReply(turn,command)=="Сборка\nготова")
  check(webReply(turn+turn.dropLast(1),command)==null)
  check(webReply(turn+turn.take(2),command)==null)
  check(webReply(turn,"другая команда")==null)
 }
 @Test fun noTextAsControl(){
  check(webReply(turn.dropLast(1)+WebPart("Хороший ответ"),command)==null)
  check(webReply(turn.map{it.copy(heading=false)},command)==null)
  check(webReply(turn+WebPart("ChatGPT",heading=true),command)==null)
 }
 @Test fun fastReplyNeedsNewTurn(){
  val fast=FastReply()
  fast.begin(userTurns(turn))
  check(!fast.observe(1,"old",true))
  check(!fast.observe(1,"old",true))
  check(!fast.observe(2,"done",false))
  check(!fast.observe(2,"done",true))
  check(!fast.observe(2,"changed",true))
  check(fast.observe(2,"changed",true))
  check(!fast.observe(3,"changed",true))
  fast.begin(null)
  check(!fast.observe(1,"changed",true))
  check(!fast.observe(1,"changed",true))
 }
 @Test fun localizedActions(){
  val body=turn.dropLast(2)
  check(webReply(body+WebPart("Нравится",button=true),command)=="Сборка\nготова")
  check(webReply(body+listOf(WebPart("Копировать ответ",button=true),WebPart("Читать вслух",button=true)),command)=="Сборка\nготова")
  check(webReply(body+WebPart("Копировать ответ",button=true),command)==null)
  check(webReply(turn,"Продолжай  разработку")=="Сборка\nготова")
 }
 @Test fun diagnosticReasons(){
  check(parseWebReply(turn,command).answer=="Сборка\nготова")
  check(parseWebReply(turn.dropLast(1),command).reason=="не найдены действия завершённого ответа")
  check(parseWebReply(turn.drop(1),command).reason=="не найден заголовок пользователя")
  val mismatch=parseWebReply(turn,"другая команда")
  check(mismatch.answer==null)
  check(mismatch.reason.startsWith("команда не совпадает · частей: 1 · длина: "))
  check(parseWebReply(turn.take(2),command).reason=="неоднозначный заголовок ответа")
 }
 @Test fun localizedChromeCompletion(){
  val parts=turn.dropLast(2).map{if(it.heading)it.copy(text="  "+it.text+"  ") else it}
  check(webReply(parts+listOf(WebPart("Скопировать",button=true),WebPart("Чтение вслух",button=true)),command)=="Сборка\nготова")
  check(webReply(parts+WebPart("Скопировать",button=true),command)==null)
 }
 @Test fun embeddedCopyDoesNotTruncateReply(){
  val parts=turn.take(3)+listOf(WebPart("Код"),WebPart("Копировать",button=true),WebPart("Продолжение ответа"),WebPart("Скопировать ответ",button=true),WebPart("Читать вслух",button=true))
  check(webReply(parts,command)=="Код\nПродолжение ответа")
  check(webReply(parts.dropLast(2),command)==null)
 }
 @Test fun english(){
  val parts=listOf(WebPart("You said:",true),WebPart("go"),WebPart("ChatGPT said:",true),
   WebPart("Done"),WebPart("Bad response",button=true))
  check(webReply(parts,"go")=="Done")
 }
 @Test fun semanticFallbackReadsLatestAssistantOnly(){
  val native=AxReplyResult("panel-count",controls="copy=1, rating=0, voice=0")
  val prefix=turn.take(3).mapIndexed{i,part->if(i==1)part.copy(text="MODEL_NEXT: STOP")else part}
  val response=prefix+listOf(WebPart("Описание MODEL_NEXT: в тексте"),WebPart("MODEL_NEXT: MEDIUM"),WebPart("Копировать",button=true,actionable=true),WebPart("Поделиться",button=true,actionable=true))
  val found=semanticReplyCandidate(response,native)
  check(found.state=="semantic-candidate"&&found.target=="MEDIUM"&&found.stamp!=null)
  check(semanticReplyCandidate(response,native).stamp==found.stamp)
  val fragment=semanticReplyCandidate(response+WebPart("Неизвестный текст"),native)
  check(fragment.state=="semantic-fragment"&&fragment.target==null&&fragment.fragment=="MEDIUM"&&fragment.stamp!=null)
  val composer=listOf(WebPart("Добавить файлы и другое",button=true,actionable=true),
   WebPart("",structuralRole="semantic-composer"),WebPart("Диктовать",button=true,actionable=true),
   WebPart("Служебное название модели"))
  val withComposer=semanticReplyCandidate(response+composer,native)
  check(withComposer.state=="semantic-candidate"&&withComposer.target=="MEDIUM")
  check(semanticReplyCandidate(response+WebPart("Неизвестный текст перед редактором")+composer,native).target==null)
  check(semanticReplyCandidate(response+composer.filter{it.structuralRole!="semantic-composer"},native).target==null)
  check(semanticReplyCandidate(response+composer+WebPart("",structuralRole="semantic-composer"),native).target==null)
  check(semanticReplyCandidate(response+composer+turn.take(2),native).target==null)
  check(semanticReplyCandidate(response+turn.take(2),native).target==null)
  check(semanticReplyCandidate(response.dropLast(1),native).target==null)
  val split=response.toMutableList().apply{set(4,WebPart("MODEL_NEXT:"));add(5,WebPart("MEDIUM"))}
  check(semanticReplyCandidate(split,native).target=="MEDIUM")
  val duplicate=response.toMutableList().apply{add(4,WebPart("MODEL_NEXT: HIGH"))}
  check(semanticReplyCandidate(duplicate,native).target==null)
  val fenced=response.toMutableList().apply{add(4,WebPart("```"))}
  check(semanticReplyCandidate(fenced,native).target==null)
 }
 @Test fun manualReaderRealmeNoHintComposer(){
  val native=AxReplyResult("panel-count",controls="copy=1, rating=0, voice=0")
  val prefix=turn.take(3)+listOf(WebPart("MODEL_NEXT: MEDIUM"),
   WebPart("Копировать",button=true,actionable=true),WebPart("Поделиться",button=true,actionable=true))
  val field=Composer("\n",null,false,true,0,0)
  val actions=listOf(WebPart("Добавить файлы и другое",button=true,actionable=true),
   WebPart("6.2 Sol Высокий"),WebPart("Диктовать",button=true,actionable=true),
   WebPart("?",button=true),WebPart("?",button=true))
  val footer=WebPart("ChatGPT может допускать ошибки. Проверяйте важную информацию.")
  val marker=WebPart("",structuralRole="semantic-composer")
  fun result(verified:Boolean,extra:List<WebPart> = emptyList())=
   semanticReplyCandidate(prefix+footer+extra+(if(verified)listOf(marker)else emptyList())+actions,native)
  check(result(false).state=="semantic-fragment")
  check(result(false).fragment=="MEDIUM"&&result(false).target==null)
  val verified=field.manualReplyWitness(1,0,false,false,true)
  check(result(verified).state=="semantic-candidate"&&result(verified).target=="MEDIUM")
  check(result(verified,listOf(WebPart("Неизвестный текст перед полем"))).target==null)
  check(result(field.manualReplyWitness(2,0,false,false,true)).target==null)
  check(result(field.manualReplyWitness(1,0,false,false,false)).target==null)
  check(result(field.copy(value="Черновик").manualReplyWitness(1,0,false,false,true)).target==null)
  val shifted=semanticReplyCandidate(prefix+actions.take(2)+marker+actions.drop(2),native)
  check(shifted.target=="MEDIUM")
  check(semanticReplyCandidate(prefix+marker+actions+marker,native).target==null)
 }
 @Test fun physical712ComposerPrefixNeedsLocalActionProof(){
  val native=AxReplyResult("panel-count")
  val prefix=listOf(WebPart("Вы сказали:",heading=true),WebPart("Продолжай"),
   WebPart("ChatGPT сказал:",heading=true),WebPart("MODEL_NEXT: MEDIUM"),
   WebPart("Копировать",button=true,actionable=true),WebPart("Поделиться",button=true,actionable=true),
   WebPart("Другое действие",button=true,actionable=true))
  val files=WebPart("Добавить файлы и другое",button=true,actionable=true)
  val editor=WebPart("",structuralRole="semantic-composer")
  val dictate=WebPart("Диктовать",button=true,actionable=true)
  val label=WebPart("Имя элемента",actionable=true)
  fun structure(label:WebPart,labelPath:List<Int>,group:List<Int> = listOf(2)):List<ManualReplyPart> =
   prefix.mapIndexed{i,p->ManualReplyPart(p,listOf(1,i))}+
    listOf(ManualReplyPart(label,labelPath,actionVerified=label.actionable||label.structuralRole=="дочерний узел действия"),ManualReplyPart(files,group+1),
     ManualReplyPart(editor,group+2),ManualReplyPart(dictate,group+3))
  fun read(p:List<ManualReplyPart>)=semanticReplyCandidate(markManualComposerPrefix(p),native)
  val same=structure(label,listOf(2,0))
  // Original behavior from physical report: first unknown at 3 before start 4.
  val before=semanticReplyCandidate(same.map{it.part},native)
  check(before.state=="semantic-fragment"&&before.target==null&&before.fragment=="MEDIUM")
  check(before.controls.contains("граница: 4 · неизвестный узел: 3"))
  val verified=read(same)
  check(verified.state=="semantic-candidate"&&verified.target=="MEDIUM")
  check(verified.controls.contains("подтверждённый префикс: 1"))
  check(read(structure(WebPart("Имя элемента",structuralRole="дочерний узел действия"),listOf(2,0,0))).target=="MEDIUM")
  // Same labels but outside the verified composer or not sharing an action parent.
  check(read(structure(label,listOf(3,0))).state=="semantic-fragment")
  check(read(structure(label,listOf(2,0,0))).target==null)
  check(read(structure(WebPart("Неизвестный текст"),listOf(2,0))).target==null)
  check(read(same.map{if(it.part==label)it.copy(visible=false) else it}).target==null)
  check(read(same.map{if(it.part==label)it.copy(actionVerified=false) else it}).target==null)
  check(read(structure(label.copy(heading=true),listOf(2,0))).target==null)
  // Broad shared ancestor with answer controls must not confer composer membership.
  check(read(structure(label,listOf(1,7),listOf(1))).target==null)
  check(read(same+ManualReplyPart(editor,listOf(2,4))).target==null)
  check(read(same.filter{it.part!=dictate}).target==null)
  // Two unknown prefix nodes are ambiguous.
  val second=same.take(8)+ManualReplyPart(label,listOf(2,0,1))+same.drop(8)
  check(read(second).target==null)
 }
 @Test fun terminalDirectiveFenceAndSplitParity(){
  val native=AxReplyResult("panel-count")
  val prefix=turn.take(3)
  val actions=listOf(WebPart("Копировать",button=true,actionable=true),WebPart("Поделиться",button=true,actionable=true))
  fun result(vararg lines:String)=semanticReplyCandidate(prefix+lines.map{WebPart(it)}+actions,native)
  check(result("MODEL_NEXT:","MEDIUM").target=="MEDIUM")
  check(result("```","MODEL_NEXT: HIGH").target==null)
  check(result("~~~","```","MODEL_NEXT: HIGH").target==null)
  check(result("```","example","```","MODEL_NEXT: STOP").target=="STOP")
  check(result("MODEL_NEXT: HIGH","MODEL_NEXT:","STOP").target==null)
  check(result("> MODEL_NEXT: HIGH").target==null)
 }
 @Test fun changedChatCancelsCountdown(){
  var time=0L
  var state=SessionEngine.State()
  var attempts=0
  val queue=java.util.ArrayDeque<Runnable>()
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{attempts++;return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()=webReply(turn,command)
   override fun intervalProblem()=if(time>=5000L)"Чат изменился" else null
  },{SessionEngine.Config(command,4)},{state=it},{time},{r,_->queue.add(r)})
  engine.start();queue.remove().run()
  time=1000;queue.remove().run()
  check(state.remainingSeconds==4 && state.completed==1)
  time=5000;queue.remove().run()
  check(!state.running && attempts==1 && state.reason=="Чат изменился")
 }
}
