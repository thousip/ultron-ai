package com.ultron.app.screen

/** Pure helpers for "is ULTRON's Accessibility service switched on?". Unit-tested. */
object AccessStatus {
    /**
     * Android stores enabled services as "pkg/cls:pkg/cls" (cls may be short, ".screen.X"). True if ours is listed.
     * Listed but not connected = switched on in Settings, but Android hasn't started it (often a battery manager killed it).
     */
    fun listed(setting: String?, pkg: String, cls: String): Boolean {
        if (setting.isNullOrBlank()) return false
        val short = if (cls.startsWith("$pkg.")) cls.removePrefix(pkg) else cls
        return setting.split(':').map { it.trim() }.any { it.equals("$pkg/$cls", true) || it.equals("$pkg/$short", true) }
    }

    enum class State { OFF, ON_NOT_CONNECTED, CONNECTED }

    fun state(listed: Boolean, connected: Boolean) = when {
        connected -> State.CONNECTED
        listed -> State.ON_NOT_CONNECTED
        else -> State.OFF
    }
}
