package com.codeci.ide.ui.gui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Phase 107.1 — every byte of the client's messages, against the RFB spec's
 * tables (rfbproto §7.3–7.5), and the decoders against hand-built server bytes.
 */
class RfbWireTest {

    @Test
    fun `client version is exactly twelve bytes RFB 003_008 newline`() {
        val bytes = RfbWire.clientVersion()
        assertEquals(12, bytes.size)
        assertEquals("RFB 003.008\n", String(bytes, Charsets.US_ASCII))
    }

    @Test
    fun `server version parses and the client answers in kind`() {
        val v = RfbWire.parseServerVersion("RFB 003.008\n".toByteArray())
        assertEquals(RfbVersion(3, 8), v)
        assertTrue(v.listsSecurityTypes)
        assertTrue(v.sendsSecurityResultForNone)
        assertArrayEquals(RfbWire.clientVersion(), RfbWire.clientVersionFor(v))

        val old = RfbWire.parseServerVersion("RFB 003.003\n".toByteArray())
        assertEquals(RfbVersion(3, 3), old)
        assertFalse(old.listsSecurityTypes)
        assertFalse(old.sendsSecurityResultForNone)
        assertEquals("RFB 003.003\n", String(RfbWire.clientVersionFor(old)))

        // A newer server still gets 3.8 from us: the client's own version.
        assertEquals("RFB 003.008\n", String(RfbWire.clientVersionFor(RfbVersion(3, 9))))
    }

    @Test
    fun `a non-RFB greeting is refused with the text it sent`() {
        try {
            RfbWire.parseServerVersion("HTTP/1.1 200 OK".toByteArray())
            fail("expected a refusal")
        } catch (e: RfbException) {
            assertTrue(e.message!!.contains("Not an RFB server"))
        }
        try {
            RfbWire.parseServerVersion("RFB xx".toByteArray())
            fail("expected a refusal")
        } catch (e: RfbException) {
            assertTrue(e.message!!.contains("Short protocol version"))
        }
    }

    @Test
    fun `the requested pixel format is 32bpp little-endian true colour with red at bit 16`() {
        val bytes = RfbWire.setPixelFormat()
        assertEquals(20, bytes.size)
        assertEquals(0, bytes[0].toInt())
        val format = RfbPixelFormat.parse(bytes, 4)
        assertEquals(RfbWire.CLIENT_PIXEL_FORMAT, format)
        assertEquals(32, format.bitsPerPixel)
        assertEquals(24, format.depth)
        assertFalse(format.bigEndian)
        assertTrue(format.trueColour)
        assertEquals(255, format.redMax)
        assertEquals(16, format.redShift)
        assertEquals(8, format.greenShift)
        assertEquals(0, format.blueShift)
        // Raw layout on the wire: 32, 24, 0, 1, 0,255, 0,255, 0,255, 16, 8, 0, 0,0,0
        assertArrayEquals(
            byteArrayOf(32, 24, 0, 1, 0, -1, 0, -1, 0, -1, 16, 8, 0, 0, 0, 0),
            bytes.copyOfRange(4, 20),
        )
    }

    @Test
    fun `SetEncodings names raw once`() {
        val bytes = RfbWire.setEncodings()
        assertArrayEquals(byteArrayOf(2, 0, 0, 1, 0, 0, 0, 0), bytes)
    }

    @Test
    fun `FramebufferUpdateRequest carries the incremental flag and the area`() {
        val full = RfbWire.framebufferUpdateRequest(incremental = false, x = 0, y = 0, width = 720, height = 1333)
        assertEquals(10, full.size)
        assertEquals(3, full[0].toInt())
        assertEquals(0, full[1].toInt())
        assertEquals(720, RfbWire.readU16(full, 6))
        assertEquals(1333, RfbWire.readU16(full, 8))
        assertEquals(1, RfbWire.framebufferUpdateRequest(true, 0, 0, 1, 1)[1].toInt())
    }

    @Test
    fun `KeyEvent is type 4 with the down flag and a big-endian keysym`() {
        val down = RfbWire.keyEvent(Keysyms.RETURN, down = true)
        assertArrayEquals(byteArrayOf(4, 1, 0, 0, 0, 0, -1, 13), down)
        val up = RfbWire.keyEvent(0x01000995, down = false)
        assertArrayEquals(byteArrayOf(4, 0, 0, 0, 1, 0, 9, -107), up)
        assertEquals(0x01000995, RfbWire.readS32(up, 4))
    }

    @Test
    fun `PointerEvent is type 5 with the button mask and the position`() {
        val press = RfbWire.pointerEvent(PointerButtons.LEFT, 300, 70)
        assertArrayEquals(byteArrayOf(5, 1, 1, 44, 0, 70), press)
        val release = RfbWire.pointerEvent(PointerButtons.NONE, 300, 70)
        assertEquals(0, release[1].toInt())
        assertEquals(300, RfbWire.readU16(release, 2))
        assertEquals(70, RfbWire.readU16(release, 4))
    }

