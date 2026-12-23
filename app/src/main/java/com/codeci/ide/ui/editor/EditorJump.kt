package com.codeci.ide.ui.editor

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Phase 105.1 — the one place a location tapped in the terminal waits for the
 * editor. The editor's ViewModel belongs to its own back-stack entry, so the
 * terminal cannot call it; and the editor's route is opened once per session
 * (`EditorRouteOpen`), so the location cannot ride on the route either.
 *
 * In memory only: a tap is worth nothing after the process that heard it.
 */
object EditorJump {

    private val _pending = MutableStateFlow<SourceTarget?>(null)
    val pending: StateFlow<SourceTarget?> = _pending

    fun request(target: SourceTarget) {
        _pending.value = target
    }

    /** Clears [target] once the editor took it; a newer request stays. */
    fun consume(target: SourceTarget) {
        _pending.compareAndSet(target, null)
    }
}
