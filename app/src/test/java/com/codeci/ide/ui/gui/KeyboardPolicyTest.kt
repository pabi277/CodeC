package com.codeci.ide.ui.gui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 107.3 — the soft keyboard on the display: the user's toggle wins; unknown remote focus changes nothing. */
class KeyboardPolicyTest {

    @Test
    fun `the toggle shows and hides and marks the choice as the user's`() {
        val shown = GuiKeyboardPolicy.onToggle(GuiKeyboardState())
        assertTrue(shown.shown)
        assertTrue(shown.manualOverride)
        val hidden = GuiKeyboardPolicy.onToggle(shown)
        assertFalse(hidden.shown)
        assertTrue(hidden.manualOverride)
    }

    @Test
    fun `RFB cannot report remote focus, so no hint arrives and nothing changes`() {
        val state = GuiKeyboardState(shown = false)
        assertEquals(state, GuiKeyboardPolicy.onRemoteHint(state, textFocused = null))
        assertEquals(GuiKeyboardState(shown = true, manualOverride = true), GuiKeyboardPolicy.onRemoteHint(GuiKeyboardState(shown = true, manualOverride = true), null))
    }

    @Test
    fun `a focus hint would apply only while the user has not overridden`() {
        val open = GuiKeyboardPolicy.onRemoteHint(GuiKeyboardState(), textFocused = true)
        assertTrue(open.shown)
        assertFalse(open.manualOverride)
        val closed = GuiKeyboardPolicy.onRemoteHint(open, textFocused = false)
        assertFalse(closed.shown)
        // The user hid it: a hint to show is ignored.
        val manual = GuiKeyboardPolicy.onToggle(GuiKeyboardState(shown = true, manualOverride = false))
        assertFalse(manual.shown)
        assertEquals(manual, GuiKeyboardPolicy.onRemoteHint(manual, textFocused = true))
    }

    @Test
    fun `the end of a run puts the keyboard away and forgets the override`() {
        val state = GuiKeyboardPolicy.onRunEnded(GuiKeyboardState(shown = true, manualOverride = true))
        assertEquals(GuiKeyboardState(), state)
    }
}
