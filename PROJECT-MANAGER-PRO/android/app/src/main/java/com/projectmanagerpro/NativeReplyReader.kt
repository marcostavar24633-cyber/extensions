package com.projectmanagerpro

/** Local accessibility projection. Reference identity is intentional, never persisted. */
internal class AxReplyNode(
 val text:String="", val control:String?=null, val editor:Boolean=false, val forbidden:Boolean=false,
 val left:Int=0,val top:Int=0,val right:Int=0,val bottom:Int=0,
 val children:List<AxReplyNode> = emptyList()
)
internal data class AxReplyResult(val state:String,val target:String?=null,val panels:Int=0,val stamp:String?=null,val controls:String="",val fragment:String?=null)
/** Advisory only: exactly one standalone terminal directive, outside fenced
 * examples. Accessibility can split the label and enum into separate nodes. */
internal data class TerminalDirective(val target:String?,val count:Int)
internal fun terminalDirective(raw:List<String>):TerminalDirective {
 val lines=raw.flatMap{it.lines()}.map{it.trim()}.filter{it.isNotBlank()}
 val cmd=Regex("^MODEL_NEXT: (INSTANT|MEDIUM|HIGH|LOW|EXTRA_HIGH|STOP)$")
 data class Hit(val index:Int,val target:String,val outside:Boolean)
 val hits=mutableListOf<Hit>()
 var fence:Char?=null
 var fenceLength=0
 for(i in lines.indices){
  val line=lines[i]
  val marker=line.firstOrNull()
  val run=if(marker?.code==96 || marker=='~')line.takeWhile{it==marker}.length else 0
  if(run>=3){
   if(fence==null){fence=marker;fenceLength=run}
   else if(fence==marker&&run>=fenceLength&&line.drop(run).isBlank()){fence=null;fenceLength=0}
   continue
  }
  cmd.matchEntire(line)?.let{hits.add(Hit(i,it.groupValues[1],fence==null))}
  if(line=="MODEL_NEXT:"&&i+1<lines.size){
   cmd.matchEntire(line+" "+lines[i+1])?.let{hits.add(Hit(i+1,it.groupValues[1],fence==null))}
  }
 }
 val target=hits.singleOrNull()?.takeIf{fence==null&&it.outside&&it.index==lines.lastIndex}?.target
 return TerminalDirective(target,hits.size)
}

