package com.codeci.ide.ui.editor

import java.io.File

/**
 * What the editor can hold without running out of memory, and the one way a
 * file is read into it.
 *
 * Crash #123 (2026-12-23): a shared ZIP held a `report.html` with its
 * screenshots inlined as base64, megabytes of text on single lines. The syntax
 * analyser copies every line several times and the renderer needs four bytes
 * per character of a drawn line, so the app's 256 MB heap ran out.
 *
 * Pure Kotlin and `java.io` only: host-tested.
 */
object EditorFileLimits {

    /** Larger files are not opened. The buffer lives in several copies at once. */
    const val MAX_FILE_BYTES = 4L * 1024L * 1024L

    /** A longer line cannot be laid out and drawn safely, whatever the file size. */
    const val MAX_LINE_CHARS = 1_000_000

    /** Above either of these a file opens as plain text, without colours. */
    const val MAX_HIGHLIGHT_CHARS = 1_000_000
    const val MAX_HIGHLIGHT_LINE_CHARS = 50_000

    /** The same sample size git uses to call a file binary. */
    const val BINARY_SAMPLE_BYTES = 8_000

    /** True when colouring [text] would cost too much memory. Cheap for normal files. */
    fun tooHeavyToHighlight(text: String): Boolean =
        text.length > MAX_HIGHLIGHT_CHARS || hasLineLongerThan(text, MAX_HIGHLIGHT_LINE_CHARS)

    fun hasLineLongerThan(text: String, limit: Int): Boolean {
        if (text.length <= limit) return false
        var start = 0
        while (true) {
            val end = text.indexOf('\n', start)
            if (end < 0) return text.length - start > limit
            if (end - start > limit) return true
            start = end + 1
        }
    }

    fun looksBinary(bytes: ByteArray): Boolean {
        for (i in 0 until minOf(bytes.size, BINARY_SAMPLE_BYTES)) {
            if (bytes[i] == 0.toByte()) return true
        }
        return false
    }
}

/** The answer to "can the editor show this file?". */
sealed interface EditorFileRead {
    data class Text(val text: String) : EditorFileRead

    /** Too many bytes, or a line too long to draw. */
    data object TooLarge : EditorFileRead

    /** An image, a compiled program, an archive: editing it as text would damage it. */
    data object NotText : EditorFileRead

    data object Unreadable : EditorFileRead
}

object EditorFileReader {

    fun read(file: File): EditorFileRead {
        if (!file.isFile || !file.canRead()) return EditorFileRead.Unreadable
        // The size comes first: a file over the limit is never loaded at all.
        val tooLarge = file.length() > EditorFileLimits.MAX_FILE_BYTES
        return try {
            when {
                EditorFileLimits.looksBinary(sample(file)) -> EditorFileRead.NotText
                tooLarge -> EditorFileRead.TooLarge
                else -> {
                    val text = file.readText()
                    if (EditorFileLimits.hasLineLongerThan(text, EditorFileLimits.MAX_LINE_CHARS)) {
                        EditorFileRead.TooLarge
                    } else {
                        EditorFileRead.Text(text)
                    }
                }
            }
        } catch (e: Exception) {
            EditorFileRead.Unreadable
        }
    }

    /** For reloads of a file that is already open: its text, or null when it no longer fits. */
    fun readTextOrNull(file: File): String? = (read(file) as? EditorFileRead.Text)?.text

    private fun sample(file: File): ByteArray = file.inputStream().use { input ->
        val buffer = ByteArray(EditorFileLimits.BINARY_SAMPLE_BYTES)
        var filled = 0
        while (filled < buffer.size) {
            val n = input.read(buffer, filled, buffer.size - filled)
            if (n < 0) break
            filled += n
        }
        buffer.copyOf(filled)
    }
}
