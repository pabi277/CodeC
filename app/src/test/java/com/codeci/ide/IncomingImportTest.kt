package com.codeci.ide

import com.codeci.ide.ui.projects.IncomingImportBridge
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #121 — "Open with CodeC" on an empty ZIP closed the app. A bad file must
 * fail without an empty project left in the hub, and nothing may escape the bridge.
 */
class IncomingImportTest {

    private val root: File = File.createTempFile("incoming", "").let {
        it.delete()
        File(it.path)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, text) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun projects() = root.listFiles()?.map { it.name }?.sorted().orEmpty()

    private fun failure(block: () -> Unit): Throwable? = runCatching(block).exceptionOrNull()

    @Test
    fun `an empty zip fails and leaves no project`() {
        val e = failure { IncomingImportBridge.importZipFrom(root, "demo.zip") { ByteArrayInputStream(zip()) } }
        assertTrue("got $e", e is Exception)
        assertEquals(emptyList<String>(), projects())
    }

    // Crash #123: a PagePulse report has its screenshots inlined on one huge line.
    @Test
    fun `a report with megabytes on one line opens on the report`() {
        val heavy = "<img src=" + "A".repeat(3_000_000)
        val bytes = zip("findings.json" to "{}", "report.html" to heavy, "w360.png" to "\u0000")
        val import = IncomingImportBridge.importZipFrom(root, "r.zip") { ByteArrayInputStream(bytes) }
        assertEquals("report.html", import?.fileName)
    }

    @Test
    fun `a zip with nothing to edit still opens its project`() {
        val bytes = zip("w360.png" to "\u0000")
        val import = IncomingImportBridge.importZipFrom(root, "pics.zip") { ByteArrayInputStream(bytes) }
        assertEquals("pics", import?.projectName)
        assertEquals("", import?.fileName)
    }

    @Test
    fun `a file that is not a zip fails and leaves no project`() {
        val e = failure {
            IncomingImportBridge.importZipFrom(root, "demo.zip") { ByteArrayInputStream("not a zip".toByteArray()) }
        }
        assertTrue("got $e", e is Exception)
        assertEquals(emptyList<String>(), projects())
    }

    @Test
    fun `a zip with an unsafe path leaves no half-made project`() {
        val bytes = zip("ok.c" to "int main(){}", "../evil.c" to "x")
        assertTrue(failure { IncomingImportBridge.importZipFrom(root, "demo.zip") { ByteArrayInputStream(bytes) } } != null)
        assertEquals(emptyList<String>(), projects())
    }

    @Test
    fun `a good zip opens on its main file`() {
        val imported = IncomingImportBridge.importZipFrom(root, "demo.zip") {
            ByteArrayInputStream(zip("main.c" to "int main(){}", "a.bin" to "x"))
        }
        assertEquals("demo", imported?.projectName)
        assertEquals("main.c", imported?.fileName)
        assertEquals("int main(){}", File(root, "demo/main.c").readText())
    }

    @Test
    fun `a failed import does not touch a project of the same name`() {
        File(root, "demo").mkdirs()
        File(root, "demo/keep.c").writeText("mine")
        failure { IncomingImportBridge.importZipFrom(root, "demo.zip") { ByteArrayInputStream(zip()) } }
        assertEquals(listOf("demo"), projects())
        assertEquals("mine", File(root, "demo/keep.c").readText())
    }

    @Test
    fun `a source that cannot be opened makes no project`() {
        assertNull(IncomingImportBridge.importFileFrom(root, "a.c", null) { null })
        assertNull(IncomingImportBridge.importZipFrom(root, "a.zip") { null })
        assertEquals(emptyList<String>(), projects())
    }

    @Test
    fun `a source that breaks while reading makes no project`() {
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("gone")
        }
        assertTrue(failure { IncomingImportBridge.importFileFrom(root, "a.c", null) { broken } } is IOException)
        assertEquals(emptyList<String>(), projects())
    }

    @Test
    fun `a shared file becomes a project with that file`() {
        val imported = IncomingImportBridge.importFileFrom(root, "hello.c", "text/x-c") {
            ByteArrayInputStream("hi".toByteArray())
        }
        assertEquals("hello.c", imported?.fileName)
        assertEquals("hi", File(root, "hello/hello.c").readText())
    }

    @Test
    fun `the android entry points let nothing escape`() {
        val source = RepoFiles.mainSource(
            "app/src/main/java/com/codeci/ide/ui/projects/IncomingImportBridge.kt"
        ).readText()
        assertTrue(source.contains("fun importFile(context: Context, uri: Uri, mimeType: String?): IncomingImport? = guarded(uri) {"))
        assertTrue(source.contains("fun importZip(context: Context, uri: Uri): IncomingImport? = guarded(uri) {"))
    }
}
