package com.projectmanagerpro;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.projectmanagerpro.AccountSwitchPolicy.Slot.*;
public class AccountSwitchPolicyTest {
 @Test public void fixedTargetsAndOrder() {
  assertArrayEquals(new AccountSwitchPolicy.Slot[]{PWA,EDGE,FIREFOX},AccountSwitchPolicy.Slot.values());
  assertEquals("1 PWA",PWA.numberedLabel());
  assertEquals("2 Edge",EDGE.numberedLabel());
  assertEquals("3 Firefox",FIREFOX.numberedLabel());
  assertEquals("com.microsoft.emmx", AccountSwitchPolicy.target(EDGE,null));
  assertEquals("com.microsoft.emmx", AccountSwitchPolicy.target(EDGE,"com.android.chrome"));
  assertEquals("org.mozilla.firefox", AccountSwitchPolicy.target(FIREFOX,"com.android.chrome"));
  assertEquals("org.chromium.webapk.a123", AccountSwitchPolicy.target(PWA,"org.chromium.webapk.a123"));
 }
 @Test public void rejectArbitraryAndMalformedPackages() {
  for(String p:new String[]{"com.android.chrome","com.microsoft.emmx","org.chromium.webapk.","org.chromium.webapk.a.b","org.chromium.webapk.a/","https://chatgpt.com","org.mozilla.firefox",""})
   assertNull(AccountSwitchPolicy.target(PWA,p));
  assertNull(AccountSwitchPolicy.target(PWA,null));
 }
 @Test public void observedIsPackageOnly() {
  assertTrue(AccountSwitchPolicy.observed(EDGE,null,"com.microsoft.emmx"));
  assertFalse(AccountSwitchPolicy.observed(EDGE,null,"com.android.chrome"));
  assertFalse(AccountSwitchPolicy.observed(FIREFOX,null,"com.microsoft.emmx"));
  assertFalse(AccountSwitchPolicy.observed(PWA,null,null));
  assertFalse(AccountSwitchPolicy.observed(PWA,"org.chromium.webapk.A","org.chromium.webapk.B"));
 }
 @Test public void browserChangeOnly() {
  assertTrue(AccountSwitchPolicy.changedBrowser("com.android.chrome","com.microsoft.emmx"));
  assertTrue(AccountSwitchPolicy.changedBrowser("com.microsoft.emmx","com.android.chrome"));
  assertTrue(AccountSwitchPolicy.changedBrowser("com.android.chrome","org.mozilla.firefox"));
  assertTrue(AccountSwitchPolicy.changedBrowser("com.android.chrome","org.chromium.webapk.A"));
  assertFalse(AccountSwitchPolicy.changedBrowser("com.microsoft.emmx","com.microsoft.emmx"));
  assertFalse(AccountSwitchPolicy.changedBrowser("com.android.chrome","com.android.chrome"));
  assertFalse(AccountSwitchPolicy.changedBrowser("com.android.chrome",null));
  assertFalse(AccountSwitchPolicy.changedBrowser("com.android.chrome","com.android.systemui"));
  assertFalse(AccountSwitchPolicy.changedBrowser(null,"com.microsoft.emmx"));
 }
}
