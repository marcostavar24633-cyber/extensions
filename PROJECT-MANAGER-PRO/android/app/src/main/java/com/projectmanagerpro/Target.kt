package com.projectmanagerpro

data class Target(val pkg:String,val id:Int) {
 val supported get() = id>=0 && (pkg=="com.openai.chatgpt" || pkg=="com.android.chrome" || pkg.startsWith("org.chromium.webapk."))
 override fun toString()="$pkg · #$id"
}

fun chatOrigin(raw:String):Boolean = runCatching {
 val uri=java.net.URI(if("://" in raw) raw else "https://$raw")
 uri.scheme=="https" && uri.rawAuthority=="chatgpt.com"
}.getOrDefault(false)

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
