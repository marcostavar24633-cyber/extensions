package com.projectmanagerpro

import org.junit.Assert.*
import org.junit.Test

class DeferredModelPolicyTest {
 @Test fun permitsSameIdleTarget(){
  assertTrue(DeferredModelPolicy.permits(true,false,false,true,true,true))
 }
 @Test fun rejectsEveryUnsafeCondition(){
  assertFalse(DeferredModelPolicy.permits(false,false,false,true,true,true))
  assertFalse(DeferredModelPolicy.permits(true,true,false,true,true,true))
  assertFalse(DeferredModelPolicy.permits(true,false,true,true,true,true))
  assertFalse(DeferredModelPolicy.permits(true,false,false,false,true,true))
  assertFalse(DeferredModelPolicy.permits(true,false,false,true,false,true))
  assertFalse(DeferredModelPolicy.permits(true,false,false,true,true,false))
 }
}
