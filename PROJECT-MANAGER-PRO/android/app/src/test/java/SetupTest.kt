package com.projectmanagerpro
import org.junit.Test

class SetupTest {
 @Test fun order(){
  check(setupStep(false,false,false)==SetupStep.OVERLAY)
  check(setupStep(true,false,false)==SetupStep.ACCESS)
  check(setupStep(true,true,false)==SetupStep.CONNECTING)
  check(setupStep(true,true,true)==SetupStep.READY)
 }
 @Test fun noDenialLoop(){
  check(!continueSetup(SetupStep.OVERLAY,SetupStep.OVERLAY))
  check(!continueSetup(SetupStep.ACCESS,SetupStep.ACCESS))
  check(continueSetup(SetupStep.OVERLAY,SetupStep.ACCESS))
  check(continueSetup(SetupStep.ACCESS,SetupStep.CONNECTING))
  check(continueSetup(SetupStep.ACCESS,SetupStep.READY))
 }
 @Test fun realmeMenu(){
  check(!showAppInfoStep(true,false,false,SetupStep.OVERLAY))
  check(showAppInfoStep(true,true,false,SetupStep.OVERLAY))
  check(showAppInfoStep(true,true,false,SetupStep.ACCESS))
  check(!showAppInfoStep(true,true,true,SetupStep.ACCESS))
  check(!showAppInfoStep(true,true,false,SetupStep.READY))
  check(!showAppInfoStep(false,true,false,SetupStep.ACCESS))
 }
}
