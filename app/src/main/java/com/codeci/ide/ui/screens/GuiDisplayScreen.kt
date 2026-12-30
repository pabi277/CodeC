package com.codeci.ide.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codeci.ide.R
import com.codeci.ide.ui.gui.DisplayFit
import com.codeci.ide.ui.gui.DisplayScale
import com.codeci.ide.ui.gui.GuiKeyboardPolicy
import com.codeci.ide.ui.gui.GuiKeyboardState
import com.codeci.ide.ui.gui.GuiKeyView
import com.codeci.ide.ui.gui.PointerButtons
import com.codeci.ide.ui.gui.PointerMapping
import com.codeci.ide.ui.gui.PointerTracker
import com.codeci.ide.ui.gui.Viewport
import com.codeci.ide.ui.navigation.BackAction
import com.codeci.ide.ui.navigation.BackRouter
import com.codeci.ide.ui.navigation.BackState
import com.codeci.ide.ui.theme.CodecTokens
import com.codeci.ide.ui.theme.CodecType
import com.codeci.ide.ui.viewmodels.GuiDisplayStatus
import com.codeci.ide.ui.viewmodels.GuiDisplayViewModel
import com.codeci.ide.ui.viewmodels.GuiRunState
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Phase 107.1 — the display: a window into the X server CodeC started.
 *
 * One Canvas draws the framebuffer at the fit [DisplayScale] chose; every
 * finger goes through [PointerMapping] before it becomes an RFB pointer
 * event, so the pixel under the finger is the pixel the remote application
 * sees. The keyboard is [GuiKeyView]: what it commits goes through the
 * keysym policy, never as raw bytes.
 *
 * Theme roles only (the owner's UI order law: the reskin comes last). Back
 * is the router's: with the keyboard up the platform closes it; otherwise
 * leaving the display ends the run ([onClose]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuiDisplayScreen(
    title: String?,
    port: Int,
    runState: GuiRunState,
    log: List<String>,
    onStop: () -> Unit,
    onClose: () -> Unit,
    viewModel: GuiDisplayViewModel = viewModel(),
) {
    val status by viewModel.status.collectAsState()
    val frame by viewModel.frameTick.collectAsState()
    val image by viewModel.image.collectAsState()
    val density = LocalDensity.current
    val imeDp = WindowInsets.ime.getBottom(density) / density.density

    var sharpScale by rememberSaveable { mutableStateOf(true) }
    var keyboard by remember { mutableStateOf(GuiKeyboardState()) }
    var logOpen by rememberSaveable { mutableStateOf(false) }
    var keyView by remember { mutableStateOf<GuiKeyView?>(null) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(port) { if (port > 0) viewModel.connect(port) }
    DisposableEffect(Unit) {
        onDispose { viewModel.disconnect() }
    }
    BackHandler(enabled = imeDp <= 0f) {
        when (BackRouter.decide(BackState(canPopRoute = true, keyboardVisible = false))) {
            BackAction.PopRoute -> onClose()
            else -> Unit
        }
    }

    val fbWidth = (status as? GuiDisplayStatus.Connected)?.width ?: 1
    val fbHeight = (status as? GuiDisplayStatus.Connected)?.height ?: 1
    val fit: DisplayFit = remember(viewSize, fbWidth, fbHeight, sharpScale) {
        DisplayScale.fit(
            Viewport(viewSize.width, viewSize.height, fbWidth, fbHeight),
            preferInteger = sharpScale,
        )
    }
    // Phase 107.3 — a new view size (rotation, keyboard, split) is a new
    // transform and a reason to ask for every pixel again.
    LaunchedEffect(viewSize) {
        if (viewSize.width > 0 && viewSize.height > 0 && status is GuiDisplayStatus.Connected) {
            viewModel.requestFullUpdate()
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val tracker = remember { PointerTracker() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        title ?: stringResource(R.string.gui_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = {
                        keyboard = GuiKeyboardPolicy.onToggle(keyboard)
                        if (keyboard.shown) keyView?.showIme() else keyView?.hideIme()
                    }) {
                        Icon(
                            Icons.Default.Keyboard,
                            contentDescription = stringResource(R.string.gui_keyboard),
                            tint = if (keyboard.shown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = { sharpScale = !sharpScale }) {
                        Icon(
                            Icons.Default.AspectRatio,
                            contentDescription = stringResource(R.string.gui_integer_scale),
                            tint = if (sharpScale) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = onStop, enabled = runState is GuiRunState.Running || runState is GuiRunState.Starting) {
                        Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.gui_stop))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewSize = it }
            ) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .background(surfaceColor)
                        .pointerInput(fit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (!tracker.begin(down.id.value)) {
                                    // A second finger never drives the pointer (first-pointer rule).
                                    var pressed = true
                                    while (pressed) {
                                        val event = awaitPointerEvent()
                                        pressed = event.changes.any { it.id == down.id && it.pressed }
                                    }
                                    return@awaitEachGesture
                                }
                                down.consume()
                                // A finger on a letterbox bar is not on the
                                // window: no pointer event leaves the surface.
                                val hit = PointerMapping.toFramebuffer(fit, down.position.x, down.position.y)
                                if (hit == null) {
                                    tracker.end(down.id.value)
                                    return@awaitEachGesture
                                }
                                val slop = viewConfiguration.touchSlop
                                val longAt = down.uptimeMillis + PointerButtons.LONG_PRESS_MS
                                var button = PointerButtons.NONE
                                var moved = false
                                // Hover until the finger shows its intent: a tap
                                // clicks on release, a drag presses as it moves,
                                // a hold becomes the right button.
                                var lastPoint = PointerMapping.clampToFramebuffer(fit, down.position.x, down.position.y)
                                viewModel.pointer(PointerButtons.NONE, lastPoint.x, lastPoint.y)
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        val point = PointerMapping.clampToFramebuffer(fit, change.position.x, change.position.y)
                                        if (!moved && (abs(change.position.x - down.position.x) > slop ||
                                                abs(change.position.y - down.position.y) > slop)
                                        ) {
                                            moved = true
                                            if (button == PointerButtons.NONE) button = PointerButtons.LEFT
                                        }
                                        if (button == PointerButtons.NONE && change.uptimeMillis >= longAt) {
                                            button = PointerButtons.RIGHT
                                        }
                                        lastPoint = point
                                        viewModel.pointer(button, point.x, point.y)
                                        if (!change.pressed) {
                                            if (button == PointerButtons.NONE) {
                                                // A tap: the click lands where the finger lifted.
                                                viewModel.pointer(PointerButtons.LEFT, point.x, point.y)
                                                viewModel.pointer(PointerButtons.NONE, point.x, point.y)
                                            }
                                            break
                                        }
                                    }
                                } finally {
                                    tracker.end(down.id.value)
                                    viewModel.pointer(PointerButtons.NONE, lastPoint.x, lastPoint.y)
                                }
                            }
                        }
                ) {
                    // Reading the frame counter HERE (in the draw phase, not in
                    // composition) is what a new frame redraws — and only redraws.
                    val tick = frame
                    val imageNow: ImageBitmap? = image
                    if (tick >= 0L && imageNow != null) {
                        drawImage(
                            image = imageNow,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(fbWidth, fbHeight),
                            dstOffset = IntOffset(fit.offsetX.roundToInt(), fit.offsetY.roundToInt()),
                            dstSize = IntSize(fit.contentWidth.roundToInt(), fit.contentHeight.roundToInt()),
                            filterQuality = if (fit.integerStep) FilterQuality.None else FilterQuality.Medium,
                        )
                    }
                }
                GuiStatusPill(
                    status = status,
                    scale = fit.scale,
                    integerStep = fit.integerStep,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(CodecTokens.Space.S.dp),
                )
                AndroidView(
                    factory = { ctx -> GuiKeyView(ctx) },
                    update = { view ->
                        keyView = view
                        view.onKeys = { actions ->
                            actions.forEach { viewModel.key(it.keysym, it.down) }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp),
                )
            }
            GuiRunStrip(
                runState = runState,
                log = log,
                expanded = logOpen,
                onToggle = { logOpen = !logOpen },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GuiStatusPill(
    status: GuiDisplayStatus,
    scale: Float,
    integerStep: Boolean,
    modifier: Modifier = Modifier,
) {
    val text = when (status) {
        is GuiDisplayStatus.Connecting -> stringResource(R.string.gui_status_connecting)
        is GuiDisplayStatus.Connected -> stringResource(
            R.string.gui_status_connected,
            status.width,
            status.height,
            if (integerStep) "${scale.roundToInt()}" + "×" else String.format(java.util.Locale.US, "%.2f×", scale),
        )
        is GuiDisplayStatus.Disconnected -> stringResource(R.string.gui_status_disconnected, status.reason)
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = CodecTokens.Space.S.dp, vertical = CodecTokens.Space.XS.dp),
        )
    }
}

@Composable
private fun GuiRunStrip(
    runState: GuiRunState,
    log: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val headline = when (runState) {
        is GuiRunState.Idle -> stringResource(R.string.gui_run_starting)
        is GuiRunState.Starting -> stringResource(R.string.gui_run_starting)
        is GuiRunState.Running -> stringResource(R.string.gui_run_running, runState.title)
        is GuiRunState.Ended -> runState.reason
        is GuiRunState.Failed -> runState.reason
    }
    Surface(
        modifier = modifier.clickable(onClick = onToggle),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(horizontal = CodecTokens.Space.M.dp, vertical = CodecTokens.Space.S.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    headline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(CodecTokens.Space.S.dp))
                Text(
                    stringResource(R.string.gui_log_toggle, log.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded && log.isNotEmpty()) {
                Spacer(Modifier.height(CodecTokens.Space.S.dp))
                LazyColumn(Modifier.heightIn(max = 160.dp)) {
                    items(log) { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = CodecType.codeFamily),
                            color = MaterialTheme.colorScheme.onSurface,
                            softWrap = false,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
