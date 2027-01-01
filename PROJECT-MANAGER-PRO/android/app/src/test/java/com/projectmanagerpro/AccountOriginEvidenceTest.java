package com.projectmanagerpro;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.projectmanagerpro.AccountOriginEvidence.*;
public class AccountOriginEvidenceTest {
 @Test public void strictOrigin(){
  assertEquals(EXACT_HTTPS,classify(1,true,false,"https://chatgpt.com/c/123"));
  assertEquals(SCHEME_UNSHOWN,classify(1,true,false,"chatgpt.com"));
  for(String raw:new String[]{"http://chatgpt.com","https://chatgpt.com.evil.test","https://chatgpt.com@evil.test","https://chatgpt.com:443","https://evil.test/chatgpt.com","https://user@chatgpt.com"})
   assertEquals(OTHER_ORIGIN,classify(1,true,false,raw));
 }
 @Test public void uncertainControls(){
  assertEquals(ABSENT,classify(0,false,false,null));
  assertEquals(AMBIGUOUS,classify(2,true,false,"https://chatgpt.com"));
  assertEquals(HIDDEN,classify(1,false,false,null));
  assertEquals(FOCUSED,classify(1,true,true,"https://chatgpt.com"));
  assertEquals(EMPTY,classify(1,true,false," "));
  assertEquals(UNAVAILABLE,classify(1,true,false,null));
  assertEquals(UNKNOWN,parse(null));assertEquals(UNKNOWN,parse("bad"));
 }
 @Test public void evidenceDoesNotGrantTrust(){
  for(AccountSwitchPolicy.Slot slot:AccountSwitchPolicy.Slot.values()){
   AccountCalibration c=AccountCalibration.observe(slot,true,true,1,1,1,1).withOriginEvidence(EXACT_HTTPS);
   assertEquals(AccountCalibration.Result.ORIGIN_UNVERIFIED,c.result);assertEquals(0,c.sends);
  }
  assertFalse(control(AccountSwitchPolicy.Slot.EDGE,"com.android.chrome","com.android.chrome:id/url_bar"));
  assertFalse(control(AccountSwitchPolicy.Slot.EDGE,"com.microsoft.emmx","evil:id/url_bar"));
  assertTrue(control(AccountSwitchPolicy.Slot.EDGE,"com.microsoft.emmx","com.microsoft.emmx:id/url_bar"));
  assertTrue(control(AccountSwitchPolicy.Slot.FIREFOX,"org.mozilla.firefox","org.mozilla.firefox:id/mozac_browser_toolbar_url_view"));
  assertEquals(UNKNOWN,AccountCalibration.restore(AccountSwitchPolicy.Slot.EDGE,"ORIGIN_UNVERIFIED",1,1,1,0).origin);
 }
}
