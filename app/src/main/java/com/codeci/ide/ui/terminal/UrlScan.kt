package com.codeci.ide.ui.terminal

/**
 * Phase 105.3 — the web links in terminal output. The one place that decides
 * where a link starts and ends: a tap on a link, the Output panel and the
 * "Select URL" list all ask here, so they can never disagree.
 *
 * Pure and Android-free. Nothing here fetches anything.
 */
object UrlScan {

    /** Longest link text a list row shows; the copied link is always whole. */
    const val DISPLAY_MAX = 90

    private val URL = Regex("""https?://[^\s<>"]+""")

    /** The sentence's punctuation, not the link's. */
    private const val TRAILING = ".,;:!?'`*"
    private val BRACKETS = mapOf(')' to '(', ']' to '[', '}' to '{')

    /** The link under character [offset] of [text], or null. */
    fun at(text: String, offset: Int): String? =
        URL.findAll(text)
            .map { it.range.first to trimmed(it.value) }
            .firstOrNull { (start, url) -> offset in start until start + url.length }
            ?.second

    /** Every link in [text], in order, repeats included. */
    fun inText(text: String): List<String> =
        URL.findAll(text).map { trimmed(it.value) }.toList()

    /** Every link in [lines] once, in the order it was first seen. */
    fun unique(lines: List<String>): List<String> =
        lines.flatMapTo(LinkedHashSet()) { inText(it) }.toList()

    /** [url] for a list row: the start and the end, which tell links apart. */
    fun display(url: String): String =
        if (url.length <= DISPLAY_MAX) url
        else url.take(DISPLAY_MAX - TAIL - 1) + "…" + url.takeLast(TAIL)

    /**
     * A link in prose ends before the sentence's punctuation. A closing bracket
     * goes only when it was opened outside the link, so `/wiki/C_(language)`
     * stays whole while `(see https://x.dev)` loses its bracket.
     */
    private fun trimmed(raw: String): String {
        var end = raw.length
        while (end > 0) {
            val last = raw[end - 1]
            val opener = BRACKETS[last]
            val drop = if (opener == null) {
                last in TRAILING
            } else {
                val body = raw.substring(0, end)
                body.count { it == last } > body.count { it == opener }
            }
            if (!drop) break
            end--
        }
        return raw.substring(0, end)
    }

    private const val TAIL = 24
}
