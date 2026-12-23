package com.codeci.ide

import com.codeci.ide.ui.terminal.SelectionLook
import com.codeci.ide.ui.theme.Contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 103.1 — a selection has to be visible on every bundled terminal theme. */
class SelectionLookTest {

    private data class Theme(val name: String, val fg: Int, val bg: Int)

    // Values of the bundled themes (EditorThemes.kt).
    private val themes = listOf(
        Theme("Classic Dark", 0xE5E5E5, 0x121212),
        Theme("Dracula", 0xF8F8F2, 0x282A36),
        Theme("Monokai", 0xF8F8F2, 0x272822),
        Theme("GitHub Dark", 0xE1E4E8, 0x24292E),
    )

    private fun drawn(cellBg: Int, t: Theme): Int {
        val band = SelectionLook.band(cellBg, t.fg, t.bg)
        return Contrast.composite(band.rgb, cellBg, band.alpha)
    }

    @Test
    fun `the theme list matches the source`() {
        val source = RepoFiles.mainSource("app/src/main/java/com/codeci/ide/ui/theme/EditorThemes.kt").readText()
        val found = Regex("backgroundRgb = 0x([0-9A-F]{6}),\\s*foregroundRgb = 0x([0-9A-F]{6})")
            .findAll(source).map { it.groupValues[2].toInt(16) to it.groupValues[1].toInt(16) }.toSet()
        assertEquals(themes.map { it.fg to it.bg }.toSet(), found)
    }

    @Test
    fun `the band shows on the plain grid of every theme`() {
        for (t in themes) {
            assertTrue(t.name, Contrast.ratio(drawn(t.bg, t), t.bg) >= SelectionLook.MIN_BAND_CONTRAST)
        }
    }

    @Test
    fun `selected text stays readable`() {
        for (t in themes) {
            assertTrue(t.name, Contrast.ratio(t.fg, drawn(t.bg, t)) >= Contrast.AA_TEXT)
        }
    }

    @Test
    fun `the band shows on inverse and coloured cells too`() {
        for (t in themes) {
            for (cell in listOf(t.fg, 0xFFFFFF, 0x000000, 0xCD0000, 0x00CD00, 0xCDCD00, 0x0000EE)) {
                assertTrue(
                    "${t.name} on ${cell.toString(16)}",
                    Contrast.ratio(drawn(cell, t), cell) >= SelectionLook.MIN_BAND_CONTRAST,
                )
            }
        }
    }
}
