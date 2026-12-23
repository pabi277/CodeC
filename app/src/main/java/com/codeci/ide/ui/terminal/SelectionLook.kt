package com.codeci.ide.ui.terminal

import com.codeci.ide.ui.theme.Contrast

/**
 * Phase 103.1 — the colour of the selection band, derived from the theme.
 *
 * The themes' stored `selection` colours are dark and translucent, and three of
 * the four are nearly invisible on their own background (about 1.1:1 on Dracula,
 * Monokai and GitHub Dark). A selection nobody can see reads as "copy does not
 * work", so the band is made from the theme's text colour instead: whatever is
 * readable as text is visible as a band.
 *
 * Pure: the search lives here and `SelectionLookTest` proves it on every theme.
 */
object SelectionLook {

    /** Minimum contrast of the band against the cells it is drawn on. */
    const val MIN_BAND_CONTRAST = 1.5

    /** Tried in order; the first that clears [MIN_BAND_CONTRAST] wins. */
    private val ALPHAS = floatArrayOf(0.20f, 0.26f, 0.32f, 0.40f, 0.50f)

    /** A band colour (opaque rgb) and the alpha to draw it at. */
    data class Band(val rgb: Int, val alpha: Float)

    /**
     * The band for cells whose background is [cellBg], in a theme with text
     * colour [fg] on background [bg]. A light cell (inverse video, a coloured
     * status bar) takes the band from the theme's background instead, because
     * light on light would not show.
     */
    fun band(cellBg: Int, fg: Int, bg: Int): Band {
        val rgb = if (Contrast.ratio(fg, cellBg) >= Contrast.ratio(bg, cellBg)) fg else bg
        val alpha = ALPHAS.firstOrNull {
            Contrast.ratio(Contrast.composite(rgb, cellBg, it), cellBg) >= MIN_BAND_CONTRAST
        } ?: ALPHAS.last()
        return Band(rgb, alpha)
    }
}
