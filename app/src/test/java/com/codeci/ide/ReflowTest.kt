package com.codeci.ide

import com.codeci.ide.ui.terminal.CellFlags
import com.codeci.ide.ui.terminal.TerminalBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 19.1 — resize must REFLOW: soft-wrapped rows rejoin into logical
 * lines and re-split at the new width, the cursor maps through, scrollback
 * participates (and honors its limit), rows-only changes shift rows between
 * screen and scrollback, and the alt screen keeps its rectangular copy.
 */
class ReflowTest {

    private fun line(buf: TerminalBuffer, text: String) {
        for (ch in text) buf.print(ch.code)
        buf.carriageReturn()
        buf.lineFeed()
    }

    @Test
    fun `zoom out rejoins soft-wrapped rows to full width`() {
        val buf = TerminalBuffer(cols = 4, rows = 2, scrollbackLimit = 10)
        "abcdefgh".forEach { buf.print(it.code) }   // row0 wraps into row1

        buf.resize(8, 2)

        assertEquals(8, buf.cols)
        assertEquals('e'.code, buf.cell(4, 0).cp)
        assertEquals("abcdefgh", buf.visibleText())
    }

    @Test
    fun `zoom in re-wraps a long line without losing content`() {
        val buf = TerminalBuffer(cols = 8, rows = 2)
        "abcdefgh".forEach { buf.print(it.code) }

        buf.resize(4, 2)

        // Phase 71.1: the empty second screen row holds nothing, so it is the
        // one that goes — both halves of the rewrapped line stay on screen and
        // nothing is pushed into history (it used to overflow "abcd").
        assertEquals("abcd\nefgh", buf.snapshot().transcriptText())
        assertEquals("abcd\nefgh", buf.visibleText())
        assertEquals(0, buf.scrollbackSize)
    }

    @Test
    fun `hard newlines are not rejoined`() {
        val buf = TerminalBuffer(cols = 4, rows = 2)
        line(buf, "ab")
        line(buf, "cd")

        buf.resize(8, 2)

        // Two separate logical lines (the trailing LF scrolled "ab" into
        // history, so assert over the whole transcript, not just the screen).
        assertEquals("ab\ncd", buf.snapshot().transcriptText())
    }

    @Test
    fun `cursor position maps through a widen`() {
        val buf = TerminalBuffer(cols = 4, rows = 2)
        "abc".forEach { buf.print(it.code) }

        buf.resize(8, 2)

        assertEquals(0, buf.cursorY)
        assertEquals(3, buf.cursorX)
    }

    @Test
    fun `cursor position maps through a narrow`() {
        val buf = TerminalBuffer(cols = 8, rows = 2)
        "abcdefg".forEach { buf.print(it.code) }

        buf.resize(4, 4)

        // Logical column 7 lands on row 1, column 3 of the new 4-col grid.
        assertEquals(1, buf.cursorY)
        assertEquals(3, buf.cursorX)
        assertEquals("abcd\nefg", buf.visibleText())
    }

    @Test
    fun `scrollback reflows and honors its limit`() {
        val buf = TerminalBuffer(cols = 4, rows = 2, scrollbackLimit = 3)
        line(buf, "aa11")
        line(buf, "bb22")
        line(buf, "cc33")
        line(buf, "dd44")
        line(buf, "ee55")
        line(buf, "ff66")

        buf.resize(8, 2)

        // 6 logical lines -> 1 screen row? No: 6 lines, 2 screen rows, at
        // most 3 kept in scrollback -> the oldest line is dropped.
        assertEquals(3, buf.scrollbackSize)
        val snap = buf.snapshot()
        val transcript = snap.transcriptText()
        assertTrue(transcript.contains("ee55"))
        assertTrue(transcript.contains("ff66"))
        assertTrue(!transcript.contains("aa11"))
    }

    @Test
    fun `rows-only grow restores lines from scrollback`() {
        val buf = TerminalBuffer(cols = 4, rows = 2, scrollbackLimit = 10)
        line(buf, "aa")
        line(buf, "bb")
        line(buf, "cc")

        buf.resize(4, 4)

        assertEquals(0, buf.scrollbackSize)
        assertEquals("aa\nbb\ncc", buf.visibleText())
    }

