package com.projectmanagerpro

data class Target(val pkg:String,val id:Int) {
 val supported get() = id>=0 && (pkg=="com.openai.chatgpt" || pkg=="com.android.chrome" || pkg.startsWith("org.chromium.webapk."))
 override fun toString()="$pkg · #$id"
}

fun chatOrigin(raw:String):Boolean = runCatching {
 val uri=java.net.URI(if("://" in raw) raw else "https://$raw")
 uri.scheme=="https" && uri.rawAuthority=="chatgpt.com"
}.getOrDefault(false)

/** Volatile, session-only authorization. Never persist URLs or log conversation IDs. */
internal data class ChatBinding(val target:Target,val address:String?) {
 fun matches(candidate:Target,liveAddress:String?):Boolean =
  target==candidate && (target.pkg!="com.android.chrome" ||
   address!=null && address==canonicalAddress(liveAddress))

 fun restore(candidate:Target,liveAddress:String?,idle:Boolean):ChatBinding? {
  if(!idle || candidate.pkg!="com.android.chrome" || target.pkg!=candidate.pkg ||
     !candidate.supported || address==null || address!=canonicalAddress(liveAddress) ||
     !stableConversation(address))return null
  return copy(target=candidate)
 }

 companion object {
  fun capture(target:Target,raw:String?):ChatBinding? {
   if(!target.supported || target.pkg.startsWith("org.chromium.webapk."))return null
   val address=if(target.pkg=="com.android.chrome")canonicalAddress(raw) ?: return null else null
   return ChatBinding(target,address)
  }
  private fun canonicalAddress(raw:String?):String? =
   raw?.takeIf{chatOrigin(it)}?.let{if("://" in it)it else "https://$it"}
  private fun stableConversation(address:String):Boolean = runCatching {
   val path=java.net.URI(address).rawPath
   // Only existing conversation URLs can identify the same chat across window IDs.
   val id="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
   path.matches(Regex("/(?:g/[^/]+/)?c/"+id+"/?"))
  }.getOrDefault(false)
 }
}

/** Only an idle, known Chrome conversation may survive a sticky panel restart.
 * A new explicit panel launch consumes/discards the volatile candidate. */
internal class PanelBindingLease {
 private var saved:ChatBinding?=null
 fun suspend(binding:ChatBinding?,idle:Boolean) {
  saved=binding?.let{it.restore(it.target,it.address,idle)}
 }
 fun take(stickyRestart:Boolean):ChatBinding? {
  val candidate=saved
  saved=null
  return candidate.takeIf{stickyRestart}
 }
 fun clear(){saved=null}
 val pending get()=saved!=null
}

/** Prior idle selection, in memory only. Two spaced observations of the exact
 * stable conversation are required. No lease survives process death or expiry. */
internal class AccessibilityBindingRecovery {
 private var saved:ChatBinding?=null
 private var expires=0L
 private var first:ChatBinding?=null
 private var firstAt=0L
 val pending get()=saved!=null
 fun clear(){saved=null;first=null;expires=0;firstAt=0}
 fun save(binding:ChatBinding?,now:Long){
  clear()
  saved=binding?.let{it.restore(it.target,it.address,true)}
  if(saved!=null)expires=now+15_000L
 }
 fun observe(now:Long,target:Target?,address:String?,ordinary:Boolean):ChatBinding? {
  val before=saved ?: return null
  if(now>=expires){clear();return null}
  val candidate=target?.let{before.restore(it,address,ordinary)}
  if(candidate==null){first=null;return null}
  if(first!=candidate){first=candidate;firstAt=now;return null}
  if(now-firstAt<500L)return null
  clear()
  return candidate
 }
}

/** Process-local metadata only: no URL, editor text, chat or clipboard. */
internal class PanelLifecycleTrace {
 private val events=ArrayDeque<String>()
 fun record(event:String){
  if(events.lastOrNull()==event)return
  if(events.size==12)events.removeFirst()
  events.addLast(event)
 }
 fun report()=events.joinToString(" → ").ifBlank{"нет событий"}
}

class ResponseGate {
 private var before:String?=null
 private var sample:String?=null
 private var sampleTurns:Int?=null
 private var since=0L
 private var baseline:Int?=null
 fun interruptObservation(){sample=null}
 fun begin(previous:String?,turns:Int?=null){before=previous;baseline=turns;sample=null}
 fun turnDiagnostic(turns:Int?)=(baseline?.toString() ?: "—")+" → "+(turns ?: "—")
 fun newUserTurn(turns:Int?)=baseline?.let{turns==it+1} ?: false
 fun diagnostic(answer:String?,turns:Int?,virtualized:Boolean,now:Long):String {
  val reason=when {
   answer.isNullOrBlank()->"ответ отсутствует"
   baseline==null->if(answer==before)"ответ прежний" else "без счётчика"
   newUserTurn(turns)->"новый ход"
   !virtualizedCount(turns)->"счётчик изменился неоднозначно"
   !virtualized->"нет условий виртуализации"
   before.isNullOrBlank()->"нет исходного ответа"
   answer==before->"ответ совпадает с исходным"
   else->"различный ответ при виртуализации счётчика"
  }
  val stable=if(sample!=null && sample==answer && sampleTurns==turns)(now-since).coerceAtLeast(0) else 0
  return "Шлюз: "+reason+" · ход "+turnDiagnostic(turns)+" · исходный="+(!before.isNullOrBlank())+" · кандидат="+(!answer.isNullOrBlank())+" · виртуализация="+virtualized+" · стабильность "+stable+" мс"
 }
 private fun virtualizedCount(turns:Int?)=baseline?.let{b->turns!=null && turns>0 && (turns==b || turns==b-1)} ?: false
 fun eligible(answer:String?,turns:Int?,virtualized:Boolean=false):Boolean {
  if(answer.isNullOrBlank())return false
  // Chrome may evict one visible turn. Require distinct content and caller-verified generation.
  // Native replies without a turn counter still need distinct text.
  val previous=baseline ?: return answer!=before
  return turns==previous+1 || (virtualized && virtualizedCount(turns) && !before.isNullOrBlank() && answer!=before)
 }
 fun observe(answer:String?,busy:Boolean,now:Long,strict:Boolean,turns:Int?=null,virtualized:Boolean=false):String? {
  if(busy || !eligible(answer,turns,virtualized)){sample=null;return null}
  if(sample!=answer || sampleTurns!=turns){sample=answer;sampleTurns=turns;since=now;return null}
  return answer.takeIf{now-since >= if(strict || virtualized && !newUserTurn(turns))5000L else 2000L}
 }
}

/** Invalidate cached accessibility data only while a confirmed send lacks a reply.
 * Never infer completion from a cache refresh or a scroll result. */
internal class ReplyRefresh {
 private var since:Long?=null
 private var attempt=0
 fun reset(){since=null;attempt=0}
 fun due(now:Long,waiting:Boolean):Boolean {
  if(!waiting){reset();return false}
  val start=since ?: now.also{since=it}
  val delay=when(attempt){0->2000L;1->5000L;else->15000L}
  if(now-start<delay)return false
  since=now;attempt++
  return true
 }
}
