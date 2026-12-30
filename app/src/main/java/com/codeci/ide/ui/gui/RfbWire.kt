package com.codeci.ide.ui.gui

/**
 * Phase 107.1 — the RFB (VNC) wire format, byte for byte.
 *
 * Written clean-room from the public protocol specification
 * (`rfbproto/rfbproto` on GitHub, "The RFB Protocol", sections 7.1–7.5; fetched
 * 2026-12-30). No client code was read or copied — only the message tables.
 *
 * Everything here is a pure function over byte arrays: no sockets, no
 * threads, no Android. [RfbClient] does the reading and writing; the host
 * tests pin every byte of every message against the spec's tables.
 *
 * Endianness is the spec's: every multi-byte integer on the wire is
 * BIG-endian, except pixel values, whose byte order is the negotiated pixel
 * format's own flag.
 */
object RfbWire {

    const val MAJOR = 3
    const val MINOR = 8

    /** Exactly twelve bytes, the version the client speaks. */
    const val PROTOCOL_VERSION = "RFB 003.008\n"

    /** The only security type CodeC's display accepts: no password, loopback only. */
    const val SECURITY_NONE = 1

    /** The only pixel encoding the first client decodes: pixels in order. */
    const val ENCODING_RAW = 0

    const val MSG_FRAMEBUFFER_UPDATE = 0
    const val MSG_SET_COLOUR_MAP_ENTRIES = 1
    const val MSG_BELL = 2
    const val MSG_SERVER_CUT_TEXT = 3

    /**
     * The pixel format the client asks the server to use: 32 bits, 24 deep,
     * LITTLE-endian, true colour, 8 bits per channel, red in bits 16–23.
     *
     * On the wire one pixel is therefore four bytes `B G R 0`. Decoding gives
     * Android's `ARGB_8888` word directly once the alpha byte is forced to
     * `0xFF` (the server's top byte is padding, not alpha).
     */
    val CLIENT_PIXEL_FORMAT = RfbPixelFormat(
        bitsPerPixel = 32, depth = 24, bigEndian = false, trueColour = true,
        redMax = 255, greenMax = 255, blueMax = 255,
        redShift = 16, greenShift = 8, blueShift = 0,
    )

    fun clientVersion(): ByteArray = PROTOCOL_VERSION.toByteArray(Charsets.US_ASCII)

    /** `RFB 003.008\n` → (3, 8). Anything else that starts with `RFB ` is parsed; the rest refuses. */
    fun parseServerVersion(bytes: ByteArray, offset: Int = 0): RfbVersion {
        if (bytes.size - offset < 12) throw RfbException("Short protocol version (${bytes.size - offset} bytes)")
        val text = String(bytes, offset, 12, Charsets.US_ASCII)
        if (!text.startsWith("RFB ") || text[11] != '\n') throw RfbException("Not an RFB server: \"$text\"")
        val major = digits(text, 4, 3)
        val minor = digits(text, 8, 3)
        if (major < 0 || minor < 0) throw RfbException("Bad protocol version: \"$text\"")
        return RfbVersion(major, minor)
    }

    private fun digits(text: String, at: Int, count: Int): Int {
        var value = 0
        for (i in at until at + count) {
            val c = text[i]
            if (c < '0' || c > '9') return -1
            value = value * 10 + (c - '0')
        }
        return value
    }

    /** ClientInit: one byte, non-zero asks the server to share the desktop. */
    fun clientInit(shared: Boolean = true): ByteArray = byteArrayOf(if (shared) 1 else 0)

    /** The version string the client answers with: 3.8, or the server's own when it is older. */
    fun clientVersionFor(server: RfbVersion): ByteArray = when {
        server.major > MAJOR || (server.major == MAJOR && server.minor >= MINOR) -> clientVersion()
        else -> "RFB %03d.%03d\n".format(server.major, server.minor).toByteArray(Charsets.US_ASCII)
    }

    // ------------------------------------------------------------------ reads

    fun readU8(bytes: ByteArray, offset: Int): Int = bytes[offset].toInt() and 0xFF

    fun readU16(bytes: ByteArray, offset: Int): Int =
        (readU8(bytes, offset) shl 8) or readU8(bytes, offset + 1)

    fun readU32(bytes: ByteArray, offset: Int): Long =
        (readU16(bytes, offset).toLong() shl 16) or readU16(bytes, offset + 2).toLong()

