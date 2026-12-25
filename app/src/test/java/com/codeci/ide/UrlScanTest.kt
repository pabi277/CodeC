package com.codeci.ide

import com.codeci.ide.ui.terminal.LogicalLines
import com.codeci.ide.ui.terminal.TerminalEmulator
import com.codeci.ide.ui.terminal.UrlScan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 105.3 — where a link starts and ends, and what the list shows. */
class UrlScanTest {

    @Test
    fun `links are found in order`() {
        assertEquals(
            listOf("https://codec.dev", "http://localhost:8080/api"),
            UrlScan.inText("Check https://codec.dev and http://localhost:8080/api now")
        )
        assertTrue(UrlScan.inText("ftp://x.y www.example.com nothing").isEmpty())
    }

    @Test
    fun `the punctuation of a sentence is not part of the link`() {
        assertEquals(listOf("https://a.dev/x"), UrlScan.inText("Open https://a.dev/x."))
        assertEquals(listOf("https://a.dev/x"), UrlScan.inText("(see https://a.dev/x)."))
        assertEquals(listOf("https://a.dev/x"), UrlScan.inText("'https://a.dev/x', then"))
        assertEquals(listOf("https://a.dev/x"), UrlScan.inText("[docs](https://a.dev/x)"))
    }

    @Test
    fun `brackets queries and trailing slashes that belong to a link stay`() {
        listOf(
            "https://en.wikipedia.org/wiki/C_(programming_language)",
            "https://a.dev/?q=1&b=%20#top",
            "https://a.dev/path/"
        ).forEach { assertEquals(listOf(it), UrlScan.inText("see $it now")) }
    }

    @Test
    fun `a link shows once at its first place`() {
        assertEquals(
            listOf("https://b.dev", "https://a.dev"),
            UrlScan.unique(listOf("https://b.dev", "https://a.dev x https://b.dev", "https://b.dev."))
        )
    }

    @Test
    fun `the link under the finger is the one that opens`() {
        val text = "https://a.dev, https://b.dev."
        assertEquals("https://a.dev", UrlScan.at(text, 3))
        assertNull("the comma", UrlScan.at(text, text.indexOf(',')))
        assertEquals("https://b.dev", UrlScan.at(text, text.indexOf("b.dev")))
    }

    @Test
    fun `a long link is shortened to read and never when it is used`() {
        val url = "https://example.com/" + "a".repeat(200) + "/end-of-the-link.html"
        val shown = UrlScan.display(url)
        assertEquals(UrlScan.DISPLAY_MAX, shown.length)
        assertTrue(shown.startsWith("https://example.com/") && shown.endsWith("end-of-the-link.html"))
        assertEquals("https://a.dev", UrlScan.display("https://a.dev"))
        assertEquals(listOf(url), UrlScan.inText(url))
    }

    @Test
    fun `a long cat of links is found whole across rows and in the history`() {
        val emu = TerminalEmulator(cols = 24, rows = 5, scrollbackLimit = 500)
        val urls = (1..40).map { "https://example.com/some/long/path/number/$it?x=$it" }
        urls.forEach { emu.feed("$it\r\n") }
        assertEquals(urls, UrlScan.unique(LogicalLines.all(emu.snapshot())))
    }
}