    @Test
    fun `ServerInit parses the geometry, the format and the desktop name`() {
        val format = RfbWire.CLIENT_PIXEL_FORMAT.bytes()
        val name = "Tk".toByteArray()
        val bytes = ByteArray(24 + name.size)
        bytes[0] = 0; bytes[1] = 4   // width 4
        bytes[2] = 0; bytes[3] = 2   // height 2
        format.copyInto(bytes, 4)
        bytes[23] = name.size.toByte() // name length u32 = 2
        name.copyInto(bytes, 24)
        val init = RfbWire.parseServerInit(bytes)
        assertEquals(4, init.width)
        assertEquals(2, init.height)
        assertEquals("Tk", init.name)
        assertEquals(RfbWire.CLIENT_PIXEL_FORMAT, init.format)
        assertEquals(26, init.bytesRead)
    }

    @Test
    fun `a rectangle header reads back the five fields`() {
        val bytes = RfbWire.framebufferUpdateRequest(false, 0, 0, 0, 0) // unrelated 10 bytes, reused as filler
        val header = ByteArray(12)
        header[0] = 0; header[1] = 10; header[2] = 0; header[3] = 20   // x=10 y=20
        header[4] = 0; header[5] = 30; header[6] = 0; header[7] = 40   // w=30 h=40
        header[11] = 0                                                  // encoding 0 (raw)
        val parsed = RfbWire.parseRectHeader(header)
        assertEquals(RectHeader(10, 20, 30, 40, 0), parsed)
        header[8] = -1; header[9] = -1; header[10] = -1; header[11] = 17 // -239 = 0xFFFFFF11
        assertEquals(-239, RfbWire.parseRectHeader(header).encoding)
        assertTrue(bytes.size == 10)
    }

    @Test
    fun `raw pixels decode to opaque ARGB in the requested byte order`() {
        // Two pixels, little-endian B G R 0: red and (16, 32, 48).
        val wire = byteArrayOf(0, 0, -1, 0, 48, 32, 16, 0)
        val out = IntArray(2)
        val n = RfbWire.decodeRaw(wire, 0, 2, RfbWire.CLIENT_PIXEL_FORMAT, out, 0)
        assertEquals(2, n)
        assertEquals(0xFFFF0000.toInt(), out[0])
        assertEquals(0xFF102030.toInt(), out[1]) // B=0x30 G=0x20 R=0x10 → AARRGGBB = FF 10 20 30
    }

    @Test
    fun `raw pixels honour a big-endian server format too`() {
        val be = RfbPixelFormat(32, 24, bigEndian = true, trueColour = true, 255, 255, 255, 16, 8, 0)
        val wire = byteArrayOf(0, -1, 0, 0) // 0x00RRGGBB sent most-significant first → red
        val out = IntArray(1)
        RfbWire.decodeRaw(wire, 0, 1, be, out, 0)
        assertEquals(0xFFFF0000.toInt(), out[0])
    }

    @Test
    fun `a format this client cannot decode is refused, not misread`() {
        val rgb16 = RfbPixelFormat(16, 16, false, true, 31, 63, 31, 11, 5, 0)
        try {
            RfbWire.decodeRaw(ByteArray(2), 0, 1, rgb16, IntArray(1), 0)
            fail("expected a refusal")
        } catch (e: RfbException) {
            assertTrue(e.message!!.contains("Unsupported pixel format"))
        }
        try {
            RfbWire.decodeRaw(ByteArray(3), 0, 1, RfbWire.CLIENT_PIXEL_FORMAT, IntArray(1), 0)
            fail("expected a refusal")
        } catch (e: RfbException) {
            assertTrue(e.message!!.contains("Short raw pixel data"))
        }
    }

    @Test
    fun `the framebuffer paints a rectangle row by row and clips at the edge`() {
        val fb = Framebuffer(4, 2)
        assertEquals(Framebuffer.OPAQUE_BLACK, fb.pixel(3, 1))
        // Rect (1,0) 2x2: four pixels: red, green, blue, white
        val px = byteArrayOf(
            0, 0, -1, 0, 0, -1, 0, 0,
            -1, 0, 0, 0, -1, -1, -1, 0,
        )
        fb.setRawRect(RectHeader(1, 0, 2, 2, 0), px, 0, RfbWire.CLIENT_PIXEL_FORMAT)
        assertEquals(Framebuffer.OPAQUE_BLACK, fb.pixel(0, 0))
        assertEquals(0xFFFF0000.toInt(), fb.pixel(1, 0))
        assertEquals(0xFF00FF00.toInt(), fb.pixel(2, 0))
        assertEquals(Framebuffer.OPAQUE_BLACK, fb.pixel(3, 0))
        assertEquals(0xFF0000FF.toInt(), fb.pixel(1, 1))
        assertEquals(0xFFFFFFFF.toInt(), fb.pixel(2, 1))
        // Off the right edge: only the visible column is written, no overflow.
        fb.setRawRect(RectHeader(3, 0, 5, 1, 0), byteArrayOf(0, 0, -1, 0, 0, -1, 0, 0, 0, 0, -1, 0, 0, 0, -1, 0, 0, 0, -1, 0), 0, RfbWire.CLIENT_PIXEL_FORMAT)
        assertEquals(0xFFFF0000.toInt(), fb.pixel(3, 0))
    }
}
