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
 private var since=0L
 private var baseline:Int?=null
 fun interruptObservation(){sample=null}
 fun begin(previous:String?,turns:Int?=null){before=previous;baseline=turns;sample=null}
 fun observe(answer:String?,busy:Boolean,now:Long,strict:Boolean,turns:Int?=null):String? {
  val newTurn=baseline?.let{turns==it+1} ?: false
  if(busy || answer.isNullOrBlank() || (answer==before && !newTurn)){sample=null;return null}
  if(sample!=answer){sample=answer;since=now;return null}
  return answer.takeIf{now-since >= if(strict)5000L else 2000L}
 }
}
