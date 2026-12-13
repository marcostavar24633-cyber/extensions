package com.projectmanagerpro

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

/** Blocking reader: invoke only on a background thread. Never logs credentials or responses. */
internal class GitHubProgressReader {
 fun read(repository:String,branch:String,token:String?=null):VerifiedProgress.Snapshot? {
  if(!Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repository) ||
   repository.split('/').any{it=="." || it==".."} || branch.isBlank() || branch.length>255 || branch=="." || branch==".." || branch.any{it.isISOControl()})return null
  return try {
   val encoded=java.net.URLEncoder.encode(branch,"UTF-8").replace("+","%20")
   val sha=get("/repos/$repository/commits/$encoded",token)?.optString("sha") ?: return null
   if(!Regex("[a-fA-F0-9]{40}").matches(sha))return null
   val runs=get("/repos/$repository/actions/runs?head_sha=$sha&per_page=1",token) ?: return null
   val run=(runs.optJSONArray("workflow_runs") ?: return null).optJSONObject(0)
   VerifiedProgress.Snapshot(repository,branch,sha,run?.optLong("id")?.takeIf{it>0},run?.optString("conclusion")?.takeIf{it.isNotBlank() && it!="null"},run?.optString("status")?.takeIf{it.isNotBlank() && it!="null"})
  }catch(_:Exception){null}
 }
 private fun get(path:String,token:String?):JSONObject? {
  val c=URL("https://api.github.com"+path).openConnection() as HttpsURLConnection
  try {
   c.instanceFollowRedirects=false
   c.connectTimeout=5000
   c.readTimeout=5000
   c.setRequestProperty("Accept","application/vnd.github+json")
   c.setRequestProperty("X-GitHub-Api-Version","2022-11-28")
   if(!token.isNullOrBlank())c.setRequestProperty("Authorization","Bearer "+token)
   if(c.responseCode!=200)return null
   return c.inputStream.bufferedReader().use { reader ->
    val buffer=CharArray(4096)
    val result=StringBuilder()
    while(true){
     val n=reader.read(buffer)
     if(n<0)break
     if(result.length+n>262144)return null
     result.append(buffer,0,n)
    }
    JSONObject(result.toString())
   }
  }finally{c.disconnect()}
 }
}
