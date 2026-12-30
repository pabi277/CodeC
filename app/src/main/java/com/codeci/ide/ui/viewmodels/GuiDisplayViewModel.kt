package com.codeci.ide.ui.viewmodels

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeci.ide.ui.gui.RfbBindPolicy
import com.codeci.ide.ui.gui.RfbClient
import com.codeci.ide.ui.gui.RfbEndpoint
import com.codeci.ide.ui.gui.RfbListener
import com.codeci.ide.ui.gui.RfbSocketTransport
import com.codeci.ide.ui.gui.ServerInit
import com.codeci.ide.ui.utils.AppLogger
import java.nio.IntBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the display surface knows about its connection. */
sealed class GuiDisplayStatus {
    data object Connecting : GuiDisplayStatus()
    data class Connected(val width: Int, val height: Int, val desktop: String) : GuiDisplayStatus()
    data class Disconnected(val reason: String) : GuiDisplayStatus()
}

/**
 * Phase 107.1 — one RFB client per display screen.
 *
 * The client runs on its own reader thread; this ViewModel is the bridge to
 * Compose: it owns the Bitmap the framebuffer is copied into and a frame
 * counter the Canvas subscribes to. Input (pointer, keys) goes straight back
 * down the same client.
 *
 * The endpoint is always loopback — [RfbEndpoint] refuses anything else —
 * and the port is the one [GuiRunViewModel] started the server on (or a
 * developer-supplied server forwarded to loopback for the K13 spike).
 */
class GuiDisplayViewModel : ViewModel() {

    private val _status = MutableStateFlow<GuiDisplayStatus>(GuiDisplayStatus.Connecting)
    val status: StateFlow<GuiDisplayStatus> = _status.asStateFlow()

    private val _frameTick = MutableStateFlow(0L)
    val frameTick: StateFlow<Long> = _frameTick.asStateFlow()

    private val _image = MutableStateFlow<ImageBitmap?>(null)
    val image: StateFlow<ImageBitmap?> = _image.asStateFlow()

    private val _clipboard = MutableStateFlow<String?>(null)
    val clipboard: StateFlow<String?> = _clipboard.asStateFlow()

    private var client: RfbClient? = null
    private var reader: Thread? = null
    private var bitmap: Bitmap? = null
    private val copyQueued = AtomicBoolean(false)

    /** Idempotent: a second call for the same port does nothing. */
    fun connect(port: Int) {
        if (client != null) return
        val endpoint = RfbEndpoint(RfbBindPolicy.LOOPBACK_HOST, port)
        val transport = runCatching { RfbSocketTransport.connect(endpoint, CONNECT_TIMEOUT_MS) }
            .getOrElse { e ->
                _status.value = GuiDisplayStatus.Disconnected(e.message ?: "Could not reach the display")
                return
            }
        val newClient = RfbClient(
            transport,
            listener = object : RfbListener {
                override fun onConnected(init: ServerInit) {
                    bitmap = Bitmap.createBitmap(init.width, init.height, Bitmap.Config.ARGB_8888)
                    _image.value = bitmap!!.asImageBitmap()
                    _status.value = GuiDisplayStatus.Connected(init.width, init.height, init.name)
                }

                override fun onUpdate(rectangles: Int) {
                    queueCopy()
                }

                override fun onBell() = Unit

                override fun onClipboard(text: String) {
                    _clipboard.value = text
                }

                override fun onDisconnected(reason: String) {
                    _status.value = GuiDisplayStatus.Disconnected(reason)
                }
            },
        )
        client = newClient
        reader = Thread({
            try {
                val init = newClient.connect()
                newClient.runLoop(init)
            } catch (e: Exception) {
                AppLogger.w("Gui", "display connection failed: ${e.message}")
                _status.value = GuiDisplayStatus.Disconnected(e.message ?: "Display connection failed")
            }
        }, "codec-gui-rfb").also {
            it.isDaemon = true
            it.start()
        }
    }

    /** Copy the framebuffer into the Bitmap on the main thread, at most one copy queued. */
    private fun queueCopy() {
        if (!copyQueued.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.Main) {
            copyQueued.set(false)
            val fb = client?.framebuffer ?: return@launch
            val target = bitmap ?: return@launch
            synchronized(fb.lock) {
                target.copyPixelsFromBuffer(IntBuffer.wrap(fb.pixels))
            }
            _frameTick.value = _frameTick.value + 1
        }
    }

    fun pointer(buttonMask: Int, x: Int, y: Int) {
        client?.pointer(buttonMask, x, y)
    }

    fun key(keysym: Int, down: Boolean) {
        client?.key(keysym, down)
    }

    /** Ask for every pixel again — after a rotation or a reconnect-worthy moment. */
    fun requestFullUpdate() {
        client?.requestUpdate(incremental = false)
    }

    fun disconnect() {
        client?.close()
        client = null
    }

    override fun onCleared() {
        disconnect()
        super.onCleared()
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 4_000

        /** Kept for the source pin: the display never opens a socket to a non-loopback host. */
        const val LOOPBACK_HOST = RfbBindPolicy.LOOPBACK_HOST
    }
}
