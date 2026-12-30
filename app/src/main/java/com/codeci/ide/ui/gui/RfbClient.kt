package com.codeci.ide.ui.gui

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phase 107.1 — a byte stream between the client and one RFB server.
 *
 * The client never opens a socket itself: tests hand it a scripted byte
 * stream, the app hands it [RfbSocketTransport]. That is what keeps
 * [RfbClient] runnable on a host JVM with a real handshake and a real
 * framebuffer update flowing through it.
 */
interface RfbTransport {
    val input: InputStream
    val output: OutputStream

    /** Read timeout for the handshake, 0 for "wait forever" once connected. */
    fun setReadTimeout(ms: Int) {}

    fun close()
}

/** The app's transport: one TCP socket to the loopback display server. */
class RfbSocketTransport(private val socket: Socket) : RfbTransport {
    override val input: InputStream = socket.getInputStream()
    override val output: OutputStream = socket.getOutputStream()

    override fun setReadTimeout(ms: Int) {
        socket.soTimeout = ms
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        fun connect(endpoint: RfbEndpoint, timeoutMs: Int): RfbSocketTransport {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(endpoint.host, endpoint.port), timeoutMs)
                socket.tcpNoDelay = true
                return RfbSocketTransport(socket)
            } catch (e: IOException) {
                runCatching { socket.close() }
                throw e
            }
        }
    }
}

/** What the reader thread reports to whoever shows the screen. */
interface RfbListener {
    /** The handshake finished; the framebuffer exists and is [RfbClient.framebuffer]. */
    fun onConnected(init: ServerInit)

    /** A FramebufferUpdate was painted into the framebuffer (count = rectangles). */
    fun onUpdate(rectangles: Int)

    fun onBell()

    /** ServerCutText — the remote application copied something. */
    fun onClipboard(text: String)

    /** Exactly once, when the reader loop ends for any reason. */
    fun onDisconnected(reason: String)
}

/**
 * Phase 107.1 — the RFB client: handshake, then a blocking read loop.
 *
 * Deliberately small: protocol 3.3/3.7/3.8, security type None only (the
 * display server CodeC starts asks for nothing else and listens on loopback
 * only — [RfbBindPolicy]), raw encoding only. CopyRect/ZRLE/Tight are the
 * recorded upgrade if the K13 spike shows raw pixels are too slow over
 * loopback; nothing here would change but the rectangle decoder.
 *
 * Threading: [connect] and [runLoop] run on ONE reader thread (the caller's);
 * [pointer], [key] and the update requests may come from any thread and
 * serialise on the output stream.
 */
