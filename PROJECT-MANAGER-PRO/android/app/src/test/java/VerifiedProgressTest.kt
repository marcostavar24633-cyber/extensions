package com.projectmanagerpro

import org.junit.Test
import org.junit.Assert.assertEquals

class VerifiedProgressTest {
 @Test fun observations(){
  val p=VerifiedProgress()
  val a=VerifiedProgress.Snapshot("owner/repo","main","a".repeat(40),1,"success")
  assertEquals(VerifiedProgress.Result.BASELINE,p.observe(a))
  assertEquals(VerifiedProgress.Result.UNCHANGED,p.observe(a))
  assertEquals(VerifiedProgress.Result.UNAVAILABLE,p.observe(null))
  assertEquals(VerifiedProgress.Result.UNCHANGED,p.observe(a))
  assertEquals(VerifiedProgress.Result.CI_CHANGED,p.observe(a.copy(conclusion="failure")))
  assertEquals(VerifiedProgress.Result.REVISION_CHANGED,p.observe(a.copy(sha="b".repeat(40))))
  assertEquals(VerifiedProgress.Result.BASELINE,p.observe(a.copy(branch="other")))
 }
 @Test fun workflowLifecycle(){
  val p=VerifiedProgress()
  val a=VerifiedProgress.Snapshot("owner/repo","main","a".repeat(40),1,null,"queued")
  assertEquals(VerifiedProgress.Result.BASELINE,p.observe(a))
  assertEquals(VerifiedProgress.Result.CI_CHANGED,p.observe(a.copy(status="in_progress")))
  assertEquals(VerifiedProgress.Result.CI_CHANGED,p.observe(a.copy(status="completed",conclusion="success")))
 }
 @Test fun unavailableAndInvalidObservationsDoNotInventProgress(){
  val p=VerifiedProgress()
  val a=VerifiedProgress.Snapshot("owner/repo","main","a".repeat(40),1,null,"in_progress")
  assertEquals(VerifiedProgress.Result.BASELINE,p.observe(a))
  assertEquals(VerifiedProgress.Result.UNAVAILABLE,p.observe(a.copy(sha="invalid")))
  assertEquals(VerifiedProgress.Result.UNAVAILABLE,p.observe(null))
  assertEquals(VerifiedProgress.Result.UNCHANGED,p.observe(a))
  assertEquals(VerifiedProgress.Result.BASELINE,p.observe(a.copy(repository="other/repo")))
 }
 @Test fun reportedHashMustMatchObservedRepositoryAndBranch(){
  val p=VerifiedProgress()
  val a=VerifiedProgress.Snapshot("owner/repo","main","a".repeat(40))
  assertEquals(false,p.matchesHead(a.repository,a.branch,"aaaaaaa"))
  p.observe(a)
  assertEquals(true,p.matchesHead(a.repository,a.branch,"AAAAAAA"))
  assertEquals(true,p.matchesHead(a.repository,a.branch,a.sha))
  assertEquals(false,p.matchesHead(a.repository,a.branch,"aaaaaa"))
  assertEquals(false,p.matchesHead(a.repository,a.branch,"bbbbbbb"))
  assertEquals(false,p.matchesHead("other/repo",a.branch,a.sha))
  assertEquals(false,p.matchesHead(a.repository,"other",a.sha))
  p.reset()
  assertEquals(false,p.matchesHead(a.repository,a.branch,a.sha))
 }
}
