package com.codeci.ide.ui.terminal

/** Phase 105 — one full line of output, and where the tapped cell is in it. */
data class LogicalCell(val text: String, val offset: Int)

/**
 * Phase 105 — the lines a program printed, not the rows the screen cut them
 * into. A phone is about 50 columns wide, so an absolute path in a traceback
 * and most links span two or three rows; matching row by row would miss the
 * path and open half of the link.
 *
 * A row marked [TerminalLine.wrapped] continues on the next one (Phase 103.1).
 * Text keeps one character per cell here, so an offset maps back to its cell.
 */
object LogicalLines {

    /** A line longer than this many rows is a blob; scanning stops there. */
    const val MAX_ROWS = 64

    /** The whole line through cell [row], [col], or null outside the buffer. */
    fun at(snap: TerminalSnapshot, row: Long, col: Int): LogicalCell? {
        snap.absoluteLine(row) ?: return null
        var first = row
        while (row - first < MAX_ROWS && snap.absoluteLine(first - 1)?.wrapped == true) first--
        val text = StringBuilder()
        var offset = col.coerceAtLeast(0)
        var at = first
        while (at - first < 2 * MAX_ROWS) {
            val line = snap.absoluteLine(at) ?: break
            if (at < row) offset += line.text.length
            text.append(line.text)
            if (!line.wrapped) break
            at++
        }
        return LogicalCell(text.toString().trimEnd(), offset)
    }

    /** Every line in the history and on the screen, oldest first. */
    fun all(snap: TerminalSnapshot): List<String> {
        val out = ArrayList<String>()
        val current = StringBuilder()
        var rows = 0
        for (line in snap.scrollbackLines.asSequence() + snap.lines.asSequence()) {
            current.append(line.text)
            rows++
            if (line.wrapped && rows < MAX_ROWS) continue
            out.add(current.toString().trimEnd())
            current.setLength(0)
            rows = 0
        }
        if (current.isNotEmpty()) out.add(current.toString().trimEnd())
        return out
    }
}

/**
 * Phase 105.1 — which rows a tap may have meant. A terminal row is about 20 dp
 * high, under half of a 48 dp target, so a tap also reaches the rows whose edge
 * is within [reachPx] of the finger, nearest first.
 *
 * From the cursor's row down a tap means "type here", so there it reaches
 * nothing but its own row: an error above the prompt must not eat it.
 */
object TapReach {

    fun rows(y: Float, cellH: Int, reachPx: Float, rowCount: Int, cursorRow: Int): List<Int> {
        if (cellH <= 0 || rowCount <= 0) return emptyList()
        val own = (y / cellH).toInt().coerceIn(0, rowCount - 1)
        if (own >= cursorRow) return listOf(own)
        fun distance(row: Int): Float =
            if (row < own) y - (row + 1) * cellH else row * cellH.toFloat() - y
        return listOf(own) + (0 until rowCount)
            .filter { it != own && it < cursorRow && distance(it) <= reachPx }
            .sortedBy { distance(it) }
    }
}
