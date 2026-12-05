package com.ultron.app.core

import android.app.Activity
import java.lang.ref.WeakReference

/**
 * Is ULTRON's screen in front right now, and which Activity shows it. Set by [com.ultron.app.MainActivity].
 * Used to launch other apps from the visible Activity (Android's preferred, foreground way) and to check afterwards
 * that the launch really covered ULTRON. Holds the Activity weakly, so it never leaks.
 */
object AppForeground {
    @Volatile var visible: Boolean = false
        private set
    /** Counts every time ULTRON's screen leaves the front (another app or dialog covered it). */
    @Volatile var coveredCount: Long = 0
        private set
    @Volatile private var ref: WeakReference<Activity>? = null

    fun resumed(a: Activity) { ref = WeakReference(a); visible = true }
    fun paused() { visible = false; coveredCount++ }
    fun destroyed(a: Activity) { if (ref?.get() === a) ref = null }

    /** The visible, alive Activity, or null. */
    fun activity(): Activity? = ref?.get()?.takeIf { visible && !it.isFinishing && !it.isDestroyed }
}
