package com.projectmanagerpro

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

/** Blocking reader: invoke only on a background thread. Never logs credentials or responses. */
internal class GitHubProgressReader {
 private var previous:VerifiedProgress.Snapshot?=null
 fun read(repository:String,branch:String,token:String?=null):VerifiedProgress.Snapshot? {
  if(!validTarget(repository,branch))return null
  return try {
   val encoded=java.net.URLEncoder.encode(branch,"UTF-8").replace("+","%20")
   val ref=get("/repos/$repository/branches/$encoded",token) ?: return null
   if(ref.optString("name")!=branch)return null
   val head=ref.optJSONObject("commit") ?: return null
   val sha=head.optString("sha")
   val tree=head.optJSONObject("commit")?.optJSONObject("tree")?.optString("sha")
   val parents=head.optJSONArray("parents")
   val ancestors=(0 until (parents?.length() ?: 0)).mapNotNull{parents?.optJSONObject(it)?.optString("sha")}.toSet()
   if(!Regex("[a-fA-F0-9]{40}").matches(sha))return null
   val old=previous
   val base=if(old!=null && old.repository==repository && old.branch==branch &&
     old.sha!=sha && old.sha !in ancestors && old.tree!=tree){
    // Several commits may have arrived between samples. Require a fast-forward.
    val comparison=runCatching{get("/repos/$repository/compare/${old.sha}...$sha?per_page=1",token)}.getOrNull()
    old.sha.takeIf{comparison?.optString("status")=="ahead" &&
      comparison.optJSONObject("merge_base_commit")?.optString("sha")==old.sha}
   }else null
   val runs=runCatching{get("/repos/$repository/actions/runs?branch=$encoded&head_sha=$sha&per_page=1",token)}.getOrNull()
   val run=runs?.optJSONArray("workflow_runs")?.optJSONObject(0)?.takeIf{it.optString("head_sha")==sha && it.optString("head_branch")==branch}
   VerifiedProgress.Snapshot(repository,branch,sha,run?.optLong("id")?.takeIf{it>0},run?.optString("conclusion")?.takeIf{it.isNotBlank() && it!="null"},run?.optString("status")?.takeIf{it.isNotBlank() && it!="null"},tree,ancestors,base).also{previous=it}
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

internal fun validTarget(repository:String,branch:String)=!(!Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repository) ||
   repository.split('/').any{it=="." || it==".."} || branch.isBlank() || branch.length>255 || branch=="." || branch==".." || branch.any{it.isISOControl()})
