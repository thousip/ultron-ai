package com.ultron.app.wake

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** In-app messages between the wake-word service and the screen. Nothing leaves the phone. */
object WakeBus {
    private val _wakes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val wakes: SharedFlow<Unit> = _wakes
    private val _resume = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val resume: SharedFlow<Unit> = _resume
    private val _pause = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val pause: SharedFlow<Unit> = _pause

    /** What the service is doing, shown in Settings and the notification. */
    val status = MutableStateFlow("Off")
    val running = MutableStateFlow(false)
    /** True when the wake service is NOT holding the microphone (the handshake for push-to-talk). */
    val micFree = MutableStateFlow(true)
    @Volatile var appVisible = false

    fun wake() { _wakes.tryEmit(Unit) }
    /** The screen finished listening; the service may use the microphone again. */
    fun requestResume() { _resume.tryEmit(Unit) }
    /** The screen is about to use the microphone (mic button): the service lets go of it first. */
    fun requestPause() { _pause.tryEmit(Unit) }
}
