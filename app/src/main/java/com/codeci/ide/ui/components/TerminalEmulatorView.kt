package com.codeci.ide.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key as eventKey
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.codeci.ide.R
import com.codeci.ide.ui.editor.DiagnosticSpan
import com.codeci.ide.ui.editor.SourceSpan
import com.codeci.ide.ui.terminal.AltScroll
import com.codeci.ide.ui.terminal.CellFlags
import com.codeci.ide.ui.terminal.CellMetrics
import com.codeci.ide.ui.terminal.SelCell
import com.codeci.ide.ui.terminal.SelHandle
import com.codeci.ide.ui.terminal.SelectionLook
import com.codeci.ide.ui.terminal.SelectionModel
import com.codeci.ide.ui.terminal.TermSelection
import com.codeci.ide.ui.terminal.absoluteLine
import com.codeci.ide.ui.terminal.GlyphSpans
import com.codeci.ide.ui.terminal.MouseEncoding
import com.codeci.ide.ui.terminal.LogicalLines
import com.codeci.ide.ui.terminal.MouseModes
import com.codeci.ide.ui.terminal.PtyWinSize
import com.codeci.ide.ui.terminal.ScrollMath
import com.codeci.ide.ui.terminal.StyleRun
import com.codeci.ide.ui.terminal.TapReach
import com.codeci.ide.ui.terminal.TerminalLine
import com.codeci.ide.ui.terminal.TerminalSnapshot
import com.codeci.ide.ui.terminal.UrlScan
import com.codeci.ide.ui.terminal.XtermColors
import com.codeci.ide.ui.theme.DraculaTerminalTheme
import com.codeci.ide.ui.theme.TerminalThemeColors
import com.codeci.ide.ui.viewmodels.TerminalViewModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Termux-style terminal surface: a Canvas character grid whose cell size is
 * [Paint.measureText("X")] / [Paint.getFontSpacing], matching the PTY
 * cols/rows. Scrollback is [topRow] (0 = live screen, negative = history),
 * the same model as Termux's TerminalView.mTopRow.
 */
private val DefaultBg = Color(0xFF121212)
private const val DefaultFgRgb = 0xE5E5E5
private val CursorColor = Color(0xFF55FF55)

data class GridSelection(
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int
)

fun findUrlAt(text: String, col: Int): String? = UrlScan.at(text, col)

fun findWordBoundaries(text: String, col: Int): Pair<Int, Int> {
    if (text.isEmpty() || col !in text.indices) return col to col
    val isWordChar = { c: Char -> c.isLetterOrDigit() || c == '_' || c == '-' || c == '.' || c == '/' }
    var start = col
    var end = col
    while (start > 0 && isWordChar(text[start - 1])) start--
    while (end < text.length - 1 && isWordChar(text[end + 1])) end++
    return start to end
}

fun openTerminalUrl(context: Context, url: String) {
    // Phase 37 follow-up: the ACTION_VIEW plumbing moved to the app's single
    // launcher (`OpenInBrowser`) so the share row and the terminal cannot drift
    // apart on how a URL is opened; this keeps the terminal's own failure text.
    if (!com.codeci.ide.ui.services.OpenInBrowser.open(context, url)) {
        Toast.makeText(context, "Cannot open URL: $url", Toast.LENGTH_SHORT).show()
    }
}

/** Phase 105.3 — hands [text] to Android's share sheet, or says it could not. */
fun shareTerminalText(context: Context, text: String) {
    val shared = text.isNotBlank() && runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.terminal_share_title))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess
    if (!shared) {
        Toast.makeText(context, context.getString(R.string.terminal_share_failed), Toast.LENGTH_SHORT).show()
    }
}

fun triggerTerminalBellFeedback(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator?.vibrate(
                VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(50)
            }
        }
    } catch (_: Exception) {}
}