class RfbClient(
    private val transport: RfbTransport,
    private val listener: RfbListener,
    private val connectTimeoutMs: Int = 8_000,
) {
    var framebuffer: Framebuffer? = null
        private set

    @Volatile
    var connected: Boolean = false
        private set

    private val input = DataInputStream(BufferedInputStream(transport.input, 256 * 1024))
    private val output = BufferedOutputStream(transport.output, 16 * 1024)
    private val writeLock = Any()
    private val disconnected = AtomicBoolean(false)

    /** Set by [close]: the loop ends and reports [CLOSED_BY_APP], not an error. */
    @Volatile
    private var closeRequested = false
    private var scratch = ByteArray(64 * 1024)

    /** Largest rectangle accepted before refusing: 64 MiB of raw pixels (4 × 4096²). */
    private val maxRectBytes = 64 shl 20

    // ------------------------------------------------------------- handshake

    /**
     * Version → security → ClientInit/ServerInit → SetPixelFormat →
     * SetEncodings. Throws [RfbException] (a refusal with a sentence the user
     * can read) or an [IOException] (the socket failed).
     */
    fun connect(): ServerInit {
        transport.setReadTimeout(connectTimeoutMs)
        val versionBytes = ByteArray(12)
        input.readFully(versionBytes)
        val serverVersion = RfbWire.parseServerVersion(versionBytes)
        write(RfbWire.clientVersionFor(serverVersion))
        negotiateSecurity(serverVersion)
        write(RfbWire.clientInit(shared = true))
        val initBytes = ByteArray(24)
        input.readFully(initBytes)
        val nameLength = RfbWire.readU32(initBytes, 20)
        if (nameLength > 64 * 1024) throw RfbException("Bad desktop name length $nameLength")
        val nameBytes = ByteArray(nameLength.toInt())
        input.readFully(nameBytes)
        val init = RfbWire.parseServerInit(initBytes + nameBytes)
        if (init.width < 1 || init.height < 1 || init.width > 8192 || init.height > 8192) {
            throw RfbException("Unreasonable framebuffer ${init.width}x${init.height}")
        }
        // Ask for the format we decode, then the only encoding we decode, and
        // only THEN ask for pixels (SetPixelFormat must not overtake a request).
        write(RfbWire.setPixelFormat())
        write(RfbWire.setEncodings())
        framebuffer = Framebuffer(init.width, init.height)
        transport.setReadTimeout(0)
        connected = true
        return init
    }

    private fun negotiateSecurity(serverVersion: RfbVersion) {
        val type: Int = if (serverVersion.listsSecurityTypes) {
            val count = input.readUnsignedByte()
            if (count == 0) throw RfbException("Server refused: ${readReason()}")
            val offered = IntArray(count) { input.readUnsignedByte() }
            val chosen = offered.firstOrNull { it == RfbWire.SECURITY_NONE }
                ?: throw RfbException(
                    "The display server asks for a security type CodeC does not speak " +
                        "(${offered.joinToString()}); CodeC's own server uses None on loopback"
                )
            write(byteArrayOf(chosen.toByte()))
            chosen
        } else {
            // 3.3: the server decides. 0 = failed, 1 = None, anything else is
            // an authentication this client does not perform.
            val header = ByteArray(4)
            input.readFully(header)
            RfbWire.readS32(header, 0)
        }
        if (type == 0) throw RfbException("Server refused: ${readReason()}")
        if (type != RfbWire.SECURITY_NONE) {
            throw RfbException("The display server asks for security type $type; CodeC connects with None on loopback only")
        }
        if (serverVersion.sendsSecurityResultForNone) {
            val result = ByteArray(4)
            input.readFully(result)
            val status = RfbWire.readU32(result, 0)
            if (status != 0L) {
                throw RfbException("Server refused the connection (${if (status == 2L) "too many attempts" else "failed"})")
            }
        }
    }

    private fun readReason(): String {
        val header = ByteArray(4)
        input.readFully(header)
        val length = RfbWire.readU32(header, 0)
        if (length <= 0 || length > 4096) return "no reason given"
        val reason = ByteArray(length.toInt())
        input.readFully(reason)
        return String(reason, Charsets.UTF_8)
    }

    // ------------------------------------------------------------ read loop

    /**
     * Reads messages until the server goes away. Calls [RfbListener.onConnected]
     * itself so the caller starts exactly one loop after [connect]; reports
     * [RfbListener.onDisconnected] exactly once.
     */
    fun runLoop(init: ServerInit) {
        val fb = framebuffer ?: error("connect() first")
        listener.onConnected(init)
        try {
            requestUpdate(incremental = false)
            while (!closeRequested) {
                val type = input.readUnsignedByte()
                when (type) {
                    RfbWire.MSG_FRAMEBUFFER_UPDATE -> {
                        input.readUnsignedByte() // padding
                        val rectangles = input.readUnsignedShort()
                        for (i in 0 until rectangles) {
                            val headerBytes = ByteArray(12)
                            input.readFully(headerBytes)
                            val header = RfbWire.parseRectHeader(headerBytes)
                            if (header.encoding != RfbWire.ENCODING_RAW) {
                                throw RfbException("Unsupported rectangle encoding ${header.encoding}")
                            }
                            readRawRect(fb, header)
                        }
                        listener.onUpdate(rectangles)
                        // One request outstanding: ask for the next change.
                        requestUpdate(incremental = true)
                    }
                    RfbWire.MSG_SET_COLOUR_MAP_ENTRIES -> {
                        input.readUnsignedByte() // padding
                        input.readUnsignedShort() // first colour
                        val colours = input.readUnsignedShort()
                        input.skipBytes(colours * 6)
                    }
                    RfbWire.MSG_BELL -> listener.onBell()
                    RfbWire.MSG_SERVER_CUT_TEXT -> {
                        input.skipBytes(3)
                        val header = ByteArray(4)
                        input.readFully(header)
                        val length = RfbWire.readU32(header, 0)
                        if (length > 256 * 1024) throw RfbException("Oversized clipboard text ($length bytes)")
                        val text = ByteArray(length.toInt())
                        input.readFully(text)
                        listener.onClipboard(String(text, Charsets.ISO_8859_1))
                    }
                    else -> throw RfbException("Unknown server message type $type")
                }
            }
        } catch (e: RfbException) {
            finish(e.message ?: "Protocol error")
        } catch (e: EOFException) {
            // The server went away without a word (killed, crashed, reaped).
            finish(if (closeRequested) CLOSED_BY_APP else SERVER_CLOSED)
        } catch (e: IOException) {
            finish(if (closeRequested) CLOSED_BY_APP else (e.message ?: "Connection lost"))
        } catch (e: Exception) {
            finish(e.message ?: "Display connection failed")
        }
        if (disconnected.compareAndSet(false, true)) listener.onDisconnected(CLOSED_BY_APP)
    }

    private fun readRawRect(fb: Framebuffer, header: RectHeader) {
        val pixelCount = header.width.toLong() * header.height.toLong()
        if (header.width < 1 || header.height < 1 || pixelCount * 4 > maxRectBytes) {
            throw RfbException("Unreasonable rectangle ${header.width}x${header.height}")
        }
        val byteCount = (pixelCount * 4).toInt()
        if (scratch.size < byteCount) scratch = ByteArray(byteCount)
        input.readFully(scratch, 0, byteCount)
        synchronized(fb.lock) {
            fb.setRawRect(header, scratch, 0, RfbWire.CLIENT_PIXEL_FORMAT)
        }
    }

    private fun finish(reason: String) {
        if (disconnected.compareAndSet(false, true)) {
            connected = false
            runCatching { transport.close() }
            listener.onDisconnected(reason)
        }
    }

    // ---------------------------------------------------------------- writes

    /** Ask for pixels: incremental = "what changed", full = "everything". */
    fun requestUpdate(incremental: Boolean) {
        val fb = framebuffer ?: return
        write(RfbWire.framebufferUpdateRequest(incremental, 0, 0, fb.width, fb.height))
    }

    fun pointer(buttonMask: Int, x: Int, y: Int) {
        write(RfbWire.pointerEvent(buttonMask, x.coerceIn(0, 0xFFFF), y.coerceIn(0, 0xFFFF)))
    }

    fun key(keysym: Int, down: Boolean) {
        write(RfbWire.keyEvent(keysym, down))
    }

    private fun write(bytes: ByteArray) {
        synchronized(writeLock) {
            output.write(bytes)
            output.flush()
        }
    }

    /**
     * Close from the app side. Closing the transport unblocks the reader,
     * which then reports [CLOSED_BY_APP] exactly once.
     */
    fun close() {
        closeRequested = true
        connected = false
        runCatching { transport.close() }
    }

    companion object {
        const val CLOSED_BY_APP = "Display closed"

        /** The server's stream ended on its own — not by the app's hand. */
        const val SERVER_CLOSED = "The display server closed the connection"
    }
}
