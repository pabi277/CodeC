package com.codeci.ide.ui.gui

/**
 * Phase 107.1 / 107.3 — keys on their way to the remote application.
 *
 * Two halves, both pure:
 *
 * - **Keysyms.** RFB key events carry X11 keysyms, not characters or Android
 *   key codes. [KeysymMapping] turns a committed character, or an Android
 *   key code, into the keysym the X server expects. Printable Latin-1 is its
 *   own code point (X11's rule); everything else is X11's Unicode block
 *   `0x0100_0000 + code point`, so a Bengali or Devanagari letter committed
 *   by a keyboard reaches Tk as the same letter.
 * - **IME composition.** A soft keyboard composes (`setComposingText`) while
 *   the user is still choosing a word and commits (`commitText`) once.
 *   [GuiImePolicy] sends nothing while composing and the whole committed
 *   text once — never half a word twice.
 *
 * The numbers in [KeyCodes] are Android's `KeyEvent.KEYCODE_*` values,
 * written as plain ints so this file never imports Android and the host
 * tests can pin every mapping.
 */
data class RfbKeyAction(val keysym: Int, val down: Boolean)

object Keysyms {
    const val SPACE = 0x0020
    const val TAB = 0xff09
    const val RETURN = 0xff0d
    const val BACK_SPACE = 0xff08
    const val ESCAPE = 0xff1b
    const val DELETE = 0xffff
    const val INSERT = 0xff63
    const val HOME = 0xff50
    const val END = 0xff57
    const val LEFT = 0xff51
    const val UP = 0xff52
    const val RIGHT = 0xff53
    const val DOWN = 0xff54
    const val PAGE_UP = 0xff55
    const val PAGE_DOWN = 0xff56
    const val NUM_LOCK = 0xff7f
    const val KP_ENTER = 0xff8d
    const val SHIFT_LEFT = 0xffe1
    const val SHIFT_RIGHT = 0xffe2
    const val CONTROL_LEFT = 0xffe3
    const val CONTROL_RIGHT = 0xffe4
    const val ALT_LEFT = 0xffe9
    const val ALT_RIGHT = 0xffea
    const val SUPER_LEFT = 0xffeb
    const val F1 = 0xffbe

    /** F1 … F12 are consecutive from [F1]. */
    fun functionKey(n: Int): Int? = if (n in 1..12) F1 + (n - 1) else null

    /** X11's Unicode block: a keysym for every code point beyond Latin-1. */
    const val UNICODE_BLOCK = 0x0100_0000
}

/** Android `KeyEvent.KEYCODE_*` values, as plain numbers (no Android import). */
object KeyCodes {
    const val SPACE = 62
    const val TAB = 61
    const val ENTER = 66
    const val NUMPAD_ENTER = 160
    const val DEL = 67
    const val FORWARD_DEL = 112
    const val ESCAPE = 111
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val MOVE_HOME = 122
    const val MOVE_END = 123
    const val PAGE_UP = 92
    const val PAGE_DOWN = 93
    const val INSERT = 124
    const val SHIFT_LEFT = 59
    const val SHIFT_RIGHT = 60
    const val ALT_LEFT = 57
    const val ALT_RIGHT = 58
    const val F1 = 131
    const val A = 29

    fun functionKey(n: Int): Int = F1 + (n - 1)
}

object KeysymMapping {

    /** The keysym for one character, or null for a control character that is not a key. */
    fun keysymForChar(c: Char): Int? = when (c) {
        '\n', '\r' -> Keysyms.RETURN
        '\t' -> Keysyms.TAB
        '\u0008' -> Keysyms.BACK_SPACE
        '\u001b' -> Keysyms.ESCAPE
        else -> keysymForCodePoint(c.code)
    }

    /** X11's rule: Latin-1 printable → the code point; otherwise the Unicode block. */
    fun keysymForCodePoint(codePoint: Int): Int? {
        if (codePoint < 0x20 || codePoint in 0x7f..0x9f) return null
        return if (codePoint <= 0xff) codePoint else Keysyms.UNICODE_BLOCK or codePoint
    }

