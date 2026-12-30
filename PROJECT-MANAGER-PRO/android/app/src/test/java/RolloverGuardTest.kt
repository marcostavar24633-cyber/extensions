package com.projectmanagerpro
import org.junit.Test
import org.junit.Assert.*
class RolloverGuardTest {
 private fun started()=RolloverGuard().apply{assertTrue(begin(ConversationLimit.LENGTH,"p","old","context"))}
 @Test fun oneHandoff(){val g=started();assertFalse(g.begin(ConversationLimit.LENGTH,"p","old","context"));assertNull(g.takeHandoff());assertTrue(g.verify("p","new",true));assertEquals("context",g.takeHandoff());assertNull(g.takeHandoff())}
 @Test fun wrongProject(){val g=started();assertFalse(g.verify("other","new",true));assertFalse(g.verify("p","new",true));assertNull(g.takeHandoff())}
 @Test fun oldChatAndDraft(){val g=started();assertFalse(g.verify("p","old",true));assertFalse(g.verify("p","new",false));assertTrue(g.verify("p","new",true))}
 @Test fun usageLimit(){assertFalse(RolloverGuard().begin(ConversationLimit.USAGE,"p","old","context"))}
 @Test fun cancellation(){val g=started();g.cancel();assertNull(g.takeHandoff());assertFalse(g.verify("p","new",true))}
}
