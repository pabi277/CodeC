package com.codeci.ide.ui.gui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 107.1 / 107.3 — characters and key codes to X11 keysyms; IME composition boundaries. */
class KeysymMappingTest {

    @Test
    fun `printable Latin-1 is its own code point`() {
        assertEquals(0x61, KeysymMapping.keysymForChar('a'))
        assertEquals(0x41, KeysymMapping.keysymForChar('A'))
        assertEquals(0x30, KeysymMapping.keysymForChar('0'))
        assertEquals(0x20, KeysymMapping.keysymForChar(' '))
        assertEquals(0xE9, KeysymMapping.keysymForChar('é'))
    }

    @Test
    fun `control characters map to the keys the X server expects`() {
        assertEquals(Keysyms.RETURN, KeysymMapping.keysymForChar('\n'))
        assertEquals(Keysyms.RETURN, KeysymMapping.keysymForChar('\r'))
        assertEquals(Keysyms.TAB, KeysymMapping.keysymForChar('\t'))
        assertEquals(Keysyms.BACK_SPACE, KeysymMapping.keysymForChar('\b'))
        assertEquals(Keysyms.ESCAPE, KeysymMapping.keysymForChar('\u001b'))
        assertNull(KeysymMapping.keysymForChar('\u0000'))
        assertNull(KeysymMapping.keysymForCodePoint(0x7f))
    }

    @Test
    fun `non-Latin text uses X11's Unicode keysym block`() {
        // Bengali "ক" (U+0995) — what a Bengali keyboard commits on the owner's phone.
        assertEquals(0x01000995, KeysymMapping.keysymForChar('ক'))
        assertEquals(0x01000995, KeysymMapping.keysymForCodePoint(0x0995))
        assertEquals(0x0101F600, KeysymMapping.keysymForCodePoint(0x1F600))
        assertEquals(0xFF, KeysymMapping.keysymForCodePoint(0xFF))
    }

    @Test
    fun `Android key codes map to the special keys`() {
        assertEquals(Keysyms.RETURN, KeysymMapping.keysymForKeyCode(KeyCodes.ENTER))
        assertEquals(Keysyms.RETURN, KeysymMapping.keysymForKeyCode(KeyCodes.NUMPAD_ENTER))
        assertEquals(Keysyms.BACK_SPACE, KeysymMapping.keysymForKeyCode(KeyCodes.DEL))
        assertEquals(Keysyms.DELETE, KeysymMapping.keysymForKeyCode(KeyCodes.FORWARD_DEL))
        assertEquals(Keysyms.TAB, KeysymMapping.keysymForKeyCode(KeyCodes.TAB))
        assertEquals(Keysyms.ESCAPE, KeysymMapping.keysymForKeyCode(KeyCodes.ESCAPE))
        assertEquals(Keysyms.UP, KeysymMapping.keysymForKeyCode(KeyCodes.DPAD_UP))
        assertEquals(Keysyms.DOWN, KeysymMapping.keysymForKeyCode(KeyCodes.DPAD_DOWN))
        assertEquals(Keysyms.LEFT, KeysymMapping.keysymForKeyCode(KeyCodes.DPAD_LEFT))
        assertEquals(Keysyms.RIGHT, KeysymMapping.keysymForKeyCode(KeyCodes.DPAD_RIGHT))
        assertEquals(Keysyms.HOME, KeysymMapping.keysymForKeyCode(KeyCodes.MOVE_HOME))
        assertEquals(Keysyms.END, KeysymMapping.keysymForKeyCode(KeyCodes.MOVE_END))
        assertEquals(Keysyms.PAGE_UP, KeysymMapping.keysymForKeyCode(KeyCodes.PAGE_UP))
        assertEquals(Keysyms.PAGE_DOWN, KeysymMapping.keysymForKeyCode(KeyCodes.PAGE_DOWN))
        assertEquals(Keysyms.INSERT, KeysymMapping.keysymForKeyCode(KeyCodes.INSERT))
        assertEquals(Keysyms.SPACE, KeysymMapping.keysymForKeyCode(KeyCodes.SPACE))
        assertEquals(Keysyms.SHIFT_LEFT, KeysymMapping.keysymForKeyCode(KeyCodes.SHIFT_LEFT))
        assertEquals(Keysyms.F1, KeysymMapping.keysymForKeyCode(KeyCodes.F1))
        assertEquals(Keysyms.functionKey(12), KeysymMapping.keysymForKeyCode(KeyCodes.F1 + 11))
        assertNull(KeysymMapping.keysymForKeyCode(KeyCodes.F1 + 12))
        assertNull(KeysymMapping.keysymForKeyCode(0))
    }

    @Test
    fun `committed text becomes press and release per code point, in order`() {
        val actions = KeysymMapping.forCommitText("ab")
        assertEquals(
            listOf(
                RfbKeyAction(0x61, true), RfbKeyAction(0x61, false),
                RfbKeyAction(0x62, true), RfbKeyAction(0x62, false),
            ),
            actions,
        )
        // A surrogate pair is ONE key, not two broken halves.
        val emoji = KeysymMapping.forCommitText("😀")
        assertEquals(2, emoji.size)
        assertEquals(0x0101F600, emoji[0].keysym)
        assertTrue(emoji[0].down)
        assertTrue(KeysymMapping.forCommitText("").isEmpty())
    }

    @Test
    fun `backspaces are capped and come as press then release`() {
        val actions = KeysymMapping.forBackspaces(3)
        assertEquals(6, actions.size)
        assertEquals(listOf(true, true, true, false, false, false), actions.map { it.down })
        assertEquals(2 * KeysymMapping.MAX_BACKSPACES, KeysymMapping.forBackspaces(10_000).size)
        assertTrue(KeysymMapping.forBackspaces(-1).isEmpty())
    }

    @Test
    fun `composing text never reaches the remote application`() {
        assertTrue(GuiImePolicy.onSetComposingText("tki").isEmpty())
        assertTrue(GuiImePolicy.onFinishComposingText().isEmpty())
        assertTrue(GuiImePolicy.onCommitText(null).isEmpty())
        assertTrue(GuiImePolicy.onCommitText("").isEmpty())
        // The committed word arrives once, whole.
        val committed = GuiImePolicy.onCommitText("tkinter")
        assertEquals(7 * 2, committed.size)
        assertEquals(0x74, committed.first().keysym)
        // deleteSurroundingText is backspaces.
        assertEquals(4, GuiImePolicy.onDeleteSurroundingText(2).size)
    }

    @Test
    fun `a hardware key event prefers the character it printed`() {
        val typed = GuiImePolicy.onKeyEvent(KeyCodes.A, 'A'.code)
        assertEquals(listOf(RfbKeyAction(0x41, true), RfbKeyAction(0x41, false)), typed)
        val arrow = GuiImePolicy.onKeyEvent(KeyCodes.DPAD_UP, 0)
        assertEquals(listOf(RfbKeyAction(Keysyms.UP, true), RfbKeyAction(Keysyms.UP, false)), arrow)
        assertTrue(GuiImePolicy.onKeyEvent(999, 0).isEmpty())
    }
}
