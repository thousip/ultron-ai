package com.ultron.app.actions

/** What SONU is doing right now, shown on the home screen (Mission 5). Pure Kotlin, unit-tested. */
enum class AgentPhase(val en: String, val te: String, val terminal: Boolean = false) {
    IDLE("", ""),
    LISTENING("Listening…", "వింటున్నాను…"),
    UNDERSTANDING("Understanding…", "అర్థం చేసుకుంటున్నాను…"),
    PLANNING("Planning the steps…", "స్టెప్స్ ప్లాన్ చేస్తున్నాను…"),
    EXECUTING("Working…", "చేస్తున్నాను…"),
    WAITING_PERMISSION("Waiting for Android permission", "Android అనుమతి కోసం ఎదురు చూస్తున్నాను"),
    OPENING_APP("Opening the app…", "యాప్ తెరుస్తున్నాను…"),
    READING_SCREEN("Reading the screen…", "స్క్రీన్ చదువుతున్నాను…"),
    SEARCHING("Searching…", "వెతుకుతున్నాను…"),
    RECOVERING("That failed. Trying once more…", "విఫలమైంది, మళ్ళీ ప్రయత్నిస్తున్నాను…"),
    DONE("Done ✓", "అయిపోయింది ✓", terminal = true),
    CANCELLED("Cancelled", "రద్దు చేశాను", terminal = true),
    FAILED("Couldn't finish ✗", "పూర్తి కాలేదు ✗", terminal = true);

    companion object {
        fun forCommand(c: Command): AgentPhase = when (c) {
            is Command.OpenApp, Command.PreviousApp -> OPENING_APP
            is Command.ReadScreen, Command.ScreenActions -> READING_SCREEN
            is Command.Search, is Command.AppSearch, is Command.PlaceSearch, is Command.PlaySearch, is Command.YouTubePlay, is Command.ContactLookup -> SEARCHING
            is Command.Chain -> PLANNING
            else -> EXECUTING
        }
    }
}
