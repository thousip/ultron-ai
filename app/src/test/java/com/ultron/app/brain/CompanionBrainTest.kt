package com.ultron.app.brain

import com.ultron.app.core.CharacterState
import com.ultron.app.core.DeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs on GitHub Actions with every build: checks the offline brain's language and mood routing. */
class CompanionBrainTest {
    private val device = DeviceInfo(batteryPercent = 76, charging = true, installedApps = 40, time = "10:00")

    @Test fun detectsTeluguScript() = assertTrue(CompanionBrain.isTelugu("నువ్వు ఎలా ఉన్నావు"))
    @Test fun detectsRomanTelugu() = assertTrue(CompanionBrain.isTelugu("ela unnav"))
    @Test fun englishIsNotTelugu() = assertFalse(CompanionBrain.isTelugu("how are you today"))

    @Test fun greetingEnglish() {
        val r = CompanionBrain.reply("hey ultron", device, false)
        assertEquals(CharacterState.GREETING, r.mood); assertFalse(r.telugu)
    }

    @Test fun greetingTeluguRepliesInTelugu() {
        val r = CompanionBrain.reply("నమస్తే", device, false)
        assertEquals(CharacterState.GREETING, r.mood); assertTrue(r.telugu)
        assertTrue(r.text.any { it in 'ఀ'..'౿' })
    }

    @Test fun theyIsNotAGreeting() =
        assertEquals(CharacterState.THINKING, CompanionBrain.reply("they went home", device, false).mood)

    @Test fun sometimesIsNotTime() =
        assertEquals(CharacterState.THINKING, CompanionBrain.reply("sometimes i wonder", device, false).mood)

    @Test fun batteryUsesRealValue() {
        val r = CompanionBrain.reply("what's my battery", device, false)
        assertTrue(r.text.contains("76%")); assertTrue(r.text.contains("charging"))
    }

    @Test fun unknownBatteryIsHonest() =
        assertEquals(CharacterState.ERROR, CompanionBrain.reply("battery?", DeviceInfo(), false).mood)

    @Test fun sadnessGetsSupport() =
        assertEquals(CharacterState.SUPPORTIVE, CompanionBrain.reply("I am so tired today", device, false).mood)

    @Test fun phoneControlIsNotFaked() {
        val r = CompanionBrain.reply("open youtube", device, false)
        assertTrue(r.text.contains("can't control the phone yet"))
    }

    @Test fun repliesCarryCategories() {
        assertEquals(com.ultron.app.anim.ReplyCategory.GREETING, CompanionBrain.reply("hello", device, false).category)
        assertEquals(com.ultron.app.anim.ReplyCategory.JOKE, CompanionBrain.reply("tell me a joke", device, false).category)
        assertEquals(com.ultron.app.anim.ReplyCategory.FAREWELL, CompanionBrain.reply("bye", device, false).category)
        assertEquals(com.ultron.app.anim.ReplyCategory.THANKS, CompanionBrain.reply("thank you", device, false).category)
        assertEquals(com.ultron.app.anim.ReplyCategory.SUPPORT, CompanionBrain.reply("I am sad", device, false).category)
        assertEquals(com.ultron.app.anim.ReplyCategory.UNKNOWN, CompanionBrain.reply("purple elephants", device, false).category)
    }

    @Test fun recognisesQuestions() {
        assertTrue(CompanionBrain.isQuestion("what time is it"))
        assertTrue(CompanionBrain.isQuestion("you ok?"))
        assertTrue(CompanionBrain.isQuestion("నువ్వు ఎలా ఉన్నావు"))
        assertFalse(CompanionBrain.isQuestion("tell me a joke"))
    }
}
