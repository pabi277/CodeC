package com.codeci.ide

import com.codeci.ide.ui.editor.DiagnosticSpan
import com.codeci.ide.ui.editor.EditorJump
import com.codeci.ide.ui.editor.OutputDiagnosticTarget
import com.codeci.ide.ui.editor.SourceSpan
import com.codeci.ide.ui.editor.SourceTarget
import com.codeci.ide.ui.editor.SourceTargetResolver
import com.codeci.ide.ui.terminal.LogicalLines
import com.codeci.ide.ui.terminal.TapReach
import com.codeci.ide.ui.terminal.TerminalEmulator
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Phase 105.1 — the shapes a tap understands, the file it then opens, and the
 * line it lands on. The rows of the owner's device table are the first tests.
 */
class DiagnosticSpanTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun only(text: String): SourceSpan = DiagnosticSpan.find(text).single()

    // ---- shapes ------------------------------------------------------------

    @Test
    fun `gcc clang and tcc errors name their line and column`() {
        with(only("main.c:3:5: error: expected ';' before 'return'")) {
            assertEquals("main.c", file)
            assertEquals(3, line)
            assertEquals(5, column)
        }
        with(only("src/util.c:12: error: ';' expected")) {
            assertEquals("src/util.c", file)
            assertEquals(12, line)
            assertEquals(0, column)
        }
        assertEquals("a.h", only("In file included from a.h:7,").file)
    }

    @Test
    fun `a python traceback frame names its file and line`() {
        val text = "  File \"/data/user/0/com.codeci.ide/files/CodeC/projects/My App/main.py\", line 14, in <module>"
        with(only(text)) {
            assertEquals("/data/user/0/com.codeci.ide/files/CodeC/projects/My App/main.py", file)
            assertEquals(14, line)
            // The whole `File "…", line 14` is the target.
            assertEquals("File \"$file\", line 14", text.substring(start, end))
        }
    }

    @Test
    fun `grep -n names the file and leaves the matched text alone`() {
        with(only("./src/main.c:3:int x = 4;")) {
            assertEquals("./src/main.c", file)
            assertEquals(3, line)
            assertEquals(0, column)
        }
        assertEquals("Makefile", only("Makefile:4:all: app").file)
    }

    @Test
    fun `times hosts and links are not files`() {
        listOf(
            "12:30:45 build started",
            "Serving on localhost:5000",
            "http://localhost:8080/index.html:3",
            "https://example.com/a.c:12",
            "ratio 16:9",
            "Exit code: 1",
            "main.c: error without a line",
            "10.0.2.15:22"
        ).forEach { assertTrue("$it gave ${DiagnosticSpan.find(it)}", DiagnosticSpan.find(it).isEmpty()) }
    }

    @Test
    fun `an impossible line number is not a location`() {
        assertTrue(DiagnosticSpan.find("main.c:0: x").isEmpty())
        assertTrue(DiagnosticSpan.find("main.c:99999999999: x").isEmpty())
    }

    @Test
    fun `a very long line without a location is scanned quickly`() {
        val blob = "a1".repeat(100_000)
        val started = System.nanoTime()
        assertTrue(DiagnosticSpan.find(blob).isEmpty())
        assertTrue((System.nanoTime() - started) / 1_000_000 < 1_000)
    }

    @Test
    fun `the location under the finger wins and a path with a space is still reachable`() {
        val text = "a.c:1:2: note, see b.c:9:1"
        assertEquals("b.c", DiagnosticSpan.candidates(text, text.indexOf("b.c") + 1, wholeLine = true).first().file)
        assertEquals("a.c", DiagnosticSpan.candidates(text, 0, wholeLine = false).single().file)
        assertTrue(DiagnosticSpan.candidates(text, text.indexOf("note"), wholeLine = false).isEmpty())
        val spaced = "My Project/main.c:3:5: error: x"
        assertTrue(DiagnosticSpan.candidates(spaced, 2, wholeLine = false).any { it.file == "My Project/main.c" })
    }

    // ---- where the caret lands ---------------------------------------------

    @Test
    fun `the caret lands on the exact line and column`() {
        val text = "one\ntwo\nthree\n"
        assertEquals(4, DiagnosticSpan.caretOffset(text, 2, 0))
        assertEquals(6, DiagnosticSpan.caretOffset(text, 2, 3))
        assertEquals("a column past the end stays on its line", 7, DiagnosticSpan.caretOffset(text, 2, 40))
        assertEquals(0, DiagnosticSpan.caretOffset("", 9, 9))
    }

    @Test
    fun `a line past the end is clamped to the last line without a column`() {
        assertEquals(4, DiagnosticSpan.caretOffset("one\ntwo", 50, 3))
    }

    // ---- which file --------------------------------------------------------

    private fun projects(): File = tmp.newFolder("projects").apply {
        File(this, "app/src").mkdirs()
        File(this, "app/src/main.c").writeText("int x;\n")
        File(this, "single.py").writeText("x\n")
    }

    private fun span(file: String, line: Int = 3) = SourceSpan(file, line, 0, 0, 1)

    @Test
    fun `a relative path is looked up where the output came from and nowhere else`() {
        val root = projects()
        val app = File(root, "app")
        assertEquals(
            SourceTarget("app", "src/main.c", 3, 0),
            SourceTargetResolver.resolve(span("src/main.c"), app, root)
        )
        assertEquals(
            SourceTarget("app", "src/main.c", 3, 0),
            SourceTargetResolver.resolve(span("./main.c"), File(app, "src"), root)
        )
        assertNull(SourceTargetResolver.resolve(span("main.c"), app, root))
        assertNull(SourceTargetResolver.resolve(span("src/main.c"), null, root))
    }

    @Test
    fun `a file outside every project opens as a single file`() {
        val root = projects()
        assertEquals(
            SourceTarget(null, "single.py", 3, 0),
            SourceTargetResolver.resolve(span(File(root, "single.py").path), null, root)
        )
    }

    @Test
    fun `missing files folders and files outside the projects open nothing`() {
        val root = projects()
        val app = File(root, "app")
        val outside = tmp.newFile("lib.py")
        listOf("gone.c", "src", "<stdin>", "-", "(standard input)", outside.path, "../../lib.py").forEach {
            assertNull(it, SourceTargetResolver.resolve(span(it), app, root))
        }
    }

    @Test
    fun `the first location with a real file is taken`() {
        val root = projects()
        val target = SourceTargetResolver.resolveFirst(
            listOf(span("gone.c", 1), span("src/main.c", 1)), File(root, "app"), root
        )
        assertEquals("src/main.c", target?.path)
    }

    @Test
    fun `a missing diagnostic file opens nothing but a compiler temp still means the active file`() {
        val app = File(projects(), "app")
        assertFalse(OutputDiagnosticTarget.opensSomething(app, "gone.c"))
        assertTrue(OutputDiagnosticTarget.opensSomething(app, "src/main.c"))
        assertTrue(OutputDiagnosticTarget.opensSomething(app, "source_1234.c"))
    }

    // ---- the terminal's rows -----------------------------------------------

    @Test
    fun `a path the screen cut into two rows is read as one line`() {
        val emu = TerminalEmulator(cols = 20, rows = 6, scrollbackLimit = 50)
        emu.feed("  File \"/x/y/projects/app/main.py\", line 7\r\n\$ ")
        val snap = emu.snapshot()
        val cell = LogicalLines.at(snap, snap.historyBase + snap.scrollbackLines.size + 1, 3)!!
        assertEquals("  File \"/x/y/projects/app/main.py\", line 7", cell.text)
        assertEquals(23, cell.offset)
        val hit = DiagnosticSpan.candidates(cell.text, cell.offset, wholeLine = false).single()
        assertEquals("/x/y/projects/app/main.py", hit.file)
        assertEquals(7, hit.line)
        assertEquals(cell.text, LogicalLines.all(snap).first())
        assertNull(LogicalLines.at(snap, 10_000, 0))
    }

    @Test
    fun `a tap reaches the near rows but never from the prompt`() {
        // 20 px rows, 14 px reach: a tap near the top of row 3 also means row 2.
        assertEquals(listOf(3, 2), TapReach.rows(62f, 20, 14f, rowCount = 10, cursorRow = 8))
        assertEquals(listOf(3, 2, 4), TapReach.rows(69f, 20, 14f, rowCount = 10, cursorRow = 8))
        assertEquals("the prompt's own row", listOf(8), TapReach.rows(161f, 20, 14f, rowCount = 10, cursorRow = 8))
        assertEquals("below the prompt", listOf(9), TapReach.rows(181f, 20, 14f, rowCount = 10, cursorRow = 8))
        assertEquals("the row above the prompt", listOf(7, 6), TapReach.rows(142f, 20, 14f, rowCount = 10, cursorRow = 8))
        assertTrue(TapReach.rows(10f, 0, 14f, 10, 5).isEmpty())
    }

    // ---- the hand-over -----------------------------------------------------

    @Test
    fun `a taken jump is cleared and a newer one is kept`() {
        val first = SourceTarget("app", "a.c", 1, 0)
        val second = SourceTarget("app", "b.c", 2, 0)
        EditorJump.request(first)
        EditorJump.request(second)
        EditorJump.consume(first)
        assertEquals(second, EditorJump.pending.value)
        EditorJump.consume(second)
        assertNull(EditorJump.pending.value)
    }
}
