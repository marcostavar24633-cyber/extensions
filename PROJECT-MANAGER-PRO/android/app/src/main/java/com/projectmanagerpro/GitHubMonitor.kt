package com.projectmanagerpro

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Main-thread lifecycle; at most one outstanding network request. */
internal class GitHubMonitor(
 private val read:()->VerifiedProgress.Snapshot?,
 private val report:(VerifiedProgress.Result,VerifiedProgress.Snapshot?)->Unit
){
 private val handler=Handler(Looper.getMainLooper())
 private val worker=Executors.newSingleThreadExecutor()
 private val progress=VerifiedProgress()
 private var generation=0L
 private var active=false
 private var busy=false
 private var closed=false
 private val poll=Runnable{pollNow()}
 fun start(){
  if(closed || active)return
  active=true;generation++;progress.reset();pollNow()
 }
 private var refresh: (() -> Unit)?=null
 fun refreshAfterReply(done:()->Unit){
  if(!active){done();return}
  refresh=done
  handler.removeCallbacks(poll)
  pollNow()
 }
 fun stop(){refresh=null;active=false;generation++;handler.removeCallbacks(poll);progress.reset()}
 fun close(){stop();closed=true;worker.shutdownNow()}
 private fun pollNow(){
  if(!active || closed || busy)return
  busy=true
  val ticket=generation
  val done=refresh
  refresh=null
  worker.execute{
   val snapshot=runCatching{read()}.getOrNull()
   handler.post{
    busy=false
    if(active && !closed){
     if(ticket==generation){
      val result=progress.observe(snapshot)
      report(result,snapshot)
      done?.invoke()
      if(refresh!=null){pollNow();return@post}
      if(active && !closed && ticket==generation)handler.postDelayed(poll,when {
       result==VerifiedProgress.Result.UNAVAILABLE->120000L
       snapshot?.status in setOf("queued","in_progress","waiting","pending")->30000L
       else->60000L
      })
     }else pollNow()
    }
   }
  }
 }
}
