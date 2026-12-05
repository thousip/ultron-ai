package com.ultron.app.actions

/**
 * Decides, from evidence only, whether an app ULTRON asked Android to open really opened. Pure Kotlin, unit-tested.
 *
 * Why this exists: Android does NOT throw when it blocks an activity start from the background (Android 10+
 * "background activity launch" rules); the call simply returns. The old code treated "no exception" as "opened" and
 * said "Opening YouTube." even when nothing happened. Now ULTRON says "opened" only with evidence:
 *  - the Accessibility service (if you enabled it) sees the target app in front, or
 *  - ULTRON's own screen was covered right after the launch (it was on screen and then went to the background).
 */
object LaunchRules {
    enum class Verdict {
        /** The Accessibility service saw the app in front. */
        CONFIRMED,
        /** ULTRON was on screen and got covered right after the launch: something opened. */
        LIKELY,
        /** ULTRON stayed on screen: Android (or the phone maker's app-launch protection) blocked it. */
        BLOCKED,
        /** ULTRON was already in the background and can't check (no Accessibility service). */
        UNKNOWN,
    }

    /**
     * [wasVisible]: ULTRON's screen was in front when the launch started. [covered]: it went to the background since.
     * [frontPkg]: the app in front according to the Accessibility service (null = service off or no answer).
     * [targetPkg]: the app we wanted (null for role intents like "the dialer", where any app other than ULTRON counts).
     */
    fun verdict(wasVisible: Boolean, covered: Boolean, frontPkg: String?, targetPkg: String?, ownPkg: String): Verdict = when {
        frontPkg != null && targetPkg != null && frontPkg == targetPkg -> Verdict.CONFIRMED
        frontPkg != null && targetPkg == null && frontPkg != ownPkg && frontPkg.isNotEmpty() -> Verdict.CONFIRMED
        wasVisible && covered -> Verdict.LIKELY
        wasVisible -> Verdict.BLOCKED
        else -> Verdict.UNKNOWN
    }

    /** True when waiting longer can't change the verdict. */
    fun settled(v: Verdict) = v == Verdict.CONFIRMED || v == Verdict.LIKELY

    /** Spoken result. Never says "opened" without evidence. */
    fun message(v: Verdict, label: String, te: Boolean): ActionResult = when (v) {
        Verdict.CONFIRMED -> ActionResult(true, true, if (te) "$label తెరిచాను." else "Opened $label.")
        // ULTRON was covered, but nothing confirmed WHICH app came up (a ColorOS "allow?" prompt also covers it).
        Verdict.LIKELY -> ActionResult(true, false, if (te) "$label తెరుస్తున్నాను." else "Opening $label.")
        Verdict.BLOCKED -> ActionResult(false, false, if (te)
            "$label తెరవమని Android ని అడిగాను, కానీ అది తెరుచుకోలేదు. ఫోన్ అడిగితే \"Allow\" నొక్కు, లేదా ULTRON యాప్ ఇన్ఫోలో యాప్ లాంచ్ అనుమతులు చూడు."
        else "I asked Android to open $label, but it didn't open: ULTRON is still on screen. If your phone showed an \"allow\" prompt, " +
            "tap Allow and ask again. Some phones (like OPPO/ColorOS) let you block apps from opening other apps; check ULTRON's App info.")
        Verdict.UNKNOWN -> ActionResult(true, false, if (te)
            "$label తెరవమని అడిగాను, కానీ ULTRON బ్యాక్‌గ్రౌండ్‌లో ఉంది కాబట్టి తెరుచుకుందో చెక్ చేయలేను. Settings → Phone control లో \"ULTRON screen reader\" ఆన్ చేస్తే చెక్ చేయగలను."
        else "I asked Android to open $label, but ULTRON was in the background, where Android often blocks this, and I can't check it. " +
            "Turn on \"ULTRON screen reader\" (Settings → Phone control) so I can open apps from the background and confirm it.")
    }
}
