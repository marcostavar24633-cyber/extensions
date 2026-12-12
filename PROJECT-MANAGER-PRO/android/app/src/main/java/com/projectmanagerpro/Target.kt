package com.projectmanagerpro

data class Target(val pkg:String,val id:Int) {
 val supported get() = id>=0 && (pkg=="com.openai.chatgpt" || pkg=="com.android.chrome" || pkg.startsWith("org.chromium.webapk."))
 override fun toString()="$pkg · #$id"
}

fun chatOrigin(raw:String):Boolean = runCatching {
 val uri=java.net.URI(if("://" in raw) raw else "https://$raw")
 uri.scheme=="https" && uri.rawAuthority=="chatgpt.com"
}.getOrDefault(false)
