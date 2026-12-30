package com.codeci.ide.ui.gui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 107.1 / 107.3 — the fit rule and the finger→pixel mapping, pinned
 * against the numbers a phone actually has.
 */
class PointerMappingTest {

    // ------------------------------------------------------------ DisplayScale

    @Test
    fun `integer steps are preferred when they keep at least 85 percent of the fit`() {
        assertEquals(2f, DisplayScale.scaleFor(2.0f), 0.0001f)
        assertEquals(2f, DisplayScale.scaleFor(2.1f), 0.0001f)   // 2/2.1 = 95 % → integer
        assertEquals(1f, DisplayScale.scaleFor(1.0f), 0.0001f)
        assertEquals(3f, DisplayScale.scaleFor(3.0f), 0.0001f)
    }

    @Test
    fun `a fractional fit fills the view when the integer step would waste too much`() {
        assertEquals(1.5f, DisplayScale.scaleFor(1.5f), 0.0001f)   // 1/1.5 = 67 % → fractional
        assertEquals(1.9f, DisplayScale.scaleFor(1.9f), 0.0001f)   // 1/1.9 = 53 % → fractional
        assertEquals(0.75f, DisplayScale.scaleFor(0.75f), 0.0001f) // smaller than the view: no step below 1
        assertEquals(1f, DisplayScale.scaleFor(Float.NaN), 0f)
    }

    @Test
    fun `the integer preference can be switched off`() {
        assertEquals(1.5f, DisplayScale.scaleFor(1.5f, preferInteger = false), 0.0001f)
        assertEquals(2.5f, DisplayScale.scaleFor(2.5f, preferInteger = false), 0.0001f)
    }

    @Test
    fun `a 720x1333 framebuffer fits a 1080x2000 view fractionally and is centred`() {
        val fit = DisplayScale.fit(Viewport(1080, 2000, 720, 1333))
        assertEquals(1.5f, fit.scale, 0.0001f)
        assertFalse(fit.integerStep)
        assertEquals(0f, fit.offsetX, 0.01f)
        assertEquals(1080f, fit.contentWidth, 0.01f)
        assertEquals(1999.5f, fit.contentHeight, 0.01f)
        assertEquals(0.25f, fit.offsetY, 0.01f)
    }

    @Test
    fun `a framebuffer that fits twice fills the view at 2x`() {
        val fit = DisplayScale.fit(Viewport(1440, 2560, 720, 1280))
        assertEquals(2f, fit.scale, 0.0001f)
        assertTrue(fit.integerStep)
        assertEquals(1440f, fit.contentWidth, 0.01f)
        assertEquals(2560f, fit.contentHeight, 0.01f)
        assertEquals(0f, fit.offsetX, 0.01f)
        assertEquals(0f, fit.offsetY, 0.01f)
    }

    @Test
    fun `an integer fit narrower than the view letterboxes sideways`() {
        // 1440/600 = 2.4, 2560/1280 = 2.0 → the smaller fit is 2.0 and the step keeps all of it.
        val fit = DisplayScale.fit(Viewport(1440, 2560, 600, 1280))
        assertEquals(2f, fit.scale, 0.0001f)
        assertTrue(fit.integerStep)
        assertEquals(120f, fit.offsetX, 0.01f)
        assertEquals(0f, fit.offsetY, 0.01f)
    }

    @Test
    fun `a 2x fit in both dimensions centres on both axes`() {
        val fit = DisplayScale.fit(Viewport(1440, 2560, 600, 1200))
        assertEquals(2f, fit.scale, 0.0001f)
        assertEquals(120f, fit.offsetX, 0.01f)
        assertEquals(80f, fit.offsetY, 0.01f)
    }

    @Test
    fun `a portrait view of a landscape framebuffer letterboxes top and bottom`() {
        val fit = DisplayScale.fit(Viewport(1080, 2000, 1024, 768), preferInteger = false)
        assertEquals(1080f / 1024, fit.scale, 0.0001f)
        assertEquals(0f, fit.offsetX, 0.01f)
        assertEquals((2000 - 768 * (1080f / 1024)) / 2, fit.offsetY, 0.01f)
    }

    @Test
    fun `rotation recomputes the transform from the new view size`() {
        val portrait = DisplayScale.fit(Viewport(1080, 2000, 720, 1333))
        val landscape = DisplayScale.fit(Viewport(2000, 1080, 720, 1333))
        assertEquals(1.5f, portrait.scale, 0.0001f)
        // Landscape: the height is the constraint — 1080/1333 = 0.81.
        assertEquals(1080f / 1333, landscape.scale, 0.0001f)
        assertFalse(portrait.offsetY == landscape.offsetY)
        // And the mapping of the same finger point differs, as it must.
        assertNotNull(PointerMapping.toFramebuffer(portrait, 540f, 1000f))
        val x = PointerMapping.toFramebuffer(landscape, 1000f, 540f)!!.x
        assertTrue("centre lands near the middle column: $x", kotlin.math.abs(x - 360) <= 1)
    }

