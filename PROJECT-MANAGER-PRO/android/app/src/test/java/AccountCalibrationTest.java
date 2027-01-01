package com.projectmanagerpro;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.projectmanagerpro.AccountCalibration.Result.*;
public class AccountCalibrationTest {
 @Test public void everyLauncherRemainsUnverifiedEvenWithLegacyFlags(){
  for(AccountSwitchPolicy.Slot s:AccountSwitchPolicy.Slot.values()){
   AccountCalibration v=AccountCalibration.observe(s,true,true,1,7,1,1);
   assertEquals(ORIGIN_UNVERIFIED,v.result);
   assertEquals(0,v.sends);
   assertTrue(v.recordable());
   assertNull(AccountCalibration.restore(s,"OBSERVED",1,7,1,1));
   assertNull(AccountCalibration.restore(s,"BIND_REQUIRED",1,7,1,0));
   assertNull(AccountCalibration.restore(s,"ORIGIN_UNVERIFIED",1,7,1,1));
   assertTrue(AccountCalibration.restore(s,"ORIGIN_UNVERIFIED",1,7,1,0).recordable());
  }
 }
 @Test public void failedSnapshotsCannotReplaceSavedProfile(){
  assertFalse(AccountCalibration.rejected(WRONG_WINDOW).recordable());
  assertFalse(AccountCalibration.rejected(BUSY).recordable());
  for(AccountSwitchPolicy.Slot s:AccountSwitchPolicy.Slot.values()){
   assertNull(AccountCalibration.restore(s,"WINDOW_CHANGED",0,0,0,0));
   assertNull(AccountCalibration.restore(s,"invalid",0,0,0,0));
  }
 }
}
