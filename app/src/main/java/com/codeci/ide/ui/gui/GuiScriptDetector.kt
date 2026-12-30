package com.codeci.ide.ui.gui

/**
 * Phase 107.2 — does this script want a window?
 *
 * Pydroid's behaviour, re-implemented clean-room from its visible behaviour
 * (the research dossier, §5): a Python script that imports `tkinter` or
 * `turtle` is offered GUI mode; everything else runs in the terminal as
 * before. Detection reads **import statements**, never string accidents:
 * a comment `# import tkinter` and a line `print("import turtle")` are not
 * imports, a file merely NAMED `turtle.py` is not a turtle program, and
 * `import tkinterx` is not tkinter.
 *
 * The scanner below is a small Python tokenizer (comments, string prefixes,
 * triple quotes, escapes, line continuations, bracket continuation) — not
 * a parser. It cannot see `__import__("tkinter")`, because that name sits in
 * a string; that is recorded as a limitation, not hidden.
 */
data class GuiDetection(
    val tkinter: Boolean = false,
    val turtle: Boolean = false,
    /** A `.pyw` file: the windowed-Python convention, GUI by name. */
    val windowed: Boolean = false,
) {
    val isGui: Boolean get() = tkinter || turtle || windowed

    /** The module names to show the user ("tkinter, turtle"). */
    val names: List<String>
        get() = buildList {
            if (tkinter) add("tkinter")
            if (turtle) add("turtle")
            if (windowed) add(".pyw")
        }
}

object GuiScriptDetector {

    private val importRegex = Regex("""^\s*import\s+([A-Za-z_][\w.]*(\s*,\s*[A-Za-z_][\w.]*)*)(\s+as\s+[\w.]+)?\s*$""")
    private val fromRegex = Regex("""^\s*from\s+([A-Za-z_][\w.]*)\s+import\b""")

    fun detect(source: String, fileName: String? = null): GuiDetection {
        var tkinter = false
        var turtle = false
        for (line in PythonSource.logicalLines(source)) {
            val root = importedRoots(line)
            if ("tkinter" in root) tkinter = true
            if ("turtle" in root) turtle = true
        }
        val windowed = fileName?.lowercase()?.endsWith(".pyw") == true
        return GuiDetection(tkinter, turtle, windowed)
    }

    /** The top-level module names an import statement names — empty for any other line. */
    fun importedRoots(logicalLine: String): Set<String> {
        importRegex.matchEntire(logicalLine)?.let { m ->
            return m.groupValues[1].split(',').mapTo(mutableSetOf()) { module ->
                module.trim().substringBefore('.')
            }
        }
        fromRegex.find(logicalLine)?.let { m ->
            return setOf(m.groupValues[1].substringBefore('.'))
        }
        return emptySet()
    }
}

/**
 * Enough Python to tell code from comment and string. Yields logical lines
 * with every comment and string literal replaced by spaces (strings keep a
 * `""` placeholder so two tokens never fuse).
 */
object PythonSource {

    fun logicalLines(source: String): List<String> {
        val out = ArrayList<String>()
        val line = StringBuilder()
        var depth = 0
        var i = 0
        val n = source.length
        fun endLine() {
            val text = line.toString().trim()
            if (text.isNotEmpty()) out += text
            line.setLength(0)
        }
        while (i < n) {
            val c = source[i]
            when {
                c == '#' -> {
                    while (i < n && source[i] != '\n') i++
                }
                c == '\\' && i + 1 < n && source[i + 1] == '\n' -> {
                    i += 2 // explicit line continuation
                }
                c == '\\' && i + 2 < n && source[i + 1] == '\r' && source[i + 2] == '\n' -> {
                    i += 3
                }
                c == '\'' || c == '"' -> {
                    val triple = i + 2 < n && source[i + 1] == c && source[i + 2] == c
                    val quote = if (triple) "$c$c$c" else c.toString()
                    i += quote.length
                    while (i < n) {
                        if (source[i] == '\\' && i + 1 < n) {
                            i += 2
                            continue
                        }
                        if (source.regionMatches(i, quote, 0, quote.length)) {
                            i += quote.length
                            break
                        }
                        i++
                    }
                    line.append("\"\"")
                }
                c == '(' || c == '[' || c == '{' -> {
                    depth++
                    line.append(c)
                    i++
                }
                c == ')' || c == ']' || c == '}' -> {
                    if (depth > 0) depth--
                    line.append(c)
                    i++
                }
                c == '\n' -> {
                    if (depth == 0) endLine() else line.append(' ')
                    i++
                }
                else -> {
                    line.append(c)
                    i++
                }
            }
        }
        endLine()
        return out
    }
}