@Composable
fun TerminalEmulatorView(
    snapshot: TerminalSnapshot,
    fontSizeSp: Float,
    fontFamily: String = "Monospace",
    theme: TerminalThemeColors = DraculaTerminalTheme,
    onInput: (String) -> Unit,
    onResize: (cols: Int, rows: Int, widthPx: Int, heightPx: Int) -> Unit,
    onFontScale: (Float) -> Unit,
    onPaste: () -> Unit,
    onCopyText: (String) -> Unit,
    cursorSequence: (Char) -> String,
    modifier: Modifier = Modifier,
    bellTrigger: Long = 0L,
    onSelectionChanged: (String?) -> Unit = {},
    /** A long-press just selected something; the screen answers with its tick. */
    onSelectionStarted: () -> Unit = {},
    onUrlClick: (String) -> Unit = {},
    /** Phase 105.3 — the selection menu asked for the list of links. */
    onSelectUrl: () -> Unit = {},
    /**
     * Phase 105.1 — a tap on a `file:line`. Answers true when it opened a real
     * file; otherwise the tap means what it always did.
     */
    onSourceTap: (List<SourceSpan>) -> Boolean = { false },
    /** Phase 19.5: raw mouse-reporting bytes for the running program. */
    onMouseEvent: (String) -> Unit = {},
    /** Phase 19.5: terminal RESET (RIS) from the context menu. */
    onReset: () -> Unit = {},
    /** Re-fires [onResize] when this key changes (e.g. active session id, Phase 7). */
    resizeKey: Any? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var keyView by remember { mutableStateOf<TerminalKeyView?>(null) }

    // Reactive local font size for instant smooth pinch-to-zoom
    var activeFontSizeSp by remember(fontSizeSp) { mutableFloatStateOf(fontSizeSp) }

    // Phase 19.2 device round 2 (2026-08-31): default family is the BUNDLED
    // JetBrains Mono (Medium weight) — Android's stock Droid Sans Mono is
    // light-stroked with wide sidebearings, which the owner saw as "thin,
    // letters far apart, stretched" next to Termux's custom font. Bold runs
    // use the real Bold face so ANSI bold stays distinct from Medium.
    val typeface = remember(fontFamily) {
        when (fontFamily) {
            "JetBrains Mono" ->
                androidx.core.content.res.ResourcesCompat.getFont(
                    context, com.codeci.ide.R.font.jetbrainsmono_medium
                ) ?: Typeface.MONOSPACE
            "Courier" -> Typeface.MONOSPACE
            "Sans Serif" -> Typeface.SANS_SERIF
            "Serif" -> Typeface.SERIF
            else -> Typeface.MONOSPACE
        }
    }
    val boldTypeface = remember(fontFamily, typeface) {
        if (fontFamily == "JetBrains Mono") {
            androidx.core.content.res.ResourcesCompat.getFont(
                context, com.codeci.ide.R.font.jetbrainsmono_bold
            ) ?: Typeface.create(typeface, Typeface.BOLD)
        } else {
            Typeface.create(typeface, Typeface.BOLD)
        }
    }

    // Settled paint for PTY rows/cols sizing (avoids resizing PTY repeatedly
    // during pinch). Phase 19.2: cells are INTEGER pixels — a fractional
    // cellW made (col * cellW) drift across a row and glyphs collide.
    // Device-round fix (2026-08-31): the size is additionally FITTED to the
    // grid (CellMetrics.fitSizeToGrid) so the cell EQUALS the font advance —
    // plain ceil() left up to 1px of slack per letter, which the owner saw
    // as "a noticeable gap between them".
    val settledPaint = remember(fontSizeSp, density, typeface) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = with(density) { fontSizeSp.sp.toPx() }
            configureGridPaint()
        }
    }
    val settledGrid = remember(settledPaint) { fitGridPaint(settledPaint) }
    val settledCellW = settledGrid.cellW
    val settledCellH = settledGrid.cellH

    // Active visual paint for 60fps instant pinch rendering (fitted to the
    // pixel grid exactly like the settled paint).
    val paint = remember(activeFontSizeSp, density, typeface) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = with(density) { activeFontSizeSp.sp.toPx() }
            configureGridPaint()
        }
    }
    // Fit FIRST: fitGridPaint mutates paint.textSize, and boldPaint below
    // copies the fitted paint so bold shares the snapped size and grid.
    val grid = remember(paint) { fitGridPaint(paint) }
    val cellW = grid.cellW
    val cellH = grid.cellH
    val ascent = grid.ascent

    // Real bold face (keeps the monospace advance when available) instead of
    // isFakeBoldText, whose stroke thickening pushes past the cell edge.
    val boldPaint = remember(paint, boldTypeface) {
        android.graphics.Paint(paint).apply {
            // `this.` — the bare name would resolve to an OUTER val, a
            // reassignment error.
            this.typeface = boldTypeface
        }
    }

    // Termux mTopRow: 0 = live screen, negative = scrolled into transcript.
    var topRow by remember { mutableIntStateOf(0) }
    var wheelRemainder by remember { mutableFloatStateOf(0f) }
    // Phase 104.3 — sub-row remainder for the alternate-screen wheel and fling.
    var altScrollRemainder by remember { mutableFloatStateOf(0f) }
    // Phase 19.2 round 3: sub-row scroll remainder (px) for pixel-smooth
    // scrolling — the grid translates by this fraction of a row.
    var scrollSubPx by remember { mutableFloatStateOf(0f) }
    var selection by remember { mutableStateOf<TermSelection?>(null) }
    // Overflow (⋮) menu of the selection toolbar.
    var menu by remember { mutableStateOf(false) }
    // Phase 103.1 — the handle under the finger, and the finger's view point.
    var handleGrab by remember { mutableStateOf<SelHandle?>(null) }
    var handlePoint by remember { mutableStateOf(Offset.Zero) }
    // The knob the finger went down on. It keeps that finger even after the two
    // ends swap roles, so it has to stay composed until the lift.
    var heldKnob by remember { mutableStateOf<SelHandle?>(null) }
    // The word of a long-press whose finger is still down: sliding extends it.
    var pressedWord by remember { mutableStateOf<TermSelection?>(null) }
    // Phase 103.2 — the planned fling, and a scroll pulse that shows the thumb.
    var fling by remember { mutableStateOf<ScrollMath.Fling?>(null) }
    var scrollEpoch by remember { mutableIntStateOf(0) }
    var thumbShown by remember { mutableStateOf(false) }
    val animatorScale = remember { animatorDurationScale(context) }

    var flashAlpha by remember { mutableFloatStateOf(0f) }

    // Reusable glyph batch buffer (Phase 19.2 round 3 run-batching).
    val glyphBatch = remember { StringBuilder(512) }

    // Phase 19.2 round 3: gesture handlers must read the LATEST snapshot at
    // EVENT time. The previous code keyed pointerInput on
    // snapshot.generation / scrollbackCount, which restart the detector on
    // EVERY output frame — mid-output taps were cancelled (keyboard did not
    // pop up) and drags broke when scrollback grew. Reading this state
    // instead keeps the detectors alive across frames.
    var latestSnapshot by remember { mutableStateOf(snapshot) }
    SideEffect { latestSnapshot = snapshot }

    // BEL visual flash + vibration
    LaunchedEffect(bellTrigger) {
        if (bellTrigger > 0L) {
            triggerTerminalBellFeedback(context)
            flashAlpha = 0.35f
            delay(120)
            flashAlpha = 0f
        }
    }

    // The band is made from the theme's text colour: the stored one is close to
    // invisible on three of the four themes (see SelectionLook).
    val selectionBand = remember(theme) {
        SelectionLook.band(theme.backgroundRgb, theme.foregroundRgb, theme.backgroundRgb)
    }

    val minTop = -snapshot.scrollbackCount
    if (topRow < minTop) topRow = minTop
    if (topRow > 0) topRow = 0

    // Parent toolbar copy reads the live selection text. Copy law: the parent
    // gets the selection or null, never a whole-transcript fallback.
    val selectedText = remember(selection, snapshot.generation) {
        selection?.let { SelectionModel.extract(it, snapshot) }?.takeIf { it.isNotEmpty() }
    }
    LaunchedEffect(selectedText) {
        onSelectionChanged(selectedText)
    }

    // Another tab, or a full-screen program, is another buffer: a selection, a
    // scroll position or a fling from the previous one means nothing there.
    LaunchedEffect(resizeKey, snapshot.altScreen) {
        selection = null
        handleGrab = null
        pressedWord = null
        fling = null
        topRow = 0
        scrollSubPx = 0f
    }

    // Selected lines that leave the history (or a cleared buffer) leave the
    // selection too, so Copy never offers text that no longer exists.
    LaunchedEffect(snapshot.generation) {
        selection = selection?.let {
            SelectionModel.clamp(it, snapshot.historyBase, snapshot.absRowOf(snapshot.rows - 1), snapshot.cols)
        }
    }

    // Phase 103.2 — the fling. One plan at a time: a touch sets `fling` to
    // null (see the scroll gesture's onDown), which ends this loop at its
    // next frame. Frame-clock paced, so it is one step per display frame.
    LaunchedEffect(fling) {
        val plan = fling ?: return@LaunchedEffect
        var startNanos = -1L
        var appliedPx = 0f
        while (fling === plan) {
            val frameNanos = withFrameNanos { it }
            if (startNanos < 0L) startNanos = frameNanos
            val elapsedMs = (frameNanos - startNanos) / 1_000_000L
            val travelled = ScrollMath.flingOffset(plan, elapsedMs)
            val snap = latestSnapshot
            var atRail = false
            if (AltScroll.active(snap.altScreen, snap.mouseMode)) {
                // Phase 104.3 — alternate screen: the fling becomes
                // ↑/↓ keys, as the wheel does. There is no local scrollback here.
                val steps = AltScroll.steps(travelled - appliedPx, altScrollRemainder, cellH.toFloat())
                altScrollRemainder = steps.remainderPx
                repeat(kotlin.math.abs(steps.rows)) {
                    onMouseEvent(cursorSequence(if (steps.rows > 0) 'B' else 'A'))
                }
                appliedPx = travelled
            } else {
                val r = ScrollMath.step(
                    subRowPx = scrollSubPx,
                    deltaPx = travelled - appliedPx,
                    cellH = cellH.toFloat(),
                    topRow = topRow,
                    minTop = -snap.scrollbackCount
                )
                appliedPx = travelled
                scrollSubPx = r.subRowPx
                topRow = r.topRow
                scrollEpoch++
                // Stop at the rail the fling is heading for: no overshoot, no idle frames.
                atRail = (plan.totalPx > 0f && r.topRow == 0) ||
                    (plan.totalPx < 0f && r.topRow == -snap.scrollbackCount)
            }
            if (elapsedMs >= plan.durationMs || atRail) break
        }
        val rested = ScrollMath.rest(topRow, scrollSubPx, -latestSnapshot.scrollbackCount)
        topRow = rested.topRow
        scrollSubPx = rested.subRowPx
        if (fling === plan) fling = null
    }

    // Phase 103.2 — the scrollbar thumb is visible while scrolling, then fades.
    LaunchedEffect(scrollEpoch) {
        if (scrollEpoch == 0) return@LaunchedEffect
        thumbShown = true
        delay(900)
        thumbShown = false
    }
    // The view takes no motion spec of its own: it stays off the design-system
    // motion tokens (TerminalChromeTest), and spec constructors live in the
    // theme motion file (MotionWiringTest).
    // The platform default spring fades the thumb; reduced motion (animator
    // scale 0) shows the target at once.
    val thumbTarget = if (thumbShown) 1f else 0f
    val thumbFade by animateFloatAsState(targetValue = thumbTarget, label = "terminalScrollThumb")
    val thumbAlpha = if (animatorScale > 0f) thumbFade else thumbTarget

    // Phase 19.2 round 3: REMOVED the "jump to live on every update" effect —
    // it reset topRow=0 on every output frame, so while output streamed the
    // scrollback fought the user's finger (rubber-banding). Termux semantics:
    // a scrolled-up view STAYS put during output; typed input jumps to live
    // (the onInput path below sets topRow = 0).

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Enter is delivered via the IME TextField as \n → \r. Handling
                // it here as well duplicated the command (main defined twice).
                if (event.eventKey == Key.Enter || event.eventKey == Key.NumPadEnter) {
                    return@onPreviewKeyEvent false
                }
                handleHardwareKey(event.eventKey, event.isCtrlPressed, onInput, cursorSequence)
            }
    ) {
        val ptyCols = CellMetrics.columnsForWidth(with(density) { maxWidth.toPx() }, settledCellW)
        val ptyRows = CellMetrics.rowsForHeight(with(density) { maxHeight.toPx() }, settledCellH)
        // resizeKey (Phase 7): re-apply the grid to the PTY when the *bound
        // session* changes even if the view's own size did not — otherwise a
        // freshly created session keeps the emulator-default 80x24 grid and
        // the cursor drifts (the exact bug class Phase 6.1 closed).
        LaunchedEffect(ptyCols, ptyRows, settledCellW, settledCellH, resizeKey) {
            onResize(
                ptyCols,
                ptyRows,
                PtyWinSize.pixelExtent(ptyCols, settledCellW),
                PtyWinSize.pixelExtent(ptyRows, settledCellH),
            )
        }

        val cols = CellMetrics.columnsForWidth(with(density) { maxWidth.toPx() }, cellW)
        val rows = CellMetrics.rowsForHeight(with(density) { maxHeight.toPx() }, cellH)

        // Phase 103.1 — the handle drag. The finger's point is kept in VIEW
        // pixels and mapped to a buffer cell on every move and every
        // auto-scroll frame, so the selection follows the finger while the
        // content scrolls under it.
        val viewWPx = with(density) { maxWidth.toPx() }
        val viewHPx = with(density) { maxHeight.toPx() }
        val knobPx = with(density) { KnobSize.toPx() }
        val toolbarGap = with(density) { 8.dp.toPx() }
        val thumbWidthPx = with(density) { 4.dp.toPx() }
        val thumbMinPx = with(density) { 32.dp.toPx() }
        var toolbarSize by remember { mutableStateOf(IntSize.Zero) }
        val dragging = handleGrab != null

        fun rowTopPx(screenRow: Int): Float = screenRow * cellH - scrollSubPx

        // A width change (or a reflow, which re-lays the history) makes any
        // buffer-absolute selection point at other text: drop it.
        LaunchedEffect(cols) {
            selection = null
            handleGrab = null
            pressedWord = null
        }

        val applyHandleDrag: () -> Unit = {
            val grab = handleGrab
            val current = selection
            if (grab != null && current != null) {
                val snap = latestSnapshot
                val p = handlePoint
                val cell = SelectionModel.cellAt(
                    x = p.x,
                    y = p.y,
                    cellW = cellW,
                    cellH = cellH,
                    scrollSubPx = scrollSubPx,
                    cols = cols,
                    rows = rows,
                    topRow = topRow,
                    historyBase = snap.historyBase,
                    scrollbackCount = snap.scrollbackCount
                )
                val moved = pressedWord?.let { SelectionModel.extend(it, cell) }
                    ?: SelectionModel.drag(current, grab, cell)
                selection = moved
                handleGrab = moved.active ?: grab
            }
        }

        // Edge auto-scroll while a handle is held in the top/bottom band.
        LaunchedEffect(dragging) {
            while (handleGrab != null) {
                withFrameNanos { }
                val step = SelectionModel.edgeScrollPx(handlePoint.y, viewHPx, cellH)
                if (step != 0f && handleGrab != null) {
                    val snap = latestSnapshot
                    val r = ScrollMath.step(
                        subRowPx = scrollSubPx,
                        deltaPx = step,
                        cellH = cellH.toFloat(),
                        topRow = topRow,
                        minTop = -snap.scrollbackCount
                    )
                    scrollSubPx = r.subRowPx
                    topRow = r.topRow
                    scrollEpoch++
                    applyHandleDrag()
                }
            }
        }

        // Word selection, shared by the long-press and the double-tap.
        val selectWordAt: (Offset) -> Boolean = { pos ->
            val snap = latestSnapshot
            val row = ((pos.y + scrollSubPx) / cellH).toInt().coerceIn(0, rows - 1)
            val col = (pos.x / cellW).toInt().coerceIn(0, cols - 1)
            val abs = snap.absRowOf(topRow + row)
            val line = snap.absoluteLine(abs)
            val (wStart, wEnd) = if (line != null) {
                findWordBoundaries(line.text, col)
            } else col to col
            selection = SelectionModel.begin(abs, wStart, wEnd, snap.altScreen)
            menu = false
            selection != null
        }
        // Phase 105.1 — a tap on `main.py:3` or a traceback line. [y] is in grid
        // pixels; a row is too thin for a finger, so the near rows count too.
        val rowReachPx = with(density) { ((48.dp.toPx() - cellH) / 2f).coerceAtLeast(0f) }
        val openSourceAt: (Float, Int) -> Boolean = { y, col ->
            val snap = latestSnapshot
            TapReach.rows(y, cellH, rowReachPx, rows, cursorRow = snap.cursorY - topRow).any { row ->
                val line = LogicalLines.at(snap, snap.absRowOf(topRow + row), col)
                val spans = line?.let {
                    DiagnosticSpan.candidates(it.text, it.offset, wholeLine = false)
                }.orEmpty()
                spans.isNotEmpty() && onSourceTap(spans)
            }
        }
        // A program that owns the mouse, or the whole screen, gets every tap at
        // once: waiting for a second tap would only delay its clicks.
        val doubleTapSelects = !snapshot.altScreen &&
            snapshot.mouseMode and MouseModes.CAPTURE_MASK == 0
        // True while the finger on the glass is the one that stopped a fling.
        val stoppedFling = remember { booleanArrayOf(false) }

        val sel = selection
        val selectionVisible = sel != null && !snapshot.altScreen

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(cellW, cellH, cols, rows, doubleTapSelects) {
                        detectTapGestures(
                            onDoubleTap = if (doubleTapSelects) {
                                { pos -> selectWordAt(pos) }
                            } else null,
                            onTap = { pos ->
                                val snap = latestSnapshot
                                // Content is translated by -scrollSubPx (see
                                // the draw loop), so map the touch back.
                                val row = ((pos.y + scrollSubPx) / cellH).toInt().coerceIn(0, rows - 1)
                                val col = (pos.x / cellW).toInt().coerceIn(0, cols - 1)
                                if (snap.mouseMode and MouseModes.CAPTURE_MASK != 0) {
                                    // Phase 19.5: the app owns the mouse —
                                    // a tap is a left click at that cell.
                                    val sgr = snap.mouseMode and MouseModes.SGR_EXT != 0
                                    MouseEncoding.press(0, col + 1, row + 1, sgr)?.let(onMouseEvent)
                                    MouseEncoding.release(0, col + 1, row + 1, sgr)?.let(onMouseEvent)
                                    return@detectTapGestures
                                }
                                // A tap that only stopped a fling, or only puts a
                                // selection away, does nothing else.
                                if (stoppedFling[0]) return@detectTapGestures
                                if (selection != null) {
                                    selection = null
                                    return@detectTapGestures
                                }
                                // Phase 105 — read the line the program printed, not
                                // the row it was cut into: a long link or path
                                // continues on the next row.
                                val line = LogicalLines.at(snap, snap.absRowOf(topRow + row), col)
                                val url = line?.let { findUrlAt(it.text, it.offset) }

                                if (url != null) {
                                    onUrlClick(url)
                                } else if (!openSourceAt(pos.y + scrollSubPx, col)) {
                                    keyView?.showIme()
                                }
                            },
                            onLongPress = { pos ->
                                // Phase 103.1: long-press selects the word under the
                                // finger; sliding on extends it, and after the lift
                                // the handles and toolbar take over.
                                if (selectWordAt(pos)) {
                                    pressedWord = selection
                                    onSelectionStarted()
                                }
                            }
                        )
                    }
                    .pointerInput(cellW, cellH, cols, rows) {
                        detectScrollGesture(
                            onDown = {
                                // A touch stops a fling in progress.
                                stoppedFling[0] = fling != null
                                fling = null
                                pressedWord = null
                            },
                            extending = { pressedWord != null },
                            onExtend = { pos ->
                                handleGrab = handleGrab ?: SelHandle.END
                                handlePoint = pos
                                applyHandleDrag()
                            },
                            onEnd = {
                                // Runs on lift AND when the gesture is torn down (the
                                // keyboard resizing the grid), so nothing stays held.
                                if (pressedWord != null) {
                                    pressedWord = null
                                    handleGrab = null
                                }
                                // A pinch or a cancelled drag has no release, but it
                                // must not leave the grid resting between two rows.
                                val rested = ScrollMath.rest(topRow, scrollSubPx, -latestSnapshot.scrollbackCount)
                                topRow = rested.topRow
                                scrollSubPx = rested.subRowPx
                            },
                            onScroll = { dy, x, y ->
                                val snap = latestSnapshot
                                scrollEpoch++
                                if (snap.mouseMode and MouseModes.CAPTURE_MASK != 0) {
                                    // Termux-style touch mapping: while the app
                                    // reports the mouse, swipes act as the
                                    // WHEEL (buttons 64/65), so htop/vim/tmux
                                    // scroll instead of the local scrollback.
                                    wheelRemainder += dy
                                    val units = (wheelRemainder / cellH).toInt()
                                    if (units != 0) {
                                        wheelRemainder -= units * cellH
                                        val sgr = snap.mouseMode and MouseModes.SGR_EXT != 0
                                        val col = (x / cellW).toInt().coerceIn(0, cols - 1)
                                        val row = (y / cellH).toInt().coerceIn(0, rows - 1)
                                        val dir = if (units > 0) MouseEncoding.WHEEL_DOWN else MouseEncoding.WHEEL_UP
                                        repeat(kotlin.math.abs(units)) {
                                            MouseEncoding.wheel(dir, col + 1, row + 1, sgr)?.let(onMouseEvent)
                                        }
                                    }
                                } else if (AltScroll.active(snap.altScreen, snap.mouseMode)) {
                                    // Phase 104.3 — alternate screen: the
                                    // swipe becomes ↑/↓ keys (less, man, and similar).
                                    val steps = AltScroll.steps(dy, altScrollRemainder, cellH.toFloat())
                                    altScrollRemainder = steps.remainderPx
                                    repeat(kotlin.math.abs(steps.rows)) {
                                        onMouseEvent(cursorSequence(if (steps.rows > 0) 'B' else 'A'))
                                    }
                                } else {
                                    // Phase 19.2 round 3: pixel-smooth local
                                    // scrolling — whole rows change topRow,
                                    // the sub-row remainder translates the
                                    // grid (was: whole-row jumps only).
                                    val r = ScrollMath.step(
                                        subRowPx = scrollSubPx,
                                        deltaPx = dy,
                                        cellH = cellH.toFloat(),
                                        topRow = topRow,
                                        minTop = -snap.scrollbackCount
                                    )
                                    scrollSubPx = r.subRowPx
                                    topRow = r.topRow
                                }
                            },
                            onRelease = { velocityPxPerS ->
                                val snap = latestSnapshot
                                if (snap.mouseMode and MouseModes.CAPTURE_MASK == 0) {
                                    // Phase 103.2: the finger has left the glass —
                                    // the sub-row remainder is discarded (whole-row
                                    // rest, Termux), then the release speed flings.
                                    // Web convention: a finger moving up is a
                                    // positive, view-newer velocity.
                                    val rested = ScrollMath.rest(topRow, scrollSubPx, -snap.scrollbackCount)
                                    topRow = rested.topRow
                                    scrollSubPx = rested.subRowPx
                                    ScrollMath.planFling(-velocityPxPerS, animatorScale)?.let { fling = it }
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectSmoothPinch(
                            onZoomChange = { factor ->
                                activeFontSizeSp = (activeFontSizeSp * factor).coerceIn(8f, 32f)
                            },
                            onZoomEnd = {
                                onFontScale(activeFontSizeSp)
                            }
                        )
                    }
            ) {
                drawRect(theme.background)
                // Phase 19.2 round 3: translate by the sub-row scroll
                // remainder (px) so scrolling follows the finger between
                // row boundaries. One extra row on each edge stays ready
                // under the shifted viewport; null lines just skip.
                translate(left = 0f, top = -scrollSubPx) {
                    for (screenY in -1 until rows + 1) {
                        val extY = topRow + screenY
                        val line = snapshot.lineAt(extY) ?: continue
                        val isCursorRow = snapshot.cursorVisible &&
                            topRow == 0 &&
                            extY == snapshot.cursorY
                        drawLine(
                            line = line,
                            y = screenY,
                            cellW = cellW,
                            cellH = cellH,
                            ascent = ascent,
                            paint = paint,
                            boldPaint = boldPaint,
                            cursorX = if (isCursorRow) snapshot.cursorX else -1,
                            selection = selection,
                            band = selectionBand,
                            absRow = snapshot.absRowOf(extY),
                            cols = cols,
                            theme = theme,
                            batch = glyphBatch
                        )
                    }
                }
                // Phase 103.2 — proportional scrollbar thumb, fading after a scroll.
                if (thumbAlpha > 0f) {
                    val thumb = ScrollMath.thumb(
                        trackPx = size.height,
                        scrollbackCount = snapshot.scrollbackCount,
                        rows = rows,
                        topRow = topRow,
                        minLengthPx = thumbMinPx
                    )
                    if (thumb != null) {
                        drawRect(
                            color = theme.cursor.copy(alpha = 0.45f * thumbAlpha),
                            topLeft = Offset(size.width - thumbWidthPx, thumb.offsetPx),
                            size = Size(thumbWidthPx, thumb.lengthPx)
                        )
                    }
                }
            }

            if (flashAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = flashAlpha))
                )
            }

            if (sel != null && selectionVisible) {
                val startRow = SelectionModel.screenRowOf(
                    sel.start.row, snapshot.historyBase, snapshot.scrollbackCount, topRow
                )
                val endRow = SelectionModel.screenRowOf(
                    sel.end.row, snapshot.historyBase, snapshot.scrollbackCount, topRow
                )
                val startAnchorX = SelectionModel.handleAnchorX(SelHandle.START, sel.start, cellW)
                val endAnchorX = SelectionModel.handleAnchorX(SelHandle.END, sel.end, cellW)
                // Each handle's grab point sits inside the cell it marks, so the
                // first move of a drag never jumps the selection by a cell.
                val startPoint = Offset(startAnchorX, rowTopPx(startRow) + cellH / 2f)
                val endPoint = Offset(endAnchorX, rowTopPx(endRow) + cellH / 2f)
                for (knob in SelHandle.entries) {
                    val knobRow = if (knob == SelHandle.START) startRow else endRow
                    val onScreen = knobRow in 0 until rows
                    // Auto-scroll can carry the held knob's row out of view; the
                    // knob stays composed (undrawn) because it owns the finger.
                    if (!onScreen && heldKnob != knob) continue
                    val anchorX = if (knob == SelHandle.START) startAnchorX else endAnchorX
                    key(knob) {
                        SelectionKnob(
                            anchorX = anchorX,
                            rowBottom = (rowTopPx(knobRow) + cellH).coerceIn(0f, (viewHPx - knobPx).coerceAtLeast(0f)),
                            hangsRight = SelectionModel.handleHangsRight(knob, anchorX, knobPx, viewWPx),
                            visible = onScreen,
                            color = theme.cursor,
                            onDragStart = {
                                heldKnob = knob
                                handleGrab = knob
                                handlePoint = if (knob == SelHandle.START) startPoint else endPoint
                            },
                            onDrag = { dx, dy ->
                                handlePoint = Offset(handlePoint.x + dx, handlePoint.y + dy)
                                applyHandleDrag()
                            },
                            onDragEnd = {
                                heldKnob = null
                                handleGrab = null
                            }
                        )
                    }
                }

                // Floating toolbar: above the selection, or below it when there
                // is no room above. Hidden while a handle is being dragged.
                if (!dragging && pressedWord == null) {
                    val above = rowTopPx(startRow) - toolbarSize.height - toolbarGap
                    val below = rowTopPx(endRow) + cellH + knobPx + toolbarGap
                    val rawY = if (above >= 0f) above else below
                    val tx = (startAnchorX - toolbarSize.width / 2f)
                        .coerceIn(0f, (viewWPx - toolbarSize.width).coerceAtLeast(0f))
                    val ty = rawY.coerceIn(0f, (viewHPx - toolbarSize.height).coerceAtLeast(0f))
                    Row(
                        modifier = Modifier
                            .offset { IntOffset(tx.roundToInt(), ty.roundToInt()) }
                            .onSizeChanged { toolbarSize = it }
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                            // A narrow screen or a large font scrolls the bar
                            // instead of pushing its last buttons off the edge.
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TerminalSelectionAction(
                            label = stringResource(R.string.terminal_copy),
                            enabled = selectedText != null
                        ) {
                            // Copy law: writes the selection, or nothing.
                            selectedText?.let(onCopyText)
                            selection = null
                        }
                        TerminalSelectionAction(label = stringResource(R.string.terminal_select_all)) {
                            selection = SelectionModel.selectAll(snapshot)
                        }
                        TerminalSelectionAction(label = stringResource(R.string.terminal_paste)) {
                            selection = null
                            onPaste()
                        }
                        Box {
                            TerminalSelectionAction(label = stringResource(R.string.terminal_more)) { menu = true }
                            DropdownMenu(
                                expanded = menu,
                                onDismissRequest = { menu = false }
                            ) {
                                val selectedUrl = selectedText?.let { findUrlAt(it, 0) }
                                if (selectedUrl != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.terminal_open_url)) },
                                        onClick = {
                                            menu = false
                                            onUrlClick(selectedUrl)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.terminal_copy_all)) },
                                    onClick = {
                                        menu = false
                                        onCopyText(snapshot.transcriptText())
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.terminal_select_url)) },
                                    onClick = {
                                        menu = false
                                        onSelectUrl()
                                    }
                                )
                                // Phase 105.3 — the selection or nothing, like Copy.
                                // The whole transcript has its own, named entry.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.terminal_share)) },
                                    enabled = selectedText != null,
                                    onClick = {
                                        menu = false
                                        selectedText?.let { shareTerminalText(context, it) }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.terminal_reset)) },
                                    onClick = {
                                        menu = false
                                        onReset()
                                    }
                                )
                            }
                        }
                        TerminalSelectionAction(
                            label = "✕",
                            description = stringResource(R.string.terminal_clear_selection)
                        ) {
                            selection = null
                        }
                    }
                }
            }
        }

        AndroidView(
            factory = { ctx -> TerminalKeyView(ctx) },
            update = { view ->
                if (keyView !== view) keyView = view
                view.onInput = { text ->
                    if (text.isNotEmpty()) {
                        selection = null
                        topRow = 0
                        onInput(text)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
        )
        LaunchedEffect(keyView) {
            keyView?.post { keyView?.showIme() }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLine(
    line: TerminalLine,
    y: Int,
    cellW: Int,
    cellH: Int,
    ascent: Float,
    paint: android.graphics.Paint,
    boldPaint: android.graphics.Paint,
    cursorX: Int,
    selection: TermSelection?,
    band: SelectionLook.Band,
    absRow: Long,
    cols: Int,
    theme: TerminalThemeColors,
    batch: StringBuilder
) {
    val text = line.text
    val runs = if (line.runs.isEmpty()) {
        listOf(StyleRun(0, text.length, XtermColors.COLOR_DEFAULT_FG, XtermColors.COLOR_DEFAULT_BG, 0))
    } else {
        line.runs
    }
    // Phase 103.1: the selection is stored in buffer-absolute rows, so this
    // row's span is the same text no matter how far the output has scrolled.
    // The band goes UNDER the glyphs, which keep their own colours.
    val span = selection?.let { SelectionModel.spanOnRow(it, absRow, cols) }
    fun drawBand(from: Int, until: Int, look: SelectionLook.Band) {
        if (from >= until) return
        drawRect(
            color = packedColor(look.rgb).copy(alpha = look.alpha),
            topLeft = Offset(CellMetrics.columnX(from, cellW).toFloat(), CellMetrics.rowY(y, cellH).toFloat()),
            size = Size((until - from) * cellW.toFloat(), cellH.toFloat())
        )
    }
    if (span != null) drawBand(span.first, span.last + 1, band)
    for (run in runs) {
        val start = run.start.coerceIn(0, cols)
        val end = run.end.coerceIn(start, cols)
        if (start >= end) continue
        val bold = run.flags and CellFlags.BOLD != 0
        val inverse = run.flags and CellFlags.INVERSE != 0
        val invisible = run.flags and CellFlags.INVISIBLE != 0
        val fgRgb = XtermColors.toRgb(run.fg, theme.foregroundRgb, bold)
        val bgRgb = XtermColors.toRgb(run.bg, theme.backgroundRgb, false)
        val drawFg = if (inverse) bgRgb else fgRgb
        val drawBg = if (inverse) fgRgb else bgRgb
        if (drawBg != theme.backgroundRgb) {
            drawRect(
                color = packedColor(drawBg),
                topLeft = Offset(CellMetrics.columnX(start, cellW).toFloat(), CellMetrics.rowY(y, cellH).toFloat()),
                size = Size(((end - start) * cellW).toFloat(), cellH.toFloat())
            )
            // These cells painted over the band; give them one that shows on them.
            if (span != null) {
                drawBand(
                    maxOf(start, span.first),
                    minOf(end, span.last + 1),
                    SelectionLook.band(drawBg, theme.foregroundRgb, theme.backgroundRgb)
                )
            }
        }
        if (invisible) continue
        val sliceEnd = end.coerceAtMost(text.length)
        val sliceStart = start.coerceAtMost(text.length)
        if (sliceStart >= sliceEnd) continue
        val glyphPaint = if (bold) boldPaint else paint
        glyphPaint.color = (0xFF000000.toInt()) or drawFg
        glyphPaint.isUnderlineText = run.flags and CellFlags.UNDERLINE != 0

        // Phase 19.2: glyphs sit at exact INTEGER cell origins — no drift,
        // no collisions. Phase 19.4: draws the base+marks CLUSTER when
        // present and gives a double-width lead cell a two-cell slot.
        // Phase 19.2 round 3 (owner: "terminal feels lagging"): the snapped
        // grid makes the font's advance EQUAL cellW, so consecutive PLAIN
        // columns are drawn as ONE drawText (identical positions) — a full
        // 70x37 screen drops from ~2600 measure+draw native call pairs per
        // frame to a handful per style run. Cluster, wide and non-ASCII
        // (fallback-font) cells still draw individually with the squeeze
        // guard; all-space spans draw nothing at all.
        val clusters = line.clusters
        val baseline = CellMetrics.rowY(y, cellH) - ascent
        val wideRun = run.flags and (CellFlags.WIDE_LEAD or CellFlags.WIDE_CONT) != 0
        drawIntoCanvas { canvas ->
            var batchStart = -1
            var batchInk = false
            fun flushBatch() {
                if (batchStart >= 0 && batchInk) {
                    canvas.nativeCanvas.drawText(
                        batch, 0, batch.length,
                        CellMetrics.columnX(batchStart, cellW).toFloat(), baseline, glyphPaint
                    )
                }
                batch.setLength(0)
                batchStart = -1
                batchInk = false
            }
            var charCol = sliceStart
            while (charCol < sliceEnd) {
                if (wideRun) {
                    // Homogeneous wide run — per-cell path (two-cell slots).
                    val glyph = clusters?.get(charCol) ?: text[charCol].toString()
                    if (glyph.isNotEmpty() && glyph != " ") {
                        val wide = run.flags and CellFlags.WIDE_LEAD != 0 && charCol < cols - 1
                        val slot = if (wide) cellW * 2 else cellW
                        val x = CellMetrics.columnX(charCol, cellW).toFloat()
                        val advance = glyphPaint.measureText(glyph)
                        if (advance > slot) {
                            val savedScale = glyphPaint.textScaleX
                            glyphPaint.textScaleX = savedScale * (slot / advance)
                            canvas.nativeCanvas.drawText(glyph, x, baseline, glyphPaint)
                            glyphPaint.textScaleX = savedScale
                        } else {
                            canvas.nativeCanvas.drawText(glyph, x, baseline, glyphPaint)
                        }
                    }
                    charCol++
                } else {
                    val span = GlyphSpans.spanLength(text, clusters, charCol, sliceEnd)
                    if (span > 0) {
                        if (batchStart < 0) batchStart = charCol
                        for (k in 0 until span) {
                            val c = text[charCol + k]
                            if (c != ' ') batchInk = true
                            batch.append(c)
                        }
                        charCol += span
                    } else {
                        // Special column (cluster / non-ASCII): flush first
                        // so the batch never bridges over this cell.
                        flushBatch()
                        val glyph = clusters?.get(charCol) ?: text[charCol].toString()
                        if (glyph.isNotEmpty() && glyph != " ") {
                            val x = CellMetrics.columnX(charCol, cellW).toFloat()
                            val advance = glyphPaint.measureText(glyph)
                            if (advance > cellW) {
                                val savedScale = glyphPaint.textScaleX
                                glyphPaint.textScaleX = savedScale * (cellW / advance)
                                canvas.nativeCanvas.drawText(glyph, x, baseline, glyphPaint)
                                glyphPaint.textScaleX = savedScale
                            } else {
                                canvas.nativeCanvas.drawText(glyph, x, baseline, glyphPaint)
                            }
                        }
                        charCol++
                    }
                }
            }
            flushBatch()
        }
    }
    if (cursorX in 0 until cols) {
        drawRect(
            color = theme.cursor.copy(alpha = 0.7f),
            topLeft = Offset(CellMetrics.columnX(cursorX, cellW).toFloat(), CellMetrics.rowY(y, cellH).toFloat()),
            size = Size(cellW.toFloat(), cellH.toFloat())
        )
    }
}

/**
 * Phase 19.2 grid paint hygiene: no letter spacing or horizontal scaling of
 * the font's own advances (they must equal the integer cell), subpixel
 * positioning for crisp small text.
 */
private fun android.graphics.Paint.configureGridPaint() {
    letterSpacing = 0f
    textScaleX = 1f
    isSubpixelText = true
}

/** Integer grid metrics of an already-configured paint (Phase 19.2). */
private class GridFit(val cellW: Int, val cellH: Int, val ascent: Float)

/**
 * Phase 19.2 device-round fix: snap [paint]'s textSize so its monospace
 * advance is a whole pixel (CellMetrics.fitSizeToGrid), then derive the
 * integer grid from it. Afterwards cellW EQUALS the font's own advance —
 * the previous ceil() added up to a full pixel of tracking per letter
 * ("letters have a noticeable gap between them", owner device report
 * 2026-08-31).
 */
private fun fitGridPaint(paint: android.graphics.Paint): GridFit {
    val fit = CellMetrics.fitSizeToGrid(paint.textSize) { size ->
        val saved = paint.textSize
        paint.textSize = size
        val advance = paint.measureText("MMMMMMMMMM") / 10f
        paint.textSize = saved
        advance
    }
    paint.textSize = fit.textSizePx
    return GridFit(
        cellW = fit.cellWidthPx,
        cellH = CellMetrics.cellHeightPx(paint.fontSpacing, CellMetrics.TERMINAL_LINE_FACTOR),
        ascent = paint.fontMetrics.ascent
    )
}

private fun packedColor(packed: Int): Color = Color(
    red = (packed shr 16) and 0xFF,
    green = (packed shr 8) and 0xFF,
    blue = packed and 0xFF
)

private fun GridSelection.normalized(): GridSelection {
    val aFirst = y1 < y2 || (y1 == y2 && x1 <= x2)
    return if (aFirst) this else GridSelection(x2, y2, x1, y1)
}

/**
 * Copy text for a legacy extended-Y [GridSelection] (0 = top live row,
 * negative = history). Phase 103.1: delegates to [SelectionModel.extract], the
 * one extractor, so soft-wrapped rows join here exactly as they do on screen.
 */
fun TerminalSnapshot.selectedText(sel: GridSelection): String {
    val n = sel.normalized()
    val start = SelCell(absRowOf(n.y1), n.x1.coerceAtLeast(0))
    val end = SelCell(absRowOf(n.y2), n.x2.coerceAtLeast(0))
    return SelectionModel.extract(TermSelection(start, end), this)
}

/**
 * Transcript row for an extended Y coordinate (0 = top live row, negative =
 * scrolled into history) without concatenating the two lists.
 */
fun TerminalSnapshot.lineAt(extY: Int): TerminalLine? {
    val idx = scrollbackCount + extY
    if (idx < 0) return null
    return if (idx < scrollbackLines.size) {
        scrollbackLines[idx]
    } else {
        val live = idx - scrollbackLines.size
        if (live in lines.indices) lines[live] else null
    }
}

/**
 * Phase 103.1/103.2 — one-finger gesture on the grid. Reports a touch-down
 * ([onDown]), the finger's vertical travel while it scrolls ([onScroll], the
 * web-convention delta is the negated finger motion) and, on lift, the release
 * speed in px/s, finger-motion convention ([onRelease]).
 *
 * A finger only starts to scroll after the platform's touch slop. Claiming the
 * gesture at the first pixel cancelled the tap and the long-press beside it, and
 * no real finger holds still to the pixel: that is why selecting by long-press
 * failed so often on a phone.
 *
 * Once a long-press has selected a word ([extending]) the same finger extends it
 * ([onExtend]) instead of scrolling. [onEnd] always runs, also when the gesture
 * is cancelled. A second finger is a pinch, which is not ours.
 */
private suspend fun PointerInputScope.detectScrollGesture(
    onDown: () -> Unit,
    extending: () -> Boolean,
    onExtend: (Offset) -> Unit,
    onEnd: () -> Unit,
    onScroll: (Float, Float, Float) -> Unit,
    onRelease: (Float) -> Unit
) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        try {
            val down = awaitFirstDown(requireUnconsumed = false)
            onDown()
            var last = down.position
            var moved = false
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.count { it.pressed } > 1) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (moved && !extending()) {
                        tracker.addPosition(change.uptimeMillis, change.position)
                        onRelease(tracker.calculateVelocity().y)
                    }
                    break
                }
                tracker.addPosition(change.uptimeMillis, change.position)
                if (!moved) {
                    if ((change.position - down.position).getDistance() <= slop) continue
                    moved = true
                    last = change.position
                    // Starting from here, not from the press, avoids a slop-sized jump.
                    if (!extending()) {
                        change.consume()
                        continue
                    }
                }
                if (extending()) {
                    onExtend(change.position)
                } else {
                    onScroll(last.y - change.position.y, change.position.x, change.position.y)
                    last = change.position
                }
                change.consume()
            }
        } finally {
            onEnd()
        }
    }
}

