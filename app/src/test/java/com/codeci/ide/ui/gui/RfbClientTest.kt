package com.codeci.ide.ui.gui

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Phase 107.1 — the client against a scripted server byte stream: a real 3.8
 * handshake, a real framebuffer update painted into the framebuffer, and the
 * refusals a user would read.
 */
class RfbClientTest {

    private class ScriptedTransport(script: ByteArray) : RfbTransport {
        val fromServer: InputStream = ByteArrayInputStream(script)
        val toServer = ByteArrayOutputStream()
        val timeouts = mutableListOf<Int>()
        var closed = false
        override val input: InputStream get() = fromServer
        override val output: OutputStream get() = toServer
        override fun setReadTimeout(ms: Int) { timeouts += ms }
        override fun close() { closed = true }
    }

    private class Recording : RfbListener {
        var connected: ServerInit? = null
        var updates = 0
        var lastRectangles = 0
        var bell = 0
        var clipboard: String? = null
        var disconnected: String? = null
        override fun onConnected(init: ServerInit) { connected = init }
        override fun onUpdate(rectangles: Int) { updates++; lastRectangles = rectangles }
        override fun onBell() { bell++ }
        override fun onClipboard(text: String) { clipboard = text }
        override fun onDisconnected(reason: String) { disconnected = reason }
    }

    private fun u32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun u16(v: Int) = byteArrayOf((v ushr 8).toByte(), v.toByte())

    /** ServerInit for a `w x h` desktop named [name], in the client's format. */
    private fun serverInit(w: Int, h: Int, name: String): ByteArray =
        u16(w) + u16(h) + RfbWire.CLIENT_PIXEL_FORMAT.bytes() + u32(name.length) + name.toByteArray()

    /** One raw rectangle carrying [pixels] (4 bytes each) at (0,0). */
    private fun rawRect(w: Int, h: Int, pixels: ByteArray): ByteArray =
        u16(0) + u16(0) + u16(w) + u16(h) + u32(0) + pixels

    private val red = byteArrayOf(0, 0, -1, 0)
    private val green = byteArrayOf(0, -1, 0, 0)

    @Test
    fun `a 3_8 handshake with None passes through SecurityResult and paints the first update`() {
        val script = "RFB 003.008\n".toByteArray() +
            byteArrayOf(1, 1) +            // one security type: None
            u32(0) +                       // SecurityResult OK (3.8 sends it for None too)
            serverInit(2, 1, "Tk") +
            byteArrayOf(0, 0) + u16(1) + rawRect(2, 1, red + green)
        val transport = ScriptedTransport(script)
        val listener = Recording()
        val client = RfbClient(transport, listener)

        val init = client.connect()
        assertEquals(2, init.width)
        assertEquals(1, init.height)
        assertEquals("Tk", init.name)
        assertEquals(2 * 1, client.framebuffer!!.pixels.size)
        client.runLoop(init)

        val fb = client.framebuffer!!
        assertEquals(0xFFFF0000.toInt(), fb.pixel(0, 0))
        assertEquals(0xFF00FF00.toInt(), fb.pixel(1, 0))
        assertEquals(1, listener.updates)
        assertEquals(1, listener.lastRectangles)
        // The server stream ends on its own: one disconnect, named as such.
        assertEquals(RfbClient.SERVER_CLOSED, listener.disconnected)
        assertEquals(listOf(8_000, 0), transport.timeouts)
        assertFalse(client.connected)

        // What the client wrote, in order.
        val out = transport.toServer.toByteArray()
        var at = 0
        fun expect(bytes: ByteArray) {
            assertArrayEquals("at $at", bytes, out.copyOfRange(at, at + bytes.size))
            at += bytes.size
        }
        expect("RFB 003.008\n".toByteArray())   // version
        expect(byteArrayOf(1))                    // chosen security type
        expect(byteArrayOf(1))                    // ClientInit shared
        expect(RfbWire.setPixelFormat())
        expect(RfbWire.setEncodings())
        expect(RfbWire.framebufferUpdateRequest(false, 0, 0, 2, 1)) // first: everything
        expect(RfbWire.framebufferUpdateRequest(true, 0, 0, 2, 1))  // then: changes only
        assertEquals(at, out.size)
    }

    @Test
    fun `a 3_3 server picks None itself and gets a 3_3 version back`() {
        val script = "RFB 003.003\n".toByteArray() + u32(1) + serverInit(1, 1, "x") + u16(0) + u32(0)
        val transport = ScriptedTransport(script)
        val client = RfbClient(transport, Recording())
        val init = client.connect()
        assertEquals(1, init.width)
        val out = transport.toServer.toByteArray()
        assertEquals("RFB 003.003\n", String(out.copyOfRange(0, 12)))
        // No security-type byte for 3.3; ClientInit follows directly.
        assertEquals(1, out[12].toInt())
    }