    /** A key code the soft keyboard or a hardware key sent as a `KeyEvent`; null when unknown. */
    fun keysymForKeyCode(keyCode: Int): Int? = when (keyCode) {
        KeyCodes.SPACE -> Keysyms.SPACE
        KeyCodes.TAB -> Keysyms.TAB
        KeyCodes.ENTER, KeyCodes.NUMPAD_ENTER -> Keysyms.RETURN
        KeyCodes.DEL -> Keysyms.BACK_SPACE
        KeyCodes.FORWARD_DEL -> Keysyms.DELETE
        KeyCodes.ESCAPE -> Keysyms.ESCAPE
        KeyCodes.DPAD_UP -> Keysyms.UP
        KeyCodes.DPAD_DOWN -> Keysyms.DOWN
        KeyCodes.DPAD_LEFT -> Keysyms.LEFT
        KeyCodes.DPAD_RIGHT -> Keysyms.RIGHT
        KeyCodes.MOVE_HOME -> Keysyms.HOME
        KeyCodes.MOVE_END -> Keysyms.END
        KeyCodes.PAGE_UP -> Keysyms.PAGE_UP
        KeyCodes.PAGE_DOWN -> Keysyms.PAGE_DOWN
        KeyCodes.INSERT -> Keysyms.INSERT
        KeyCodes.SHIFT_LEFT -> Keysyms.SHIFT_LEFT
        KeyCodes.SHIFT_RIGHT -> Keysyms.SHIFT_RIGHT
        KeyCodes.ALT_LEFT -> Keysyms.ALT_LEFT
        KeyCodes.ALT_RIGHT -> Keysyms.ALT_RIGHT
        in KeyCodes.F1..KeyCodes.functionKey(12) -> Keysyms.functionKey(keyCode - KeyCodes.F1 + 1)
        else -> null
    }

    /** Press + release for every code point of [text], in order. */
    fun forCommitText(text: CharSequence): List<RfbKeyAction> {
        val actions = ArrayList<RfbKeyAction>(text.length * 2)
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            i += Character.charCount(cp)
            val keysym = keysymForCodePoint(cp) ?: continue
            actions += RfbKeyAction(keysym, down = true)
            actions += RfbKeyAction(keysym, down = false)
        }
        return actions
    }

    /** Backspace pressed and released [times] times (capped — a keyboard may ask for a whole screen). */
    fun forBackspaces(times: Int): List<RfbKeyAction> =
        List(times.coerceIn(0, MAX_BACKSPACES)) { RfbKeyAction(Keysyms.BACK_SPACE, true) } +
            List(times.coerceIn(0, MAX_BACKSPACES)) { RfbKeyAction(Keysyms.BACK_SPACE, false) }

    /** Press + release of one special key (arrows, Tab, Enter …). */
    fun forSpecialKey(keysym: Int): List<RfbKeyAction> =
        listOf(RfbKeyAction(keysym, down = true), RfbKeyAction(keysym, down = false))

    const val MAX_BACKSPACES = 64
}

/**
 * Phase 107.1 — what the IME surface forwards and when.
 *
 * Composition boundaries are the whole point: `setComposingText` and
 * `finishComposingText` produce NO key events (the text is still in flux or
 * already committed), and `commitText` produces every key once. A stray
 * composing update can therefore never double-type a word.
 */
object GuiImePolicy {

    fun onSetComposingText(@Suppress("UNUSED_PARAMETER") text: CharSequence?): List<RfbKeyAction> = emptyList()

    fun onFinishComposingText(): List<RfbKeyAction> = emptyList()

    fun onCommitText(text: CharSequence?): List<RfbKeyAction> =
        if (text.isNullOrEmpty()) emptyList() else KeysymMapping.forCommitText(text)

    /** A hardware key event: the Android `unicodeChar` when it printed one, else the key code's keysym. */
    fun onKeyEvent(keyCode: Int, unicodeChar: Int): List<RfbKeyAction> {
        if (unicodeChar > 0) {
            val keysym = KeysymMapping.keysymForCodePoint(unicodeChar) ?: return emptyList()
            return KeysymMapping.forSpecialKey(keysym)
        }
        val keysym = KeysymMapping.keysymForKeyCode(keyCode) ?: return emptyList()
        return KeysymMapping.forSpecialKey(keysym)
    }

    fun onDeleteSurroundingText(beforeLength: Int): List<RfbKeyAction> =
        KeysymMapping.forBackspaces(beforeLength)
}
