package com.codeci.ide.ui.gui

/**
 * Phase 107.2 — where a display may live.
 *
 * Law (PART_107_2): CodeC's GUI display talks to **loopback only**. The
 * server it starts binds to loopback, and the client refuses any other host
 * before a socket is opened, so a remote desktop can never be reached through
 * this surface by a crafted route or a changed command.
 */
data class RfbEndpoint(val host: String, val port: Int) {
    init {
        require(RfbBindPolicy.isLoopback(host)) { "CodeC's display connects to loopback only, not $host" }
        require(port in 1..65535) { "port $port" }
    }

    override fun toString(): String = "$host:$port"
}

object RfbBindPolicy {
    const val LOOPBACK_HOST = "127.0.0.1"

    private val loopbackNames = setOf("127.0.0.1", "localhost", "::1", "[::1]")

    /** True for the loopback names only — never a LAN address, a hostname or a wildcard. */
    fun isLoopback(host: String): Boolean = host.trim().lowercase() in loopbackNames

    /** The RFB port convention: display `:n` listens on 5900 + n. */
    fun rfbPortForDisplay(displayNumber: Int): Int = 5900 + displayNumber

    /** The endpoint for a display CodeC started itself. */
    fun endpointForDisplay(displayNumber: Int): RfbEndpoint =
        RfbEndpoint(LOOPBACK_HOST, rfbPortForDisplay(displayNumber))
}
