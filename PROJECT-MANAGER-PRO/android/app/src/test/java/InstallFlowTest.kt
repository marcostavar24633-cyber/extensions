package com.projectmanagerpro
import org.junit.Test
import com.projectmanagerpro.InstallStep.*

class InstallFlowTest {
 @Test fun oneSystemPrompt(){
  val flow=InstallFlow()
  check(flow.next(true,true,false)==INSTALL)
  check(flow.next(true,true,false)==DONE)
 }
 @Test fun grantedAfterSettings(){
  val flow=InstallFlow()
  check(flow.next(true,false,false)==PERMISSION)
  check(InstallFlow(flow.permissionPending).next(true,true,false)==INSTALL)
 }
 @Test fun denialDoesNotLoop(){
  val flow=InstallFlow()
  check(flow.next(true,false,false)==PERMISSION)
  check(flow.next(true,false,false)==DENIED)
  check(flow.next(true,false,false)==DONE)
  flow.retry()
  check(flow.next(true,false,false)==PERMISSION)
 }
 @Test fun unavailableOrRestarted(){
  check(InstallFlow().next(false,true,false)==MISSING)
  check(InstallFlow().next(true,true,true)==BUSY)
 }
}
