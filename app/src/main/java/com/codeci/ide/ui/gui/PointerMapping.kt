package com.codeci.ide.ui.gui

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Phase 107.1 / 107.3 — the display's geometry: how a framebuffer of
 * `fbWidth x fbHeight` pixels is laid into a view of `viewWidth x viewHeight`
 * pixels, and how a finger's view coordinates become framebuffer pixels.
 *
 * Pure arithmetic; the Compose surface only feeds it numbers. Two laws live
 * here and are pinned by `DisplayScaleTest` / `PointerMappingTest`:
 *
 * - **Integer steps when the display allows** (PART_107_3): a framebuffer
 *   that fits a whole number of times is drawn at 1x, 2x, 3x — crisp Tk
 *   text — as long as the integer step still covers
 *   [DisplayScale.MIN_INTEGER_COVERAGE] of the view's smaller fit; otherwise
 *   the framebuffer is scaled fractionally to fill one dimension (letterbox
 *   bars on the other). A framebuffer LARGER than the view always scales
 *   down fractionally — there is no integer step below one.
 * - **Touch → pixel is the exact inverse of that layout**, so a tap lands on
 *   the pixel the user sees under the finger, at any scale, in any rotation
 *   (the fit is recomputed from the new view size; no transform is cached).
 */
data class Viewport(
    val viewWidth: Int,
    val viewHeight: Int,
    val fbWidth: Int,
    val fbHeight: Int,
)

data class DisplayFit(
    val fbWidth: Int,
    val fbHeight: Int,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    /** True when [scale] is a whole number (1x, 2x, …) — crisp pixels. */
    val integerStep: Boolean,
) {
    val contentWidth: Float get() = fbWidth * scale
    val contentHeight: Float get() = fbHeight * scale
}

object DisplayScale {

    /**
     * How much of the best fractional fit an integer step must keep to be
     * preferred. 0.85: at a 1.5x fit the step 1 keeps only 67 % (too small —
     * the view is filled instead); at 1.9x the step 1 keeps 53 % — filled;
     * at 2.0x the step 2 keeps 100 % — integer; at 2.1x the step 2 keeps 95 %
     * — integer (a 5 % letterbox beats blurry text).
     */
    const val MIN_INTEGER_COVERAGE = 0.85f

    const val MIN_SCALE = 0.05f

    /** The scale rule alone, so the tests can pin it without a viewport. */
    fun scaleFor(maxScale: Float, preferInteger: Boolean = true): Float {
        if (maxScale.isNaN() || maxScale <= 0f) return 1f
        if (preferInteger && maxScale >= 1f) {
            val step = floor(maxScale)
            if (step >= 1f && step / maxScale >= MIN_INTEGER_COVERAGE) return step
        }
        return max(maxScale, MIN_SCALE)
    }

    /** The fit for a viewport: scale by [scaleFor], then centred (letterbox offsets ≥ 0). */
    fun fit(viewport: Viewport, preferInteger: Boolean = true): DisplayFit {
        val vw = viewport.viewWidth
        val vh = viewport.viewHeight
        val fw = viewport.fbWidth
        val fh = viewport.fbHeight
        if (vw <= 0 || vh <= 0 || fw <= 0 || fh <= 0) {
            return DisplayFit(max(fw, 1), max(fh, 1), 1f, 0f, 0f, integerStep = true)
        }
        val scale = scaleFor(min(vw.toFloat() / fw, vh.toFloat() / fh), preferInteger)
        return DisplayFit(
            fbWidth = fw,
            fbHeight = fh,
            scale = scale,
            offsetX = (vw - fw * scale) / 2f,
            offsetY = (vh - fh * scale) / 2f,
            integerStep = scale == floor(scale),
        )
    }

    /** The "1:1" the user can pick: framebuffer pixels are view pixels, centred. */
    fun oneToOne(viewport: Viewport): DisplayFit = DisplayFit(
        fbWidth = viewport.fbWidth,
        fbHeight = viewport.fbHeight,
        scale = 1f,
        offsetX = (viewport.viewWidth - viewport.fbWidth) / 2f,
        offsetY = (viewport.viewHeight - viewport.fbHeight) / 2f,
        integerStep = true,
    )
}

data class IntPoint(val x: Int, val y: Int)

object PointerMapping {

    /**
     * The framebuffer pixel under view point (viewX, viewY), or null when the
     * point is outside the content box (a letterbox bar or beyond the edge).
     * `floor` is the exact inverse of a nearest-neighbour blit: content pixel
     * fx covers view pixels [offset + fx·scale, offset + (fx+1)·scale).
     */
    fun toFramebuffer(fit: DisplayFit, viewX: Float, viewY: Float): IntPoint? {
        val fx = floor((viewX - fit.offsetX) / fit.scale).toInt()
        val fy = floor((viewY - fit.offsetY) / fit.scale).toInt()
        if (fx < 0 || fy < 0 || fx >= fit.fbWidth || fy >= fit.fbHeight) return null
        return IntPoint(fx, fy)
    }

    /**
     * Like [toFramebuffer] but a point outside the content box lands on the
     * nearest edge pixel — a drag that leaves the window keeps moving the
     * pointer along its border, the way a mouse does on a desktop.
     */
    fun clampToFramebuffer(fit: DisplayFit, viewX: Float, viewY: Float): IntPoint {
        val fx = floor((viewX - fit.offsetX) / fit.scale).toInt()
        val fy = floor((viewY - fit.offsetY) / fit.scale).toInt()
        return IntPoint(fx.coerceIn(0, fit.fbWidth - 1), fy.coerceIn(0, fit.fbHeight - 1))
    }
}

/** X11 pointer button bits (RFB PointerEvent, spec 7.5.4). */
object PointerButtons {
    const val NONE = 0
    const val LEFT = 1
    const val MIDDLE = 2
    const val RIGHT = 4

    /** A held finger becomes the right button after this long — Tk's context menus. */
    const val LONG_PRESS_MS = 500L

    fun forLongPress(longPress: Boolean): Int = if (longPress) RIGHT else LEFT
}

/**
 * Phase 107.1 — the first-pointer rule. Only the finger that went down first
 * drives the remote pointer; a second finger (a pinch, an accidental palm)
 * never moves it or clicks. Pure state, one instance per surface.
 */
class PointerTracker {
    private var activeId: Long? = null

    val hasActive: Boolean get() = activeId != null

    /**
     * A pointer went down. True when it becomes the one that drives the pointer.
     * The id is a raw `Long` (Compose's `PointerId` unwraps to one) so this
     * class stays free of Compose types and compiles on the host JVM.
     */
    fun begin(pointerId: Long): Boolean {
        if (activeId != null) return false
        activeId = pointerId
        return true
    }

    fun isActive(pointerId: Long): Boolean = activeId == pointerId

    /** A pointer went up. True when it was the active one and the pointer is free again. */
    fun end(pointerId: Long): Boolean {
        if (activeId != pointerId) return false
        activeId = null
        return true
    }

    /** The surface went away or lost focus — nothing is held any more. */
    fun reset() {
        activeId = null
    }
}
