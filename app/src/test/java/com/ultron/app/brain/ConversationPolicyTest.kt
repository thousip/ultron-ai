package com.ultron.app.brain

import com.ultron.app.anim.ReplyCategory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationPolicyTest {
    @Test fun cloudOnlyWhenOnAndUseful() {
        assertFalse(ConversationPolicy.askCloud(false, true, ReplyCategory.UNKNOWN))          // Cloud AI off: never
        assertTrue(ConversationPolicy.askCloud(true, false, ReplyCategory.UNKNOWN))           // offline has no answer
        assertFalse(ConversationPolicy.askCloud(true, false, ReplyCategory.JOKE))             // offline first
        assertTrue(ConversationPolicy.askCloud(true, true, ReplyCategory.JOKE))               // online first
        assertTrue(ConversationPolicy.askCloud(true, true, ReplyCategory.SUPPORT))
        assertFalse(ConversationPolicy.askCloud(true, true, ReplyCategory.INFO))              // time/battery: phone knows best
        assertFalse(ConversationPolicy.askCloud(true, true, ReplyCategory.GREETING))
    }
}