/** Side of a selection knob; the touch target around it is 48 dp. */
private val KnobSize = 20.dp

/** How far the touch target reaches past the knob's text corner. */
private val KnobReach = 8.dp

/**
 * Phase 103.1 — one selection handle: a teardrop whose square corner touches the
 * end of the selected text ([anchorX], [rowBottom]), as Android's own handles do,
 * inside a 48 dp touch target that leans away from the text.
 */
@Composable
private fun SelectionKnob(
    anchorX: Float,
    rowBottom: Float,
    hangsRight: Boolean,
    visible: Boolean,
    color: Color,
    onDragStart: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val density = LocalDensity.current
    val touchPx = with(density) { 48.dp.toPx() }
    val reachPx = with(density) { KnobReach.toPx() }
    val currentStart by rememberUpdatedState(onDragStart)
    val currentDrag by rememberUpdatedState(onDrag)
    val currentEnd by rememberUpdatedState(onDragEnd)
    val held = remember { booleanArrayOf(false) }
    // A knob removed under the finger gets no drag end from the detector, and a
    // drag that never ends would hide the toolbar for good.
    DisposableEffect(Unit) {
        onDispose { if (held[0]) currentEnd() }
    }
    Box(
        modifier = Modifier
            .offset {
                val left = if (hangsRight) anchorX - reachPx else anchorX + reachPx - touchPx
                IntOffset(left.roundToInt(), (rowBottom - reachPx).roundToInt())
            }
            .size(48.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        held[0] = true
                        currentStart()
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        currentDrag(amount.x, amount.y)
                    },
                    onDragEnd = {
                        held[0] = false
                        currentEnd()
                    },
                    onDragCancel = {
                        held[0] = false
                        currentEnd()
                    }
                )
            },
        contentAlignment = if (hangsRight) Alignment.TopStart else Alignment.TopEnd
    ) {
        if (visible) {
            val round = KnobSize / 2
            Box(
                modifier = Modifier
                    .padding(KnobReach)
                    .size(KnobSize)
                    .background(
                        color,
                        if (hangsRight) RoundedCornerShape(0.dp, round, round, round)
                        else RoundedCornerShape(round, 0.dp, round, round)
                    )
            )
        }
    }
}

