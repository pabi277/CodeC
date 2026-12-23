package com.codeci.ide.ui.editor

import java.security.MessageDigest

/**
 * Lets the editor open and edit a file it could not draw (crash #123).
 *
 * A web page with its images inside it holds megabytes of text on one line.
 * [hide] swaps each such stretch for a short marker, so the buffer stays small
 * and keeps its colours; [restore] puts the exact text back before the buffer
 * is written. What is on disk, and so what runs, is always the complete file.
 *
 * Nothing is lost silently: a marker the user deletes is a deletion he made,
 * but a marker that was changed cannot be put back, so [restore] answers null
 * and the caller must not write the file.
 *
 * One instance per editor session. Pure Kotlin, host-tested.
 */
class HiddenText {

    /** Marker id → the text it stands for. The id comes from the text, so a reload reuses it. */
    private val hidden = HashMap<String, String>()

    fun hide(text: String): String {
        // The usual file: nothing to do, and the same String comes back.
        if (text.length <= MAX_LINE_CHARS) return text
        val shortened = if (EditorFileLimits.hasLineLongerThan(text, MAX_LINE_CHARS)) hideLongLines(text) else text
        if (shortened.length <= MAX_VISIBLE_CHARS) return shortened
        // Still too much: show the beginning, up to a whole line, and keep the rest aside.
        val cut = shortened.lastIndexOf('\n', MAX_VISIBLE_CHARS) + 1
        if (cut <= 0) return shortened
        // The rest may hold markers of its own; it is stored as the real text.
        val rest = restore(shortened.substring(cut)) ?: return shortened
        return shortened.substring(0, cut) + markerFor(rest)
    }

    /** The complete text of [text], or null when a marker in it was damaged. */
    fun restore(text: String): String? {
        if (hidden.isEmpty()) return if (MARKER.containsMatchIn(text)) null else text
        // Pieces of a marker outside every whole marker: somebody typed inside one.
        val outside = MARKER.replace(text, "\n")
        if (OPEN in outside || CLOSE in outside || ID.findAll(outside).any { it.value in hidden }) return null
        val out = StringBuilder(text.length)
        var from = 0
        for (match in MARKER.findAll(text)) {
            val original = hidden[match.groupValues[1]] ?: return null
            if (original.length.toString() != match.groupValues[2]) return null
            out.append(text, from, match.range.first).append(original)
            from = match.range.last + 1
        }
        return if (from == 0) text else out.append(text, from, text.length).toString()
    }

    private fun hideLongLines(text: String): String {
        val out = StringBuilder()
        var start = 0
        while (start <= text.length) {
            val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
            if (end - start > MAX_LINE_CHARS) out.append(hideInLine(text.substring(start, end)))
            else out.append(text, start, end)
            if (end < text.length) out.append('\n')
            start = end + 1
        }
        return out.toString()
    }

    private fun hideInLine(line: String): String {
        // Embedded data first: the code around it stays readable and editable.
        val out = StringBuilder()
        var i = 0
        while (i < line.length) {
            var end = i
            while (end < line.length && isDataChar(line[end])) end++
            if (end - i >= MIN_DATA_RUN) out.append(markerFor(line.substring(i, end)))
            else out.append(line, i, end)
            if (end < line.length) out.append(line[end])
            i = end + 1
        }
        if (out.length <= MAX_LINE_CHARS) return out.toString()
        // A long line of real code (a minified script): keep its beginning.
        var cut = LINE_HEAD_CHARS
        if (Character.isHighSurrogate(line[cut - 1])) cut--
        return line.substring(0, cut) + markerFor(line.substring(cut))
    }

    private fun markerFor(original: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(original.toByteArray())
        val id = digest.take(ID_BYTES).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        hidden[id] = original
        return "$OPEN${id}_${original.length}$CLOSE"
    }

    /** The characters base64 and percent-encoded data are made of. */
    private fun isDataChar(c: Char): Boolean =
        c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '+' || c == '/' || c == '=' ||
            c == '%' || c == '-' || c == '_'

    companion object {
        /** A longer line has its data hidden. */
        const val MAX_LINE_CHARS = EditorFileLimits.MAX_HIGHLIGHT_LINE_CHARS

        /** The most the editor shows of one file. */
        const val MAX_VISIBLE_CHARS = 4_000_000

        const val MIN_DATA_RUN = 1_000
        const val LINE_HEAD_CHARS = 20_000

        private const val ID_BYTES = 8

        // Underscores only: a formatter sees one word and leaves it whole.
        private const val OPEN = "\u00ABCodeC_hidden_"
        private const val CLOSE = "_characters\u00BB"
        private val MARKER = Regex(OPEN + "([0-9a-f]{16})_([0-9]+)" + CLOSE)
        private val ID = Regex("[0-9a-f]{16}")
    }
}
