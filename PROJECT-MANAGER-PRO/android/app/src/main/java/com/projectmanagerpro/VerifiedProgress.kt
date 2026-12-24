package com.projectmanagerpro

/** Observations must originate from an authorized repository reader, never chat text. */
internal class VerifiedProgress {
 data class Snapshot(val repository:String,val branch:String,val sha:String,val runId:Long?=null,val conclusion:String?=null,val status:String?=null,val tree:String?=null,val parents:Set<String> = emptySet(),val comparedBase:String?=null)
 enum class Result { BASELINE, UNCHANGED, REVISION_CHANGED, CI_CHANGED, UNAVAILABLE }
 private var previous:Snapshot?=null
 /** Match a reported hash against the independently observed branch head only. */
 fun matchesHead(repository:String,branch:String,reportedHash:String):Boolean {
  val observed=previous ?: return false
  return observed.repository==repository && observed.branch==branch &&
   Regex("[a-fA-F0-9]{7,40}").matches(reportedHash) &&
   observed.sha.startsWith(reportedHash,ignoreCase=true)
 }
 fun reset(){previous=null}
 fun observe(value:Snapshot?):Result {
  if(value==null || !Regex("[a-fA-F0-9]{40}").matches(value.sha))return Result.UNAVAILABLE
  val old=previous
  previous=value
  if(old==null || old.repository!=value.repository || old.branch!=value.branch)return Result.BASELINE
  if(!old.sha.equals(value.sha,true))return Result.REVISION_CHANGED
  if(old.runId!=value.runId || old.conclusion!=value.conclusion || old.status!=value.status)return Result.CI_CHANGED
  return Result.UNCHANGED
 }
}

// A changed branch alone can be a rewind or an empty commit.
internal fun changedFiles(old:VerifiedProgress.Snapshot?,next:VerifiedProgress.Snapshot?):Boolean {
 if(old==null || next==null || old.repository!=next.repository || old.branch!=next.branch)return false
 val hash=Regex("[0-9a-f]{40}")
 return listOf(old.sha,next.sha,old.tree,next.tree).all{it!=null && hash.matches(it)} &&
  old.sha!=next.sha && (old.sha in next.parents || old.sha==next.comparedBase) && old.tree!=next.tree
}