/** A selection-toolbar action: at least 48 dp tall, greyed when disabled. */
@Composable
private fun TerminalSelectionAction(
    label: String,
    enabled: Boolean = true,
    description: String = label,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 10.dp),
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = description }
    ) {
        Text(label, maxLines = 1)
    }
}

/**
 * The platform's animator duration scale (0 = animations off). Read once per
 * composition; fling and the thumb fade degrade to instant when it is 0.
 */
private fun animatorDurationScale(context: Context): Float = try {
    android.provider.Settings.Global.getFloat(
        context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
} catch (_: Exception) {
    1f
}

private suspend fun PointerInputScope.detectSmoothPinch(
    onZoomChange: (Float) -> Unit,
    onZoomEnd: () -> Unit
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var lastDistance = 0f
        var didPinch = false
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) {
                if (didPinch) {
                    onZoomEnd()
                }
                break
            }
            if (pressed.size >= 2) {
                val distance = (pressed[0].position - pressed[1].position).getDistance()
                if (lastDistance > 0f && distance > 0f) {
                    val factor = distance / lastDistance
                    if (factor in 0.6f..1.4f) {
                        onZoomChange(factor)
                        didPinch = true
                    }
                }
                lastDistance = distance
                pressed.forEach { it.consume() }
            } else {
                lastDistance = 0f
            }
        }
    }
}