    fun readS32(bytes: ByteArray, offset: Int): Int = readU32(bytes, offset).toInt()

    /** One rectangle header: x, y, width, height (u16) and encoding (s32) — 12 bytes. */
    fun parseRectHeader(bytes: ByteArray, offset: Int = 0): RectHeader {
        if (bytes.size - offset < 12) throw RfbException("Short rectangle header")
        return RectHeader(
            x = readU16(bytes, offset), y = readU16(bytes, offset + 2),
            width = readU16(bytes, offset + 4), height = readU16(bytes, offset + 6),
            encoding = readS32(bytes, offset + 8),
        )
    }

    /**
     * ServerInit: width, height, the server's pixel format, a desktop name.
     * [ServerInit.bytesRead] says how many bytes were consumed so the caller
     * can continue right after the name.
     */
    fun parseServerInit(bytes: ByteArray, offset: Int = 0): ServerInit {
        if (bytes.size - offset < 24) throw RfbException("Short ServerInit")
        val width = readU16(bytes, offset)
        val height = readU16(bytes, offset + 2)
        val format = RfbPixelFormat.parse(bytes, offset + 4)
        val nameLength = readU32(bytes, offset + 20)
        if (nameLength > 64 * 1024 || bytes.size - offset - 24 < nameLength) {
            throw RfbException("Bad desktop name length $nameLength")
        }
        val name = String(bytes, offset + 24, nameLength.toInt(), Charsets.UTF_8)
        return ServerInit(width, height, format, name, bytesRead = 24 + nameLength.toInt())
    }

