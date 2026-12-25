package com.codeci.ide.ui.editor

import com.codeci.ide.ui.projects.ProjectPathUtils
import java.io.File

/**
 * Phase 105.1 — a `file:line` that a line of output names, and where it sits in
 * that line ([start] inclusive, [end] exclusive). [column] is 0 when the tool
 * printed none.
 */
data class SourceSpan(
    val file: String,
    val line: Int,
    val column: Int,
    val start: Int,
    val end: Int
)

/**
 * Phase 105.1 — finds the source locations a line of output names, so a tap on
 * one can open the editor there. This is the *tap* side only: which lines count
 * as errors, and how the Output panel renders them, stays [OutputLineParser]'s.
 *
 * Three shapes, from the owner's device rows:
 *  - `File "/x/main.py", line 3, in f` — a Python traceback;
 *  - `main.c:3:5: error: …` — gcc, clang and TCC (and Go, Rust, Node, pytest);
 *  - `./src/main.c:3:int x;` — `grep -n` with more than one file.
 *
 * Pure and Android-free. A span is only a *shape*: whether the file exists is
 * [SourceTargetResolver]'s question, so a stray match can never open anything.
 */
object DiagnosticSpan {

    /** Longer lines (minified code, a base64 blob) are cut here, not scanned. */
    const val MAX_SCAN = 4_000

    private val PYTHON = Regex("""File "([^"\r\n]+)", line (\d{1,9})""")

    /**
     * `path:line` or `path:line:col`, where the path has no spaces or brackets.
     * The lookbehind starts a match only at the start of a word, which keeps a
     * long line without any colon linear.
     */
    private val TOKEN = Regex(
        """(?<![^\s:"'`<>|()\[\]\{\},;=])([^\s:"'`<>|()\[\]\{\},;=]+):(\d{1,9})(?::(\d{1,9}))?(?![\w.])"""
    )

    /** The whole head of the line, for a path the token form cannot hold. */
    private val HEAD = Regex("""^\s*([^\s:][^:\r\n]*):(\d{1,9})(?::(\d{1,9}))?(?![\w.])""")

    private val EXTENSION = Regex("""\.[A-Za-z][\w+-]*$""")
    private val EXTENSIONLESS = setOf("Makefile", "makefile", "GNUmakefile", "Dockerfile")

    /** Every location in [text], left to right and never overlapping. */
    fun find(text: String): List<SourceSpan> {
        val scanned = if (text.length > MAX_SCAN) text.substring(0, MAX_SCAN) else text
        // Most lines name no location; every shape below needs a digit.
        if (scanned.none { it in '0'..'9' }) return emptyList()
        val python = PYTHON.findAll(scanned).mapNotNull { spanOf(it, column = null) }.toList()
        val tokens = TOKEN.findAll(scanned)
            .mapNotNull { spanOf(it, column = 3) }
            .filter { looksLikeFile(it.file) }
            .filterNot { token -> python.any { token.start < it.end && it.start < token.end } }
        return (python + tokens).sortedBy { it.start }
    }

    /**
     * What a tap may mean, best guess first: the location under character
     * [offset], then the others on the line when [wholeLine] is true. The last
     * guess is the line's whole head, which is how a path with a space in it
     * (`My Project/main.c:3:5: …`) is still reachable.
     */
    fun candidates(text: String, offset: Int, wholeLine: Boolean): List<SourceSpan> {
        val found = find(text)
        val under = found.filter { offset in it.start until it.end }
        val head = HEAD.find(text.take(MAX_SCAN))
            ?.let { spanOf(it, column = 3) }
            ?.takeIf { looksLikeFile(it.file) && it.file.any { c -> c == ' ' || c in "()[]{},;='" } }
        val ordered = buildList {
            addAll(under)
            if (head != null && (wholeLine || offset in head.start until head.end)) add(head)
            if (wholeLine) addAll(found)
        }
        return ordered.distinct()
    }

    /**
     * The caret offset of [line]:[column] in [text]. A line past the end of the
     * file is clamped to the last one: compilers name the line after the last
     * for "expected '}' at end of input", and a file can shrink after its run.
     */
    fun caretOffset(text: String, line: Int, column: Int): Int {
        var start = 0
        var current = 1
        while (current < line) {
            val newline = text.indexOf('\n', start)
            if (newline < 0) break
            start = newline + 1
            current++
        }
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        // A clamped line keeps no column: that number belonged to another line.
        val into = if (current == line) (column - 1).coerceAtLeast(0) else 0
        return (start + into).coerceAtMost(end)
    }

    private fun spanOf(match: MatchResult, column: Int?): SourceSpan? {
        val file = match.groups[1] ?: return null
        val line = match.groupValues[2].toIntOrNull() ?: return null
        if (line < 1) return null
        return SourceSpan(
            file = file.value,
            line = line,
            column = column?.let { match.groupValues[it].toIntOrNull() } ?: 0,
            // Python's quoted form is tappable from its word "File" on.
            start = if (column == null) match.range.first else file.range.first,
            end = match.range.last + 1
        )
    }

    /** `main.c`, `src/run`, `Makefile` — not `12:30:45`, `localhost:5000` or a URL. */
    private fun looksLikeFile(path: String): Boolean {
        if (path.startsWith("//")) return false
        val name = path.substringAfterLast('/')
        if (name.isEmpty()) return false
        return EXTENSION.containsMatchIn(name) || name in EXTENSIONLESS ||
            ('/' in path && name.any { it.isLetter() })
    }
}

/**
 * Phase 105.1 — a file in the app's projects folder, ready to open at a line.
 * [project] is null for a single file that belongs to no project.
 */
data class SourceTarget(
    val project: String?,
    val path: String,
    val line: Int,
    val column: Int
)

/**
 * Phase 105.1 — turns a [SourceSpan] into a real file, or into nothing.
 *
 * Root-scoped: only files under the projects folder open, so a library frame in
 * a traceback stays inert. Both sides are compared canonically, because Android
 * names the same folder `/data/user/0/…` and `/data/data/…`.
 */
object SourceTargetResolver {

    /** The first of [spans] that names a real file, or null. */
    fun resolveFirst(spans: List<SourceSpan>, cwd: File?, projectsRoot: File): SourceTarget? =
        spans.firstNotNullOfOrNull { resolve(it, cwd, projectsRoot) }

    /**
     * A relative path is looked up in [cwd] — the directory the output came
     * from — and nowhere else: opening a same-named file from another folder
     * would be worse than opening none.
     */
    fun resolve(span: SourceSpan, cwd: File?, projectsRoot: File): SourceTarget? {
        if (span.line < 1 || isPseudoFile(span.file)) return null
        val candidate = when {
            span.file.startsWith('/') -> File(span.file)
            cwd != null -> File(cwd, span.file)
            else -> return null
        }
        val file = runCatching { candidate.canonicalFile }.getOrNull()?.takeIf { it.isFile } ?: return null
        val inside = ProjectPathUtils.relativePath(projectsRoot, file)?.takeIf { it.isNotEmpty() } ?: return null
        val project = inside.substringBefore('/', missingDelimiterValue = "").ifEmpty { null }
        val path = if (project == null) inside else inside.substring(project.length + 1)
        return SourceTarget(project, path, span.line, span.column)
    }

    /** `<stdin>`, `<string>`, `-`, grep's `(standard input)`: no file to open. */
    private fun isPseudoFile(name: String): Boolean =
        name.isBlank() || name == "-" ||
            (name.startsWith('<') && name.endsWith('>')) ||
            (name.startsWith('(') && name.endsWith(')'))
}
