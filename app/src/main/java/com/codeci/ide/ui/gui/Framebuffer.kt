package com.codeci.ide.ui.gui

/**
 * Phase 107.1 — the client's copy of the server's screen.
 *
 * Plain `IntArray` in `ARGB_8888` order (opaque alpha), row-major, so the
 * Android side hands it to a Bitmap without any conversion. The reader thread
 * writes rectangles under [lock]; the UI thread copies under the same lock.
 * Pure Kotlin, no Android — the host tests read pixels straight out of it.
 */
class Framebuffer(val width: Int, val height: Int) {

    init {
        require(width > 0 && height > 0) { "framebuffer ${width}x${height}" }
    }

    val pixels: IntArray = IntArray(width * height) { OPAQUE_BLACK }

    /** Guards [pixels]: one writer (the RFB reader), one copier (the UI). */
    val lock = Any()

    /**
     * Paint one raw rectangle. [bytes] holds `width * height` pixels in
     * [format] starting at [offset]. Rows are written in place; a rectangle
     * reaching past the edge is clipped, never an overflow.
     */
    fun setRawRect(header: RectHeader, bytes: ByteArray, offset: Int, format: RfbPixelFormat) {
        val x0 = header.x.coerceIn(0, width)
        val y0 = header.y.coerceIn(0, height)
        val x1 = (header.x + header.width).coerceIn(x0, width)
        val y1 = (header.y + header.height).coerceIn(y0, height)
        if (x1 <= x0 || y1 <= y0) return
        val row = IntArray(header.width.coerceAtLeast(1))
        for (y in y0 until y1) {
            val sourceRow = y - header.y
            RfbWire.decodeRaw(bytes, offset + sourceRow * header.width * 4, header.width, format, row, 0)
            System.arraycopy(row, x0 - header.x, pixels, y * width + x0, x1 - x0)
        }
    }

    fun pixel(x: Int, y: Int): Int = pixels[y * width + x]

    companion object {
        /** What an unpainted framebuffer shows: opaque black, like an X root window before a window appears. */
        const val OPAQUE_BLACK: Int = (0xFF shl 24)
    }
}