    /**
     * Raw pixels → ARGB words. Four bytes per pixel in [format]'s byte order;
     * the alpha byte is forced opaque so Android draws it. Returns the number
     * of pixels written.
     */
    fun decodeRaw(
        bytes: ByteArray, offset: Int, pixelCount: Int,
        format: RfbPixelFormat, out: IntArray, outOffset: Int,
    ): Int {
        if (format.bitsPerPixel != 32 || !format.trueColour ||
            format.redMax != 255 || format.greenMax != 255 || format.blueMax != 255
        ) {
            throw RfbException("Unsupported pixel format: $format")
        }
        if (bytes.size - offset < pixelCount * 4) throw RfbException("Short raw pixel data")
        var p = offset
        for (i in 0 until pixelCount) {
            val b0 = bytes[p].toInt() and 0xFF
            val b1 = bytes[p + 1].toInt() and 0xFF
            val b2 = bytes[p + 2].toInt() and 0xFF
            val b3 = bytes[p + 3].toInt() and 0xFF
            p += 4
            val value = if (format.bigEndian) {
                (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
            } else {
                (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
            }
            val r = (value ushr format.redShift) and 255
            val g = (value ushr format.greenShift) and 255
            val b = (value ushr format.blueShift) and 255
            out[outOffset + i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return pixelCount
    }

    // ----------------------------------------------------------------- writes

    /** SetPixelFormat: type 0, three pad bytes, then the 16-byte format. */
    fun setPixelFormat(format: RfbPixelFormat = CLIENT_PIXEL_FORMAT): ByteArray {
        val body = format.bytes()
        return ByteArray(4 + body.size).also {
            it[0] = 0
            body.copyInto(it, 4)
        }
    }

    /** SetEncodings: type 2, pad, count, then the s32 encodings in preference order. */
    fun setEncodings(encodings: IntArray = intArrayOf(ENCODING_RAW)): ByteArray {
        val out = ByteArray(4 + encodings.size * 4)
        out[0] = 2
        out[1] = 0
        out[2] = (encodings.size ushr 8).toByte()
        out[3] = encodings.size.toByte()
        encodings.forEachIndexed { i, encoding ->
            val at = 4 + i * 4
            out[at] = (encoding ushr 24).toByte()
            out[at + 1] = (encoding ushr 16).toByte()
            out[at + 2] = (encoding ushr 8).toByte()
            out[at + 3] = encoding.toByte()
        }
        return out
    }

    /** FramebufferUpdateRequest: type 3, incremental flag, then the area. */
    fun framebufferUpdateRequest(incremental: Boolean, x: Int, y: Int, width: Int, height: Int): ByteArray =
        ByteArray(10).also {
            it[0] = 3
            it[1] = if (incremental) 1 else 0
            putU16(it, 2, x)
            putU16(it, 4, y)
            putU16(it, 6, width)
            putU16(it, 8, height)
        }

    /** KeyEvent: type 4, down-flag, two pad bytes, keysym. */
    fun keyEvent(keysym: Int, down: Boolean): ByteArray =
        ByteArray(8).also {
            it[0] = 4
            it[1] = if (down) 1 else 0
            putU32(it, 4, keysym)
        }

    /** PointerEvent: type 5, button-mask, x, y. */
    fun pointerEvent(buttonMask: Int, x: Int, y: Int): ByteArray =
        ByteArray(6).also {
            it[0] = 5
            it[1] = buttonMask.toByte()
            putU16(it, 2, x)
            putU16(it, 4, y)
        }

    private fun putU16(out: ByteArray, at: Int, value: Int) {
        out[at] = (value ushr 8).toByte()
        out[at + 1] = value.toByte()
    }

    private fun putU32(out: ByteArray, at: Int, value: Int) {
        out[at] = (value ushr 24).toByte()
        out[at + 1] = (value ushr 16).toByte()
        out[at + 2] = (value ushr 8).toByte()
        out[at + 3] = value.toByte()
    }
}

/** `RFB major.minor` as the server announced it. */
data class RfbVersion(val major: Int, val minor: Int) {
    /** 3.7+ lists security types; older servers pick one themselves. */
    val listsSecurityTypes: Boolean get() = major > 3 || (major == 3 && minor >= 7)

    /** 3.8+ sends a SecurityResult even for the None type (spec 7.2.1). */
    val sendsSecurityResultForNone: Boolean get() = major > 3 || (major == 3 && minor >= 8)

    override fun toString(): String = "$major.$minor"
}

/**
 * PIXEL_FORMAT (16 bytes), the same layout in ServerInit and SetPixelFormat.
 * [bytes] writes the wire form; [parse] reads it back.
 */
data class RfbPixelFormat(
    val bitsPerPixel: Int,
    val depth: Int,
    val bigEndian: Boolean,
    val trueColour: Boolean,
    val redMax: Int,
    val greenMax: Int,
    val blueMax: Int,
    val redShift: Int,
    val greenShift: Int,
    val blueShift: Int,
) {
    fun bytes(): ByteArray = ByteArray(16).also {
        it[0] = bitsPerPixel.toByte()
        it[1] = depth.toByte()
        it[2] = if (bigEndian) 1 else 0
        it[3] = if (trueColour) 1 else 0
        it[4] = (redMax ushr 8).toByte(); it[5] = redMax.toByte()
        it[6] = (greenMax ushr 8).toByte(); it[7] = greenMax.toByte()
        it[8] = (blueMax ushr 8).toByte(); it[9] = blueMax.toByte()
        it[10] = redShift.toByte()
        it[11] = greenShift.toByte()
        it[12] = blueShift.toByte()
        // 13–15: padding
    }

    companion object {
        fun parse(bytes: ByteArray, offset: Int): RfbPixelFormat {
            if (bytes.size - offset < 16) throw RfbException("Short PIXEL_FORMAT")
            return RfbPixelFormat(
                bitsPerPixel = RfbWire.readU8(bytes, offset),
                depth = RfbWire.readU8(bytes, offset + 1),
                bigEndian = RfbWire.readU8(bytes, offset + 2) != 0,
                trueColour = RfbWire.readU8(bytes, offset + 3) != 0,
                redMax = RfbWire.readU16(bytes, offset + 4),
                greenMax = RfbWire.readU16(bytes, offset + 6),
                blueMax = RfbWire.readU16(bytes, offset + 8),
                redShift = RfbWire.readU8(bytes, offset + 10),
                greenShift = RfbWire.readU8(bytes, offset + 11),
                blueShift = RfbWire.readU8(bytes, offset + 12),
            )
        }
    }
}

/** What the server said about its desktop when the connection opened. */
data class ServerInit(
    val width: Int,
    val height: Int,
    val format: RfbPixelFormat,
    val name: String,
    val bytesRead: Int,
)

/** One rectangle's position and encoding, before its pixel data. */
data class RectHeader(val x: Int, val y: Int, val width: Int, val height: Int, val encoding: Int)

/** A protocol-level refusal: the server wants something this client does not speak. */
class RfbException(message: String) : Exception(message)