    @Test
    fun `1_1 is exactly framebuffer pixels`() {
        val fit = DisplayScale.oneToOne(Viewport(1080, 2000, 720, 1333))
        assertEquals(1f, fit.scale, 0f)
        assertEquals(180f, fit.offsetX, 0f)
        assertEquals(333.5f, fit.offsetY, 0f)
    }

    @Test
    fun `an unmeasured view yields a harmless identity fit`() {
        val fit = DisplayScale.fit(Viewport(0, 0, 720, 1333))
        assertEquals(1f, fit.scale, 0f)
        assertEquals(0f, fit.offsetX, 0f)
    }

    // ---------------------------------------------------------- PointerMapping

    @Test
    fun `a tap maps to the pixel under it at integer scale`() {
        val fit = DisplayFit(4, 2, scale = 2f, offsetX = 10f, offsetY = 20f, integerStep = true)
        assertEquals(IntPoint(0, 0), PointerMapping.toFramebuffer(fit, 10f, 20f))
        assertEquals(IntPoint(0, 0), PointerMapping.toFramebuffer(fit, 11.9f, 21.9f))
        assertEquals(IntPoint(1, 0), PointerMapping.toFramebuffer(fit, 12f, 20f))
        assertEquals(IntPoint(3, 1), PointerMapping.toFramebuffer(fit, 17.9f, 23.9f))
        assertNull(PointerMapping.toFramebuffer(fit, 18f, 24f))
    }

    @Test
    fun `a tap maps to the pixel under it at fractional scale`() {
        val fit = DisplayFit(720, 1333, scale = 1.5f, offsetX = 0f, offsetY = 0.25f, integerStep = false)
        assertEquals(IntPoint(0, 0), PointerMapping.toFramebuffer(fit, 0f, 0.25f))
        assertEquals(IntPoint(0, 0), PointerMapping.toFramebuffer(fit, 1.49f, 1.74f))
        assertEquals(IntPoint(1, 0), PointerMapping.toFramebuffer(fit, 1.5f, 1.0f))
        assertEquals(IntPoint(360, 666), PointerMapping.toFramebuffer(fit, 540f, 1000f))
        assertEquals(IntPoint(719, 1332), PointerMapping.toFramebuffer(fit, 1079.9f, 1999.7f))
    }

    @Test
    fun `a letterbox bar is not the window`() {
        val fit = DisplayScale.fit(Viewport(1080, 2000, 1024, 768), preferInteger = false)
        assertNull(PointerMapping.toFramebuffer(fit, 540f, 10f))
        assertNull(PointerMapping.toFramebuffer(fit, 540f, 1990f))
        assertNotNull(PointerMapping.toFramebuffer(fit, 540f, 1000f))
        assertNull(PointerMapping.toFramebuffer(fit, -1f, 1000f))
    }

    @Test
    fun `a drag leaving the window stays on its edge`() {
        val fit = DisplayFit(4, 2, scale = 2f, offsetX = 10f, offsetY = 20f, integerStep = true)
        assertEquals(IntPoint(0, 0), PointerMapping.clampToFramebuffer(fit, -50f, -50f))
        assertEquals(IntPoint(3, 1), PointerMapping.clampToFramebuffer(fit, 900f, 900f))
        assertEquals(IntPoint(2, 1), PointerMapping.clampToFramebuffer(fit, 15f, 900f))
    }

    @Test
    fun `only the first finger drives the pointer`() {
        val tracker = PointerTracker()
        assertTrue(tracker.begin(1L))
        assertFalse(tracker.begin(2L))
        assertFalse(tracker.begin(3L))
        assertTrue(tracker.isActive(1L))
        assertFalse(tracker.isActive(2L))
        assertFalse(tracker.end(2L))
        assertTrue(tracker.hasActive)
        assertTrue(tracker.end(1L))
        assertFalse(tracker.hasActive)
        // After the active finger lifts, the next one can take over.
        assertTrue(tracker.begin(2L))
        tracker.reset()
        assertFalse(tracker.hasActive)
    }

    @Test
    fun `a hold becomes the right button, a tap the left`() {
        assertEquals(PointerButtons.LEFT, PointerButtons.forLongPress(false))
        assertEquals(PointerButtons.RIGHT, PointerButtons.forLongPress(true))
        assertEquals(4, PointerButtons.RIGHT)
        assertEquals(2, PointerButtons.MIDDLE)
    }
}
