package com.codeci.ide

import com.codeci.ide.ui.editor.EditorFileLimits
import com.codeci.ide.ui.editor.HiddenText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** #123: a file too long to draw opens shortened, and is always written back complete. */
class HiddenTextTest {

    private val hidden = HiddenText()

    private fun data(n: Int, seed: Char = 'A') = seed + "aB3+/".repeat(n / 5 + 1).take(n - 1)

    private fun report(images: Int, size: Int) = buildString {
        append("<html>\n<h1>রিপোর্ট 😀</h1>\n")
        repeat(images) { append("<img alt=\"$it\" src=\"data:image/png;base64,${data(size, 'A' + it % 26)}\">") }
        append("\n</html>\n")
    }

    @Test
    fun `an ordinary file is untouched`() {
        val text = "int main() {}\n"
        assertSame(text, hidden.hide(text))
        assertSame(text, hidden.restore(text))
        val manyLines = "int a = 1;\n".repeat(200_000)
        assertSame(manyLines, hidden.hide(manyLines))
    }

    @Test
    fun `a report with inline images becomes small, coloured and readable, and comes back whole`() {
        val page = report(images = 8, size = 1_500_000)
        val shown = hidden.hide(page)
        assertTrue("shown ${shown.length}", shown.length < 2_000)
        assertFalse(EditorFileLimits.tooHeavyToHighlight(shown))
        assertTrue(shown.contains("<img alt=\"7\" src=\"data:image/png;base64,"))
        assertEquals(page, hidden.restore(shown))
    }

    @Test
    fun `edits around the hidden data are kept`() {
        val page = report(2, 400_000)
        val edited = hidden.hide(page).replace("<h1>", "<h2>").replace("alt=\"0\"", "alt=\"first\"")
        assertEquals(page.replace("<h1>", "<h2>").replace("alt=\"0\"", "alt=\"first\""), hidden.restore(edited))
    }

    @Test
    fun `a long line of real code keeps its beginning`() {
        val script = "function f(a){return a*2};".repeat(20_000) + "\nend"
        val shown = hidden.hide(script)
        assertTrue(shown.startsWith("function f(a)") && shown.endsWith("\nend"))
        assertTrue(shown.length < 30_000)
        assertEquals(script, hidden.restore(shown))
        val emoji = "x" + "😀".repeat(60_000)
        assertEquals(emoji, hidden.restore(hidden.hide(emoji)))
    }

    @Test
    fun `a file with too many lines shows its beginning, even with hidden data in the rest`() {
        val csv = "10,20,\"a b\"\n".repeat(500_000) + report(1, 90_000) + "last,line"
        val shown = hidden.hide(csv)
        assertTrue(shown.length <= HiddenText.MAX_VISIBLE_CHARS + 100)
        assertEquals(csv, hidden.restore(shown))
        assertEquals("new\n$csv", hidden.restore("new\n$shown"))
    }

    @Test
    fun `a deleted or repeated marker is an edit, a changed one stops the save`() {
        val page = report(2, 400_000)
        val shown = hidden.hide(page)
        val marker = Regex("\u00ABCodeC_hidden_[0-9a-f]+_[0-9]+_characters\u00BB").find(shown)!!.value
        assertEquals(page.replace(data(400_000, 'A'), ""), hidden.restore(shown.replace(marker, "")))
        assertEquals(hidden.restore(shown)!!.length + 400_000, hidden.restore(shown + marker)!!.length)
        for (at in listOf(3, 13, 20, 33, marker.length - 5)) {
            assertNull("typed at $at", hidden.restore(shown.replace(marker, marker.take(at) + "x" + marker.drop(at))))
        }
        assertNull(hidden.restore(shown.replace(marker, marker.dropLast(1))))
        assertNull(hidden.restore(shown.replace(marker, marker.drop(1))))
        assertNull("a marker from nowhere", HiddenText().restore(shown))
    }

    @Test
    fun `many images do not make saving slow`() {
        val page = report(images = 400, size = 5_000)
        val shown = hidden.hide(page)
        val start = System.nanoTime()
        assertEquals(page, hidden.restore(shown))
        assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
    }

    @Test
    fun `reading the same file again gives the same buffer`() {
        val page = report(3, 100_000)
        assertEquals(hidden.hide(page), hidden.hide(page))
    }
}
