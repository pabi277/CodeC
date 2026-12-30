package com.codeci.ide.ui.gui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 107.2 — a script is a GUI script by its imports, not by its words:
 * comments, strings, file names and look-alike modules never trigger the offer.
 */
class GuiDetectionTest {

    private fun isGui(source: String, name: String? = "main.py") =
        GuiScriptDetector.detect(source, name).isGui

    @Test
    fun `every import form of tkinter is detected`() {
        assertTrue(isGui("import tkinter"))
        assertTrue(isGui("import tkinter as tk"))
        assertTrue(isGui("import tkinter.ttk as ttk"))
        assertTrue(isGui("from tkinter import *"))
        assertTrue(isGui("from tkinter import ttk, messagebox"))
        assertTrue(isGui("from tkinter import (\n    ttk,\n    messagebox,\n)"))
        assertTrue(isGui("import os, tkinter, sys"))
        assertTrue(isGui("import os,tkinter"))
        assertTrue(isGui("  import tkinter\n  root = tkinter.Tk()"))
        assertTrue(isGui("if True:\n    import tkinter"))
    }

    @Test
    fun `every import form of turtle is detected`() {
        assertTrue(isGui("import turtle"))
        assertTrue(isGui("from turtle import Turtle, Screen"))
        assertTrue(isGui("import turtle as t"))
        val both = GuiScriptDetector.detect("import tkinter\nimport turtle")
        assertEquals(listOf("tkinter", "turtle"), both.names)
    }

    @Test
    fun `comments and strings are not imports`() {
        assertFalse(isGui("# import tkinter"))
        assertFalse(isGui("print('import tkinter')"))
        assertFalse(isGui("s = \"\"\"\nimport tkinter\n\"\"\""))
        assertFalse(isGui("# from turtle import *\nprint(1)"))
        assertFalse(isGui("doc = r'''turtle'''\nprint(doc)"))
        assertFalse(isGui("print(\"import turtle\")  # import tkinter"))
    }

    @Test
    fun `look-alike modules and file names are not tkinter`() {
        assertFalse(isGui("import tkinterx"))
        assertFalse(isGui("import mytkinter"))
        assertFalse(isGui("from tkinter_extra import x"))
        assertFalse(isGui("import turtlepy"))
        assertFalse(isGui("import turtles"))
        // A file NAMED turtle.py that defines a module is not a turtle program.
        assertFalse(isGui("def draw():\n    pass", name = "turtle.py"))
        assertTrue(isGui("import turtle", name = "turtle.py"))
    }

    @Test
    fun `a plain script is untouched`() {
        assertFalse(isGui("print('hello')"))
        assertFalse(isGui("import os\nimport sys\nsys.exit(0)"))
        assertFalse(isGui(""))
        assertFalse(isGui("import tkinter_demo"))
    }

    @Test
    fun `a pyw file is GUI by the windowed-python convention`() {
        val d = GuiScriptDetector.detect("print('hi')", "app.PYW")
        assertTrue(d.windowed)
        assertTrue(d.isGui)
        assertEquals(listOf(".pyw"), d.names)
        // …but a .py with that text is not.
        assertFalse(isGui("print('hi')", name = "app.py"))
    }

    @Test
    fun `the scanner yields logical lines with strings blanked`() {
        val lines = PythonSource.logicalLines(
            """
            # comment 'unterminated
            x = "a; import os" + 'b'
            y = (1 +
                 2)
            z = f"{x}"
            import \
                tkinter
            """.trimIndent(),
        )
        assertEquals(
            listOf("x = \"\" + \"\"", "y = (1 + 2)", "z = f\"\"", "import tkinter"),
            lines.map { it.replace(Regex("\\s+"), " ") },
        )
    }

    @Test
    fun `importedRoots reads only the top of a dotted module`() {
        assertEquals(setOf("tkinter"), GuiScriptDetector.importedRoots("import tkinter.ttk as ttk"))
        assertEquals(setOf("os", "tkinter"), GuiScriptDetector.importedRoots("import os, tkinter"))
        assertEquals(setOf("turtle"), GuiScriptDetector.importedRoots("from turtle import Turtle"))
        assertTrue(GuiScriptDetector.importedRoots("importing tkinter").isEmpty())
        assertTrue(GuiScriptDetector.importedRoots("print(1)").isEmpty())
    }
}