    @Test
    fun `a server that wants a password is refused by name`() {
        val script = "RFB 003.008\n".toByteArray() + byteArrayOf(1, 2)
        try {
            RfbClient(ScriptedTransport(script), Recording()).connect()
            fail("expected a refusal")
        } catch (e: RfbException) {
            assertTrue(e.message!!.contains("security type"))
            assertTrue(e.message!!.contains("2"))
        }
    }

    @Test
    fun `a failed SecurityResult is the server's refusal, not a hang`() {
        val script = "RFB 003.008\n".toByteArray() + byteArrayOf(1, 1) + u32(1) + u32(3) + "no".toByteArray()
        try {
            RfbClient(ScriptedTransport(script), Recording()).connect()
            fail("expected a refusal")
        } catch (e: RfbException) {
            assertTrue(e.message!!.contains("refused"))
        }
        // And a server that lists nothing (3.7+) sends its reason.
        val none = "RFB 003.007\n".toByteArray() + byteArrayOf(0) + u32(5) + "busy!".toByteArray()
        try {
            RfbClient(ScriptedTransport(none), Recording()).connect()
            fail("expected a refusal")
        } catch (e: RfbException) {
            assertEquals("Server refused: busy!", e.message)
        }
    }

    @Test
    fun `an encoding the client does not decode ends the session with the number`() {
        val script = "RFB 003.008\n".toByteArray() + byteArrayOf(1, 1) + u32(0) + serverInit(1, 1, "x") +
            byteArrayOf(0, 0) + u16(1) + u16(0) + u16(0) + u16(1) + u16(1) + u32(-239)
        val listener = Recording()
        val client = RfbClient(ScriptedTransport(script), listener)
        client.runLoop(client.connect())
        assertTrue(listener.disconnected!!.contains("Unsupported rectangle encoding -239"))
        assertNotNull(listener.connected)
        assertEquals(0, listener.updates)
    }

    @Test
    fun `bell and clipboard messages are reported and the loop goes on`() {
        val script = "RFB 003.008\n".toByteArray() + byteArrayOf(1, 1) + u32(0) + serverInit(1, 1, "x") +
            byteArrayOf(2) +                                   // Bell
            byteArrayOf(3, 0, 0, 0) + u32(3) + "abc".toByteArray() + // ServerCutText
            byteArrayOf(0, 0) + u16(1) + rawRect(1, 1, red)
        val listener = Recording()
        val client = RfbClient(ScriptedTransport(script), listener)
        client.runLoop(client.connect())
        assertEquals(1, listener.bell)
        assertEquals("abc", listener.clipboard)
        assertEquals(1, listener.updates)
    }

    @Test
    fun `pointer and key writes are the spec bytes on the wire`() {
        val script = "RFB 003.008\n".toByteArray() + byteArrayOf(1, 1) + u32(0) + serverInit(1, 1, "x")
        val transport = ScriptedTransport(script)
        val client = RfbClient(transport, Recording())
        client.connect()
        client.pointer(PointerButtons.LEFT, 300, 70)
        client.key(Keysyms.RETURN, down = true)
        client.key(Keysyms.RETURN, down = false)
        val out = transport.toServer.toByteArray()
        val tail = out.copyOfRange(out.size - 22, out.size) // 6 + 8 + 8 bytes
        assertArrayEquals(
            RfbWire.pointerEvent(1, 300, 70) + RfbWire.keyEvent(Keysyms.RETURN, true) + RfbWire.keyEvent(Keysyms.RETURN, false),
            tail,
        )
        // Positions outside the framebuffer are still valid wire bytes (clamped to u16).
        client.pointer(0, 70_000, -5)
        val again = transport.toServer.toByteArray()
        assertEquals(0xFF.toByte(), again[again.size - 4])
        assertEquals(0, again[again.size - 2].toInt())
    }

    @Test
    fun `close from the app side closes the transport and reports nothing twice`() {
        val script = "RFB 003.008\n".toByteArray() + byteArrayOf(1, 1) + u32(0) + serverInit(1, 1, "x")
        val transport = ScriptedTransport(script)
        val listener = Recording()
        val client = RfbClient(transport, listener)
        client.runLoop(client.connect())   // EOF → one disconnect
        client.close()
        client.close()
        assertTrue(transport.closed)
        assertEquals(0, listener.updates)
        assertEquals(RfbClient.SERVER_CLOSED, listener.disconnected)
    }

    @Test
    fun `the loop reports exactly one disconnect even under a late close`() {
        val script = "RFB 003.008\n".toByteArray() + byteArrayOf(1, 1) + u32(0) + serverInit(1, 1, "x")
        val transport = ScriptedTransport(script)
        val listener = Recording()
        val client = RfbClient(transport, listener)
        val init = client.connect()
        val done = CountDownLatch(1)
        Thread { client.runLoop(init); done.countDown() }.start()
        assertTrue(done.await(5, TimeUnit.SECONDS))
        client.close()
        assertEquals(1, listOf(listener.disconnected).count { it != null })
    }
}
