package com.ultron.app.voice

/**
 * Clear text for every Android SpeechRecognizer error code (values from android.speech.SpeechRecognizer).
 * Pure Kotlin, unit-tested, so no code ever shows up as a bare number without an explanation.
 */
object SpeechErrors {
    const val NETWORK_TIMEOUT = 1
    const val NETWORK = 2
    const val AUDIO = 3
    const val SERVER = 4
    const val CLIENT = 5
    const val SPEECH_TIMEOUT = 6
    const val NO_MATCH = 7
    const val RECOGNIZER_BUSY = 8
    const val INSUFFICIENT_PERMISSIONS = 9
    const val TOO_MANY_REQUESTS = 10
    const val SERVER_DISCONNECTED = 11
    const val LANGUAGE_NOT_SUPPORTED = 12
    const val LANGUAGE_UNAVAILABLE = 13
    const val CANNOT_CHECK_SUPPORT = 14
    const val CANNOT_LISTEN_TO_DOWNLOAD_EVENTS = 15

    /** Short name for Diagnostics. */
    fun name(code: Int): String = when (code) {
        NETWORK_TIMEOUT -> "NETWORK_TIMEOUT"; NETWORK -> "NETWORK"; AUDIO -> "AUDIO"; SERVER -> "SERVER"
        CLIENT -> "CLIENT"; SPEECH_TIMEOUT -> "SPEECH_TIMEOUT"; NO_MATCH -> "NO_MATCH"; RECOGNIZER_BUSY -> "RECOGNIZER_BUSY"
        INSUFFICIENT_PERMISSIONS -> "INSUFFICIENT_PERMISSIONS"; TOO_MANY_REQUESTS -> "TOO_MANY_REQUESTS"
        SERVER_DISCONNECTED -> "SERVER_DISCONNECTED"; LANGUAGE_NOT_SUPPORTED -> "LANGUAGE_NOT_SUPPORTED"
        LANGUAGE_UNAVAILABLE -> "LANGUAGE_UNAVAILABLE"; CANNOT_CHECK_SUPPORT -> "CANNOT_CHECK_SUPPORT"
        CANNOT_LISTEN_TO_DOWNLOAD_EVENTS -> "CANNOT_LISTEN_TO_DOWNLOAD_EVENTS"
        else -> "UNKNOWN"
    }

    /** What the user should read (and hear). [lang] is the language label, e.g. "English". */
    fun describe(code: Int, lang: String, online: Boolean): String = when (code) {
        NO_MATCH -> "I didn't catch that. Try again?"
        SPEECH_TIMEOUT -> "I didn't hear anything. Tap the mic and speak."
        INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing. Allow it in App info → Permissions."
        NETWORK, NETWORK_TIMEOUT ->
            if (online) "Online speech recognition needs the internet, and the connection failed."
            else "The $lang speech model on this phone needs the internet right now. Download it in Settings → Voice, or allow online recognition."
        LANGUAGE_NOT_SUPPORTED -> "This phone's speech service doesn't support $lang" + (if (online) "." else " offline. You can allow online recognition in Settings → Voice.")
        LANGUAGE_UNAVAILABLE -> "The $lang speech model isn't installed yet. Settings → Voice → Download speech model, then run Voice check."
        RECOGNIZER_BUSY -> "The speech service is busy (maybe still finishing). Try again in a moment."
        AUDIO -> "The microphone couldn't record. Another app (or the wake word) may be using it. Try again."
        SERVER, SERVER_DISCONNECTED -> "The phone's speech service stopped unexpectedly. Try again; if it repeats, restart the phone."
        CLIENT -> "The speech service rejected the request. Try again."
        TOO_MANY_REQUESTS -> "Too many speech requests in a short time. Wait a few seconds."
        CANNOT_CHECK_SUPPORT -> "Couldn't check which languages this phone supports."
        CANNOT_LISTEN_TO_DOWNLOAD_EVENTS -> "Android started the download but can't report its progress. Run Voice check in a few minutes."
        else -> "Speech recognition error (code $code)."
    }

    /** Errors worth one automatic retry (the service was busy or just shutting down). */
    fun retryable(code: Int) = code == RECOGNIZER_BUSY || code == CLIENT || code == SERVER_DISCONNECTED
}
