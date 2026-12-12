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
 fun begin(previous:String?){before=previous;sample=null}
 fun observe(answer:String?,busy:Boolean,now:Long,strict:Boolean):String? {
  if(busy || answer.isNullOrBlank() || answer==before){sample=null;return null}
  if(sample!=answer){sample=answer;since=now;return null}
  return answer.takeIf{now-since >= if(strict)5000L else 2000L}
 }
}
