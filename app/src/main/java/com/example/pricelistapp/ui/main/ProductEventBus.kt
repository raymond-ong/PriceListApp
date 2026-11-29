package com.example.pricelistapp.ui.main

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

object ProductEventBus {
    private val _events = MutableSharedFlow<Unit>(replay = 0, extraBufferCapacity = 10)
    val events: SharedFlow<Unit> = _events

    fun notifyProductChanged() {
        _events.tryEmit(Unit)
    }
}
