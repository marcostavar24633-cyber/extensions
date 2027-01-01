package com.projectmanagerpro;
import org.junit.Test;
import static org.junit.Assert.*;
public class AccountMailPolicyTest {
 @Test public void validLocalLabels(){
  assertEquals("name+alias@gmail.com",AccountMailPolicy.normalize(" name+alias@gmail.com "));
  assertEquals("User@sub.example.com",AccountMailPolicy.normalize("User@sub.example.com"));
  assertEquals("",AccountMailPolicy.normalize("  "));
  assertFalse(AccountMailPolicy.configured(""));
 }
 @Test public void rejectsMalformed(){
  for(String s:new String[]{null,"a","a@@b.com","a@b","a@-b.com","a@b-.com","a..b@b.com",".a@b.com","a.@b.com","a b@b.com","x@b.com\nother","x@b.com/","x@b..com"})
   assertNull(AccountMailPolicy.normalize(s));
 }
 @Test public void reportHasCountsOnly(){
  assertTrue(AccountMailPolicy.status(2,true).contains("2/3"));
  assertTrue(AccountMailPolicy.status(0,null).contains("не проверено"));
  assertTrue(AccountMailPolicy.problems(3,false).contains("приложение недоступно"));
  assertTrue(AccountMailPolicy.problems(3,true).contains("вручную"));
  assertFalse(AccountMailPolicy.status(3,true).contains("@"));
 }
}
