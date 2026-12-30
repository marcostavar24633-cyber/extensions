package com.projectmanagerpro
import org.junit.Test
import org.junit.Assert.*
class ChromeNewlineRegressionTest {
 private fun field(value:String,chrome:Boolean=true,start:Int=1,end:Int=1)=Composer(value,null,false,chrome,start,end)
 @Test fun reportedNewlineWithoutSend(){assertTrue(field("\n").canPrepare(0,false,false))}
 @Test fun generationReceipt(){assertTrue(field("\n").empty(true))}
 @Test fun enabledSendPreservesDraft(){assertFalse(field("\n").canPrepare(1,false,true))}
 @Test fun realDraftPreserved(){assertFalse(field("draft").canPrepare(0,false,true))}
 @Test fun nativeNewlinePreserved(){assertFalse(field("\n",false).canPrepare(0,false,true))}
 @Test fun selectionMustBeCollapsed(){assertFalse(field("\n",true,0,1).canPrepare(0,false,true))}
}
