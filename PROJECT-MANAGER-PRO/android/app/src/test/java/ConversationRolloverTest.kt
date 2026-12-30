package com.projectmanagerpro
import org.junit.Test
import org.junit.Assert.*
class ConversationRolloverTest {
 @Test fun lengthLimit(){assertEquals(ConversationLimit.LENGTH,ConversationRollover.classify("You have reached the maximum length for this conversation"))}
 @Test fun russianLength(){assertEquals(ConversationLimit.LENGTH,ConversationRollover.classify("Достигнута максимальная длина этого диалога"))}
 @Test fun usageNeverRollsOver(){assertEquals(ConversationLimit.USAGE,ConversationRollover.classify("Message limit. Maximum conversation length"))}
 @Test fun ordinaryNotice(){assertEquals(ConversationLimit.NONE,ConversationRollover.classify("Ответ генерируется"))}
 @Test fun missingContextBlocks(){assertNull(ConversationRollover.handoff("Project","repo","task",""))}
 @Test fun preservesContext(){val s=ConversationRollover.handoff("Project","repo","task","commit abc")!!;assertTrue(s.contains("commit abc"));assertTrue(s.contains("repo"))}
}
