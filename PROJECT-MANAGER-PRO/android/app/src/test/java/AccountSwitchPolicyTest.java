package com.projectmanagerpro;
import org.junit.Test;
import static org.junit.Assert.*;
public class AccountSwitchPolicyTest {
 @Test public void fixedTargets() {
  assertEquals("com.android.chrome", AccountSwitchPolicy.target(AccountSwitchPolicy.Slot.CHROME,null));
  assertEquals("org.mozilla.firefox", AccountSwitchPolicy.target(AccountSwitchPolicy.Slot.FIREFOX,"com.android.chrome"));
  assertEquals("org.chromium.webapk.a123", AccountSwitchPolicy.target(AccountSwitchPolicy.Slot.PWA,"org.chromium.webapk.a123"));
 }
 @Test public void rejectArbitraryAndMalformedPackages() {
  for(String p:new String[]{"com.android.chrome","org.chromium.webapk.","org.chromium.webapk.a.b","org.chromium.webapk.a/","https://chatgpt.com","org.mozilla.firefox",""})
   assertNull(AccountSwitchPolicy.target(AccountSwitchPolicy.Slot.PWA,p));
  assertNull(AccountSwitchPolicy.target(AccountSwitchPolicy.Slot.PWA,null));
 }
 @Test public void observedIsPackageOnly() {
  assertTrue(AccountSwitchPolicy.observed(AccountSwitchPolicy.Slot.CHROME,null,"com.android.chrome"));
  assertFalse(AccountSwitchPolicy.observed(AccountSwitchPolicy.Slot.FIREFOX,null,"com.android.chrome"));
  assertFalse(AccountSwitchPolicy.observed(AccountSwitchPolicy.Slot.PWA,null,null));
  assertFalse(AccountSwitchPolicy.observed(AccountSwitchPolicy.Slot.PWA,"org.chromium.webapk.A","org.chromium.webapk.B"));
 }
 @Test public void browserChangeOnly() {
  assertTrue(AccountSwitchPolicy.changedBrowser("com.android.chrome","org.mozilla.firefox"));
  assertTrue(AccountSwitchPolicy.changedBrowser("com.android.chrome","org.chromium.webapk.A"));
  assertFalse(AccountSwitchPolicy.changedBrowser("com.android.chrome","com.android.chrome"));
  assertFalse(AccountSwitchPolicy.changedBrowser("com.android.chrome",null));
  assertFalse(AccountSwitchPolicy.changedBrowser("com.android.chrome","com.android.systemui"));
  assertFalse(AccountSwitchPolicy.changedBrowser(null,"org.mozilla.firefox"));
 }
}