internal object NativeReplyReader {
 private val rating=setOf("оценить ответ","оценить положительно","оценить отрицательно","хороший ответ","плохой ответ","good response","bad response","rate response","like response","dislike response","ответ понравился","ответ не понравился","хороший ответ chatgpt","плохой ответ chatgpt","good response button","bad response button","like","dislike","понравился ответ","не понравился ответ","good answer","bad answer","thumbs up","thumbs down","нравится","не нравится")
 private val copy=setOf("copy","copy response","copy answer","копировать","копировать ответ","скопировать ответ","скопировать")
 private val voice=setOf("read aloud","read response aloud","прочитать вслух","читать вслух","озвучить","озвучить ответ","чтение вслух","прочесть вслух")
 private val edit=setOf("edit message","edit prompt","copy message","редактировать сообщение","изменить сообщение","копировать сообщение","скопировать сообщение","редактировать запрос","изменить запрос","copy prompt","копировать промпт","скопировать промпт","изменить текст","edit text","copy text")
 private val stop=setOf("stop generating","stop generating response","остановить генерацию","остановить генерацию ответа","остановить ответ")
 fun control(labels:List<String>,id:String?):String {
  val kinds=labels.map{java.text.Normalizer.normalize(it,java.text.Normalizer.Form.NFC).replace(Regex("[\\p{Cf}]"),"").replace(Regex("[\\s\\p{Z}]+")," ").trim().lowercase(java.util.Locale.ROOT).trimEnd('.', ':', ' ').removeSuffix(", кнопка").removeSuffix(", button").trimEnd('.', ':', ' ')}.mapNotNull{when(it){
   in rating->"rating";in copy->"copy";in voice->"voice";in edit->"edit";in stop->"stop";else->null
  }}.toMutableSet()
  if(id=="stop-button")kinds.add("stop")
  if(id in setOf("edit-message-button","edit-turn-action-button"))kinds.add("edit")
  if(id=="copy-turn-action-button")kinds.add("copy")
  return kinds.singleOrNull() ?: "other"
 }
 // Group only a bounded horizontal flat run with independent witnesses.
 private fun groupFlat(n:AxReplyNode,seen:MutableSet<AxReplyNode>,depth:Int=0):AxReplyNode? {
  if(depth>40||seen.size>=2500||!seen.add(n))return null
  val children=n.children.map{groupFlat(it,seen,depth+1) ?: return null}
  val out=mutableListOf<AxReplyNode>();var i=0
  while(i<children.size){
   val first=children[i]
   if(first.control==null||first.control in setOf("edit","stop")||first.bottom<=first.top||first.right<=first.left){out.add(first);i++;continue}
   var j=i+1
   while(j<children.size&&j-i<12){
    val next=children[j];val prev=children[j-1]
    if(next.control==null||next.control in setOf("edit","stop")||next.right<=next.left||next.bottom<=next.top)break
    // A flat toolbar is a local horizontal cluster, not any controls on
    // the same screen row. Require actual overlap and a bounded gap.
    val overlap=minOf(first.bottom,next.bottom)-maxOf(first.top,next.top)
    val minHeight=minOf(first.bottom-first.top,next.bottom-next.top)
    val gap=next.left-prev.right
    val maxGap=minOf(120,maxOf(24,2*maxOf(prev.right-prev.left,next.right-next.left)))
    if(overlap<(minHeight+1)/2||gap< -2||gap>maxGap)break
    j++
   }
   val run=children.subList(i,j);val kinds=run.map{it.control}
   val copies=kinds.count{it=="copy"};val voices=kinds.count{it=="voice"};val ratings=kinds.count{it=="rating"}
   // Match the existing wrapped-toolbar witnesses. Repeated row/body paths
   // remain mandatory; one weak synthesized panel is never completion.
   if(copies<=1&&voices<=1&&ratings<=2&&(ratings>=1||copies==1&&voices==1)){
    out.add(AxReplyNode(left=run.minOf{it.left},top=run.minOf{it.top},right=run.maxOf{it.right},bottom=run.maxOf{it.bottom},children=run.toList()))
   }else out.addAll(run)
   i=j
  }
  return AxReplyNode(n.text,n.control,n.editor,n.forbidden,n.left,n.top,n.right,n.bottom,out)
 }
 fun inspect(raw:AxReplyNode):AxReplyResult {
  val root=groupFlat(raw,hashSetOf()) ?: return AxReplyResult("tree-budget")
  val parent=java.util.IdentityHashMap<AxReplyNode,AxReplyNode>()
  val all=mutableListOf<AxReplyNode>()
  fun visit(n:AxReplyNode,depth:Int):Boolean {
   if(depth>40 || all.size>=2500 || n in all)return false
   all.add(n)
   return n.children.all{c->parent[c]=n;visit(c,depth+1)}
  }
  if(!visit(root,0))return AxReplyResult("tree-budget")
  if(all.any{it.control=="stop"})return AxReplyResult("generating")
  data class Shape(val controls:List<String>,val content:Boolean,val forbidden:Boolean,val editorCount:Int)
  val shapes=java.util.IdentityHashMap<AxReplyNode,Shape>()
  fun shape(n:AxReplyNode):Shape=shapes[n] ?: run {
   val kids=n.children.map(::shape)
   Shape(listOfNotNull(n.control)+kids.flatMap{it.controls},n.text.isNotBlank()&&n.control==null||kids.any{it.content},
    n.forbidden||kids.any{it.forbidden},(if(n.editor)1 else 0)+kids.sumOf{it.editorCount}).also{shapes[n]=it}
  }
  fun meaningful(n:AxReplyNode)=shape(n).let{it.content||it.controls.isNotEmpty()||it.forbidden||it.editorCount>0}
  fun toolbar(n:AxReplyNode):Boolean {
   val s=shape(n);val c=s.controls
   return !s.content&&!s.forbidden&&s.editorCount==0&&c.size in 1..12&&"edit" !in c&&"stop" !in c&&
    c.count{it=="copy"}<=1&&c.count{it=="voice"}<=1&&c.count{it=="rating"}<=2&&
    ("rating" in c||"copy" in c&&"voice" in c)
  }
  val bars=linkedSetOf<AxReplyNode>()
  for(n in all.filter{it.control in setOf("rating","copy","voice")}){
   var p:AxReplyNode?=n;var best:AxReplyNode?=null
   repeat(8){
    val v=p ?: return@repeat
    if(v!==root&&toolbar(v)&&v.control==null)best=v
    p=parent[v]
   }
   if(best!=null)bars.add(best!!)
  }
  val ordered=all.filter{it in bars}
  val counts=listOf("copy","rating","voice","edit","other").joinToString(", "){kind->"$kind="+all.count{it.control==kind}}
  fun fail(reason:String)=AxReplyResult(reason,panels=ordered.size,controls=counts)
  if(ordered.size !in 1..120)return fail("panel-count")
  fun ancestors(n:AxReplyNode):List<AxReplyNode>{
   val result=mutableListOf<AxReplyNode>();var p:AxReplyNode?=n
   while(p!=null){val current=p;result.add(current);p=parent[current]}
   return result
  }
  if(ordered.any{a->ancestors(a).drop(1).any{it in bars}})return fail("nested-panels")
  val single=ordered.size==1
  // A single visible toolbar remains a manual candidate, never completion.
  if(single&&!shape(ordered.first()).controls.containsAll(listOf("copy","voice","rating")))return fail("single-panel-weak")
  val common=(if(single)parent[ordered.first()]?.let{parent[it]}
   else ancestors(ordered.first()).firstOrNull{p->ordered.all{p in ancestors(it)}}) ?: return fail("boundary")
  fun branch(p:AxReplyNode,n:AxReplyNode)=ancestors(n).firstOrNull{parent[it]===p}
  val rows=ordered.map{branch(common,it) ?: return fail("boundary")}
  if(rows.toSet().size!=rows.size)return fail("competing-panels")
  fun composer(n:AxReplyNode):Boolean=shape(n).let{it.editorCount==1&&!it.forbidden&&!it.content&&it.controls.none{v->v in setOf("rating","voice","copy","edit")}}
  fun footer(n:AxReplyNode):Boolean=shape(n).let{it.controls.isEmpty()&&!it.forbidden&&it.editorCount==0}&&
   n.children.isEmpty()&&n.text.trim().lowercase(java.util.Locale.ROOT) in setOf("chatgpt can make mistakes. check important info.","chatgpt может допускать ошибки. проверяйте важную информацию.")
  val lastRow=rows.last()
  if(common.text.isNotBlank()||common.children.drop(common.children.indexOf(lastRow)+1).any{meaningful(it)&&!composer(it)&&!footer(it)})return fail("unconfirmed-tail")
  // Only a known composer/footer after the transcript can be accepted.
  for(n in ancestors(common).dropLast(1)){
   val p=parent[n] ?: return fail("boundary")
   if(p.text.isNotBlank()||p.children.any{it!==n&&meaningful(it)&&!composer(it)&&!footer(it)})return fail("external-content")
  }
  fun path(row:AxReplyNode,n:AxReplyNode):List<Int> = ancestors(n).takeWhile{it!==row}.asReversed().map{parent[it]?.children?.indexOf(it) ?: -1}
  fun body(row:AxReplyNode,bar:AxReplyNode):AxReplyNode? {
   var candidate:AxReplyNode?=null
   for(n in ancestors(bar).takeWhile{it!==row}){
    val p=parent[n] ?: return null
    if(p.text.isNotBlank())return null
    val before=p.children.take(p.children.indexOf(n)).filter(::meaningful)
    if(p.children.drop(p.children.indexOf(n)+1).any(::meaningful))return null
    // A previous prompt branch is allowed only with an explicit Edit action.
    val textBranches=before.filter{shape(it).content&&shape(it).controls.isEmpty()&&!shape(it).forbidden&&shape(it).editorCount==0}
    if(candidate==null&&textBranches.isNotEmpty()){
     candidate=textBranches.last()
     if(before.last()!==candidate||before.dropLast(1).any{"edit" !in shape(it).controls})return null
    }else if(before.any{"edit" !in shape(it).controls})return null
   }
   val b=candidate ?: return null
   if(b.bottom>bar.top+2||b.left>bar.left+maxOf(24,(row.right-row.left)/8)||b.right<=b.left||b.bottom<=b.top)return null
   return b
  }
  val bar=ordered.last()
  val b=body(lastRow,bar) ?: return fail("local-body")
  if(!single){
   val previous=ordered[ordered.lastIndex-1]
   val earlier=body(rows[rows.lastIndex-1],previous) ?: return fail("local-body")
   if(path(lastRow,bar)!=path(rows[rows.lastIndex-1],previous)||path(lastRow,b)!=path(rows[rows.lastIndex-1],earlier))return fail("different-layout")
  }
  val text=all.filter{b in ancestors(it)&&it.control==null&&it.children.isEmpty()}.map{it.text}.filter{it.isNotBlank()}
  if(text.isEmpty()||text.sumOf{it.length}>100000)return fail("empty-body")
  // Accessibility may flatten Markdown semantics: recommendation is advisory
  // only. Never invoke model selection or send a command from this reader.
  val target=terminalDirective(text).target?.takeIf{text.flatMap{it.lines()}.count{line->line.contains("MODEL_NEXT:")}==1}
  val stamp=java.security.MessageDigest.getInstance("SHA-256").digest(text.joinToString("\n").toByteArray(Charsets.UTF_8)).joinToString(""){ "%02x".format(it) }
  return AxReplyResult(if(single)"single-candidate" else "completed",target,ordered.size,stamp,counts)
 }
}
