package com.projectmanagerpro;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.projectmanagerpro.AccountSwitchDiagnostics.Availability.*;
import static com.projectmanagerpro.AccountSwitchDiagnostics.Event.*;
public class AccountSwitchDiagnosticsTest {
 @Test public void allLaunchersAvailableIsNotAccountOrAutomationProof(){
  AccountSwitchDiagnostics d=new AccountSwitchDiagnostics(AVAILABLE,AVAILABLE,AVAILABLE,AccountSwitchPolicy.Slot.CHROME,true,true,true,false,false,false,LAUNCH_REQUESTED);
  assertTrue(d.summary().contains("3/3"));
  assertTrue(d.report().contains("Активное приложение: CHROME"));
  assertTrue(d.problems().contains("автоматизация и калибровка не подтверждены"));
  assertFalse(d.report().contains("com.android.chrome"));
 }
 @Test public void missingUnknownAndBlockedAreSeparate(){
  AccountSwitchDiagnostics d=new AccountSwitchDiagnostics(UNCONFIGURED,UNAVAILABLE,UNKNOWN,null,false,false,null,null,false,true,BLOCKED_IN_FLIGHT);
  String p=d.problems();
  assertTrue(p.contains("PWA: не настроено"));
  assertTrue(p.contains("Chrome: недоступно"));
  assertTrue(p.contains("Firefox: не проверено"));
  assertTrue(p.contains("Accessibility не подключена"));
  assertTrue(p.contains("Нет разрешения поверх окон"));
  assertTrue(p.contains("ручная привязка"));
  assertTrue(p.contains("предыдущую отправку"));
  assertTrue(d.report().contains("Доверенная привязка: не проверено"));
 }
 @Test public void deniedLaunchAndForegroundAreSeparate(){
  AccountSwitchDiagnostics d=new AccountSwitchDiagnostics(AVAILABLE,AVAILABLE,AVAILABLE,AccountSwitchPolicy.Slot.FIREFOX,true,true,false,true,false,true,LAUNCH_REFUSED);
  assertTrue(d.problems().contains("Последний запрос запуска отклонён"));
  assertTrue(d.report().contains("Активное приложение: FIREFOX"));
  assertTrue(d.report().contains("Доверенная привязка: нет"));
  assertFalse(d.report().contains("org.mozilla.firefox"));
 }
}
