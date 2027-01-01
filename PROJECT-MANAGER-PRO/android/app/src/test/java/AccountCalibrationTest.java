package com.projectmanagerpro;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.projectmanagerpro.AccountSwitchPolicy.Slot.*;
import static com.projectmanagerpro.AccountCalibration.Result.*;
public class AccountCalibrationTest {
 @Test public void chromeObservationIsNotAnAuthorization(){
  assertEquals(OBSERVED,AccountCalibration.observe(CHROME,true,true,1,7,1,1).result);
  assertEquals(BIND_REQUIRED,AccountCalibration.observe(CHROME,true,false,1,7,1,1).result);
  assertEquals(EDITOR_UNCERTAIN,AccountCalibration.observe(CHROME,true,true,2,7,1,1).result);
  assertEquals(ORIGIN_UNVERIFIED,AccountCalibration.observe(CHROME,false,true,1,7,1,1).result);
 }
 @Test public void otherBrowsersRemainUnverified(){
  for(AccountSwitchPolicy.Slot s:new AccountSwitchPolicy.Slot[]{PWA,FIREFOX}){
   AccountCalibration v=AccountCalibration.observe(s,true,true,1,7,1,1);
   assertEquals(ORIGIN_UNVERIFIED,v.result);
   assertEquals(0,v.sends);
   assertNull(AccountCalibration.restore(s,"OBSERVED",1,7,1,1));
  }
 }
 @Test public void failedSnapshotsCannotReplaceSavedProfile(){
  assertFalse(AccountCalibration.rejected(WRONG_WINDOW).recordable());
  assertFalse(AccountCalibration.rejected(BUSY).recordable());
  assertNull(AccountCalibration.restore(CHROME,"WINDOW_CHANGED",0,0,0,0));
  assertNull(AccountCalibration.restore(CHROME,"invalid",0,0,0,0));
  assertTrue(AccountCalibration.restore(CHROME,"OBSERVED",1,7,1,1).recordable());
 }
}
