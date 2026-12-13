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
 fun eligible(answer:String?,turns:Int?):Boolean {
  if(answer.isNullOrBlank())return false
  // A known Chrome baseline must advance exactly one turn. Native replies
  // without a turn counter still need distinct text.
  val previous=baseline ?: return answer!=before
  return turns==previous+1
 }
 fun observe(answer:String?,busy:Boolean,now:Long,strict:Boolean,turns:Int?=null):String? {
  if(busy || !eligible(answer,turns)){sample=null;return null}
  if(sample!=answer || sampleTurns!=turns){sample=answer;sampleTurns=turns;since=now;return null}
  return answer.takeIf{now-since >= if(strict)5000L else 2000L}
 }
}
