package com.ultron.app.core

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Events from the Activity to the screen (e.g. the Home button pressed while ULTRON is the launcher). */
object AppEvents {
    private val _home = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val home: SharedFlow<Unit> = _home
    fun homePressed() { _home.tryEmit(Unit) }
}