private fun handleHardwareKey(
    key: Key,
    ctrl: Boolean,
    onInput: (String) -> Unit,
    cursorSequence: (Char) -> String
): Boolean {
    when (key) {
        Key.Backspace -> {
            onInput("\u007f")
            return true
        }
        Key.Tab -> {
            onInput("\t")
            return true
        }
        Key.Escape -> {
            onInput("\u001b")
            return true
        }
        Key.DirectionUp -> {
            onInput(if (ctrl) "\u001b[1;5A" else cursorSequence('A'))
            return true
        }
        Key.DirectionDown -> {
            onInput(if (ctrl) "\u001b[1;5B" else cursorSequence('B'))
            return true
        }
        Key.DirectionRight -> {
            onInput(if (ctrl) "\u001b[1;5C" else cursorSequence('C'))
            return true
        }
        Key.DirectionLeft -> {
            onInput(if (ctrl) "\u001b[1;5D" else cursorSequence('D'))
            return true
        }
        Key.MoveHome, Key.Home -> {
            onInput("\u001b[H")
            return true
        }
        Key.MoveEnd -> {
            onInput("\u001b[F")
            return true
        }
        Key.PageUp -> {
            onInput("\u001b[5~")
            return true
        }
        Key.PageDown -> {
            onInput("\u001b[6~")
            return true
        }
        else -> {
            if (ctrl) {
                val name = key.toString().substringAfter("Key:").trim()
                val ch = name.singleOrNull()?.lowercaseChar()
                if (ch != null) {
                    onInput(TerminalViewModel.ctrl(ch).toString())
                    return true
                }
            }
            return false
        }
    }
}
