package com.projectmanagerpro

/** Observations must originate from an authorized repository reader, never chat text. */
internal class VerifiedProgress {
 data class Snapshot(val repository:String,val branch:String,val sha:String,val runId:Long?=null,val conclusion:String?=null,val status:String?=null)
 enum class Result { BASELINE, UNCHANGED, REVISION_CHANGED, CI_CHANGED, UNAVAILABLE }
 private var previous:Snapshot?=null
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