    @Test
    fun `rows-only shrink overflows into scrollback`() {
        val buf = TerminalBuffer(cols = 4, rows = 4, scrollbackLimit = 10)
        line(buf, "aa")
        line(buf, "bb")
        line(buf, "cc")
        // Fill the last row WITHOUT a trailing LF (an LF would scroll "aa"
        // into scrollback before the resize even starts).
        "dd".forEach { buf.print(it.code) }

        buf.resize(4, 2)

        assertEquals(2, buf.scrollbackSize)
        assertEquals("cc\ndd", buf.visibleText())
        assertEquals("aa\nbb", buf.scrollbackText().trimEnd())
    }

    @Test
    fun `rows-only shrink keeps the cursor on its content`() {
        val buf = TerminalBuffer(cols = 4, rows = 4)
        line(buf, "aa")
        line(buf, "bb")
        // Cursor now sits on the row that prints "cc".
        "cc".forEach { buf.print(it.code) }

        buf.resize(4, 2)

        // Phase 71.1: the empty row under the cursor is dropped first, so only
        // "aa" overflows and the cursor row ("cc") stays on screen, last.
        assertEquals(1, buf.cursorY)
        assertEquals('c'.code, buf.cell(0, 1).cp)
        assertEquals("bb\ncc", buf.visibleText())
    }

    @Test
    fun `alt screen keeps a rectangular copy`() {
        val buf = TerminalBuffer(cols = 4, rows = 2)
        buf.enterAltScreen()
        "abcd".forEach { buf.print(it.code) }

        buf.resize(2, 2)

        assertEquals(2, buf.cols)
        assertEquals('a'.code, buf.cell(0, 0).cp)
        assertEquals('b'.code, buf.cell(1, 0).cp)
        // Not reflowed: the row was truncated, not wrapped onto row 1.
        assertEquals(' '.code, buf.cell(0, 1).cp)
    }

    @Test
    fun `wrapped row scrolled into history still rejoins`() {
        val buf = TerminalBuffer(cols = 4, rows = 2, scrollbackLimit = 10)
        "abcdefgh".forEach { buf.print(it.code) }   // row0(wrapped) + row1

        buf.resize(4, 1)                            // rows-only: row0 -> scrollback
        assertEquals(1, buf.rows)
        assertEquals("efgh", buf.visibleText())

        buf.resize(8, 1)                            // width change reflows history too
        assertEquals("abcdefgh", buf.visibleText())
        assertEquals(0, buf.scrollbackSize)
    }

    @Test
    fun `double-width glyph is never split at the new boundary`() {
        val buf = TerminalBuffer(cols = 3, rows = 2)
        buf.print('x'.code)
        buf.print(0x6F22)                            // 漢 = lead + continuation

        buf.resize(2, 2)

        // Fragment 1 shrinks to "x" (blank padding at the boundary), the pair
        // moves to the next fragment intact. Phase 71.1: the trailing empty
        // screen row is dropped, so both fragments stay on screen.
        val snap = buf.snapshot()
        assertEquals("x\n漢", snap.transcriptText())
        assertEquals('x'.code, buf.cell(0, 0).cp)
        assertEquals(0x6F22, buf.cell(0, 1).cp)     // the wide glyph, whole, on row 1
        assertTrue(buf.cell(0, 1).flags and CellFlags.WIDE_LEAD != 0)
        assertEquals(' '.code, buf.cell(1, 1).cp)   // continuation half
    }

    @Test
    fun `wide pair at the right margin wraps whole`() {
        val buf = TerminalBuffer(cols = 4, rows = 2)
        "abc".forEach { buf.print(it.code) }
        buf.print(0x6F22)                            // would straddle col 3

        assertEquals(0x6F22, buf.cell(0, 1).cp)     // starts the next row instead
        assertEquals(2, buf.cursorX)                // lead + continuation
    }

    @Test
    fun `a zoom with a full history keeps the newest lines and the cursor`() {
        // The history was longer than its limit after the reflow; the loop then
        // dropped the lines right above the screen instead of the oldest ones.
        val buf = TerminalBuffer(cols = 8, rows = 3, scrollbackLimit = 10)
        for (i in 1..13) line(buf, "line%04d".format(i))
        for (ch in "now") buf.print(ch.code)
        buf.resize(4, 3)
        val snap = buf.snapshot()
        val rows = (snap.scrollbackLines + snap.lines).map { it.text.trimEnd() }
        assertEquals(13, rows.size)
        assertEquals(
            listOf("line", "0009", "line", "0010", "line", "0011", "line", "0012", "line", "0013", "now"),
            rows.takeLast(11),
        )
        assertEquals("now", snap.lines[snap.cursorY].text.trimEnd())
        assertEquals(3, snap.cursorX)
    }
}
