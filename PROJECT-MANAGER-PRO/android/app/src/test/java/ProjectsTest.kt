package com.projectmanagerpro
import org.junit.Test
import org.junit.Assert.*

class ProjectsTest {
 private val a=VerifiedProgress.Snapshot("org/one","feature/a","a".repeat(40),tree="b".repeat(40))
 private val b=a.copy(sha="c".repeat(40),tree="d".repeat(40),parents=setOf(a.sha))
 @Test fun legacyAndIsolation(){
  for(file in listOf("overlay","github_monitor")){
   assertEquals(file,Projects.file(file,"default"))
   assertNotEquals(Projects.file(file,"A"),Projects.file(file,"B"))
  }
 }
 @Test fun checkIsAllowlisted(){
  val secret="github_pat_SECRET"
  val text=safeCheck(a.copy(repository=secret,branch=secret,status=secret))
  assertFalse(text.contains(secret))
  assertTrue(text.contains(a.sha.take(12)))
  assertFalse(safeCheck(a.copy(sha=secret)).contains(secret))
  assertTrue(validTarget(a.repository,a.branch))
  assertFalse(validTarget("../repo","main"))
  assertFalse(validTarget("org/repo","main\nheader"))
 }
 @Test fun distinguishChanges(){
  assertTrue(changedFiles(a,b))
  for(next in listOf(null,a,b.copy(tree=a.tree),b.copy(branch="other"),b.copy(repository="org/two"),b.copy(parents=emptySet()),b.copy(tree=null),a.copy(conclusion="success")))assertFalse(changedFiles(a,next))
 }
 @Test fun preserveSafety(){
  val e=AntiStuckEngine()
  e.evaluate("Нет изменений",3)
  assertEquals(1,e.stalls)
  e.evaluate("Нет изменений",3,verifiedChange=true)
  assertEquals(0,e.stalls)
  assertNotNull(e.evaluate("Введите пароль",3,verifiedChange=true).stop)
 }
 @Test fun panelFits(){
  assertEquals(100,panelOffset(500,800,700))
  assertEquals(500,panelOffset(500,800,80))
  assertEquals(0,panelOffset(-1,500,700))
 }
}
