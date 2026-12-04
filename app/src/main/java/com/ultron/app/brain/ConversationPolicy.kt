package com.ultron.app.brain

import com.ultron.app.anim.ReplyCategory

/** When should Cloud AI answer a chat message? Pure Kotlin, unit-tested. Phone commands never use the cloud. */
object ConversationPolicy {
    /** Replies the offline brain should always give itself: instant, or about this phone (time, battery, who ULTRON is). */
    private val LOCAL = setOf(
        ReplyCategory.INFO, ReplyCategory.GREETING, ReplyCategory.FAREWELL, ReplyCategory.THANKS, ReplyCategory.GOOD_MORNING,
        ReplyCategory.GOOD_NIGHT, ReplyCategory.IDENTITY, ReplyCategory.ABILITIES, ReplyCategory.BLOCKED, ReplyCategory.CONFIRM,
        ReplyCategory.ACTION_DONE, ReplyCategory.ACTION_FAILED,
    )

    /**
     * Cloud is asked when it is ON and: the offline brain has no answer, or "online first" is on and the
     * question isn't one the phone answers better itself. If the cloud fails, the offline reply is used.
     */
    fun askCloud(cloudOn: Boolean, onlineFirst: Boolean, offline: ReplyCategory): Boolean =
        cloudOn && (offline == ReplyCategory.UNKNOWN || (onlineFirst && offline !in LOCAL))
}
