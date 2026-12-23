package com.codeci.ide.ui.terminal

/**
 * Phase 104.3 — alternate-screen scrolling (pure).
 *
 * The alternate screen has no scrollback, so a swipe or a fling there becomes
 * cursor keys unless the program asked for the mouse. That is what makes `less`,
 * `man` and `nano` scroll with a finger, as in Termux.
 *
 * DEC mode 1007 is deliberately NOT required: `less` and `man` never send it
 * (checked against a real `less`, which emits only 1049), so waiting for it
 * would leave exactly the programs this exists for unable to scroll.
 */
object AltScroll {

    /** Whole rows to send ([rows] > 0 = down, < 0 = up) and the sub-row [remainderPx] to carry. */
    data class Steps(val rows: Int, val remainderPx: Float)

    /**
     * True when a swipe or a fling must become cursor keys: alternate screen,
     * and no mouse tracking (a tracking program takes the wheel itself).
     */
    fun active(altScreen: Boolean, mouseMode: Int): Boolean =
        altScreen &&
            (mouseMode and MouseModes.CAPTURE_MASK) == 0

    /**
     * Converts a pixel [deltaPx] into whole rows, keeping the sub-row remainder
     * so slow drags still scroll. Truncates toward zero, so up and down are
     * symmetric. A non-positive [cellH] yields no rows.
     */
    fun steps(deltaPx: Float, remainderPx: Float, cellH: Float): Steps {
        if (cellH <= 0f) return Steps(0, 0f)
        val total = remainderPx + deltaPx
        val rows = (total / cellH).toInt()
        return Steps(rows, total - rows * cellH)
    }
}
