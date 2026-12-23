package com.codeci.ide.ui.editor.sora

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.viewinterop.AndroidView
import com.codeci.ide.ui.editor.AcceptGranularity
import com.codeci.ide.ui.editor.CaretBlinkPolicy
import com.codeci.ide.ui.editor.CaretVisibilityPolicy
import com.codeci.ide.ui.editor.EditorFileLimits
import com.codeci.ide.ui.editor.EditorViewport
import com.codeci.ide.ui.editor.GhostState
import com.codeci.ide.ui.editor.IncrementalEdit
import com.codeci.ide.ui.viewmodels.CompletionModel
import com.codeci.ide.ui.theme.CodecPalette
import com.codeci.ide.ui.viewmodels.EditorViewModel
import io.github.rosemoe.sora.event.EventReceiver
import io.github.rosemoe.sora.event.InlayHintClickEvent
import io.github.rosemoe.sora.event.ScrollEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.lang.styling.inlayHint.InlayHintsContainer
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.text.ContentListener
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import io.github.rosemoe.sora.widget.style.builtin.HandleStyleDrop
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Phase 25.2 — the two-way bridge between sora's [CodeEditor] and the
 * `EditorViewModel` (whose `codeText: TextFieldValue` stays THE source of
 * truth for tabs, dirty flags, autosave, undo, find/replace, keys strip,
 * completions and the status readout).
 *
 * Sora → VM: a [ContentListener] pushes the new text + selection after every
 * sora edit (`viewModel.updateCode` — the SAME entry point the old
 * `BasicTextField.onValueChange` used, so undo recording, dirty computation,
 * autosave scheduling and the decoration pipeline behave exactly as before).
 * A [SelectionChangeEvent] subscription keeps the caret synced for
 * selection-only moves (taps, handles — no content listener fires there).
 * Both paths run through `syncedText`, the string snapshot we know sora
 * already holds, so selection pushes never re-copy the buffer.
 *
 * VM → Sora: on every recomposition the host compares the VM text with the
 * snapshot; a difference means the change came from OUTSIDE the surface
 * (tab switch, undo/redo, find/replace, formatter, keys strip, quick fix,
 * completion insert) and is replayed into sora as ONE batch edit. Typing
 * echoes back from the VM with the SAME string instance the listener pushed,
 * which the reference-equality fast path skips — zero work per keystroke.
 *
 * Sora's own undo stack is DISABLED: the VM's per-tab `EditorUndoManager`
 * stays canonical (strip buttons + hardware Ctrl+Z, handled by the screen),
 * which is also what keeps "undo survives tab switch" true.
 */
@Composable
fun SoraEditorHost(
    editor: CodeEditor,
    viewModel: EditorViewModel,
    language: com.codeci.ide.ui.utils.LanguageType,
    theme: com.codeci.ide.ui.theme.EditorThemeType,
    fontSizeSp: Float,
    fontFamily: FontFamily,
    tabSize: Int,
    wordWrap: Boolean,
    showLineNumbers: Boolean,
    modifier: Modifier = Modifier,
    // Phase 29 — the file's own name: disambiguates buckets whose extensions
    // map to different TextMate grammars (.ts → source.ts, .tsx → source.tsx).
    fileName: String? = null,
    // ---- Phase 27 wiring (ghost + gated panel) ----
    completionModel: CompletionModel = CompletionModel.EMPTY,
    completionMasterOn: Boolean = true,
    ghostEnabled: Boolean = true,
    ghostPanelEnabled: Boolean = true,
    /** Ghost text ARGB (comment color @ 38% — G5) from the active theme. */
    ghostColorArgb: Int = 0x5575715E,
    /**
     * Phase 69.2 — the suggestion BOX behind the ghost (comment color at 18 %
     * over the editor background). The owner could read the dim text as their
     * own typing ("the ghost suggestions text are way too real"); the box is
     * the cue that says "a suggestion", the way sora's own inlay hints look.
     */
    ghostChipArgb: Int = 0x2E75715E,
    onBrowseVisibilityChanged: (Boolean) -> Unit = {},
    // ---- Phase 48 — the viewport rescroll (PART_48_1) ----
    // The chrome facts around the box. [CaretVisibilityPolicy] decides on
    // the box's HEIGHT (the effect); these booleans are the causes, carried
    // so the snapshot struct is honest (and normalised() can pin the
    // CodeC-Keys/IME exclusivity EditorScreen guarantees).
    imeVisible: Boolean = false,
    codecKeysVisible: Boolean = false,
    stripVisible: Boolean = true,
    outputExpanded: Boolean = false,
    statusVisible: Boolean = true
) {
    val codeText by viewModel.codeText.collectAsState()
    val caretPlaced by viewModel.caretPlaced.collectAsState()
    val cursorPos by viewModel.cursorPos.collectAsState()

    // One-time editor configuration: ONLY what has no reactive effect below.
    // Everything keyed (language/scheme/size/font/tab/wrap/line numbers) is
    // applied by exactly ONE LaunchedEffect — setting them twice makes sora
    // destroy + rebuild the analyzer/scheme at startup for nothing.
    // Phase 57.2 — the caret's drop handle. sora already draws an INSERT handle
    // (`EditorRenderer`: `getInsertHandleDescriptor()` → `handleStyle.draw`), so
    // this is NOT a second caret stacked on the editor — it is the style that
    // drawing uses. sora ships `HandleStyleSideDrop` as the default and
    // `HandleStyleDrop` as the reference's tear-drop; the colour comes from the
    // scheme's `SELECTION_HANDLE` (set with the theme, below). The glyph is
    // draggable through sora's own touch path (`holdInsertHandle`), which is why
    // no overlay is needed here.
    val hostContext = androidx.compose.ui.platform.LocalContext.current
    val completionBits = remember(editor) {
        editor.apply {
            setSelectionHandleStyle(HandleStyleDrop(hostContext))
            setUndoEnabled(false) // VM EditorUndoManager is canonical
            // Phase 75.1 — the owner's Backspace law: one space per press.
            // `deleteEmptyLineFast` is ON in sora by default and answers a
            // single Backspace on a line that holds nothing but indentation
            // with "the whole indent, plus the line break" — the reported
            // "backspace at the indentation of a for loop jumps back by the
            // whole indent". `deleteMultiSpaces` is pinned to its one-space
            // value so a future default can never turn one press into a
            // tab-width erase. What an IME asks for by itself is corrected in
            // the buffer instead (SmartTyping.handleIndentBackspace), so this
            // stays a preference about sora's own behaviour, nothing more.
            props.deleteEmptyLineFast = false
            props.deleteMultiSpaces = 1
            // Phase 75.2 — make the indentation itself visible. The owner's
            // ask (*"user can't line up the space/indenting between lines so
            // add some line type some thing that indicates each Indentation"*)
            // is a SEEING problem before it is a typing problem: at 16 sp on a
            // phone four spaces and eight spaces look like blank. sora paints a
            // dot per whitespace character, LEADING-only so code lines are not
            // speckled, plus the empty-line case so a blank line that carries an
            // indent (exactly the line auto-indent leaves behind) shows where it
            // sits. This is the editor's own drawing pass — no overlay, no
            // second text layout, nothing for the typing routes to keep in step.
            setNonPrintablePaintingFlags(
                CodeEditor.FLAG_DRAW_WHITESPACE_LEADING or
                    CodeEditor.FLAG_DRAW_WHITESPACE_FOR_EMPTY_LINE
            )
            // Phase 35.3 — disable sora's animated cursor travel. The blink
            // period is switched to solid only during active typing below.
            setCursorAnimationEnabled(false)
            setCursorBlinkPeriod(CaretBlinkPolicy.REARM_AFTER_MS.toInt())
            // Phase 27.2/27.3 — swap the completion window for the gated
            // browse-mode one BEFORE any completion could auto-fire, and
            // register the ghost renderer (type "codec.ghost").
            replaceComponent(
                EditorAutoCompletion::class.java,
                CodeCCompletionComponent(editor)
            )
            registerInlayHintRenderer(GhostHintRenderer(ghostColorArgb, ghostChipArgb))
        }
        editor.getComponent(EditorAutoCompletion::class.java) as CodeCCompletionComponent to
            (editor.getInlayHintRendererForType(GhostInlayHint.TYPE_NAME) as GhostHintRenderer)
    }
    val completionComponent = completionBits.first
    val ghostHintRenderer = completionBits.second

    // Phase 27 — master switch: the WHOLE completion chrome off means the
    // component is disabled as well (27.3 invariant 4: zero residual chrome).
    LaunchedEffect(completionMasterOn) {
        completionComponent.masterEnabled = completionMasterOn
        completionComponent.setEnabled(completionMasterOn)
        if (!completionMasterOn) editor.setInlayHints(null)
    }
    LaunchedEffect(ghostColorArgb, ghostChipArgb) {
        ghostHintRenderer.ghostColorArgb = ghostColorArgb
        ghostHintRenderer.chipColorArgb = ghostChipArgb
        editor.invalidate()
    }
    // Compose-facing mirror of the real panel visibility (drives the policy
    // surface; never claims PANEL while nothing is on screen).
    val browseVisibilityCallback = androidx.compose.runtime.rememberUpdatedState(onBrowseVisibilityChanged)
    // Host-local mirror of panel browse: while the panel floats, the ghost
    // does NOT paint behind it (one owning surface at a time — 27.3).
    var browsingActive by remember { mutableStateOf(false) }
    LaunchedEffect(completionComponent) {
        completionComponent.onBrowseVisibility = { visible ->
            browsingActive = visible
            browseVisibilityCallback.value(visible)
        }
    }
    // "⌄ more" → browse mode (screen button → VM request flow → here).
    LaunchedEffect(completionComponent, ghostPanelEnabled, completionMasterOn) {
        if (ghostPanelEnabled && completionMasterOn) {
            viewModel.completionPanelRequests.collect {
                completionComponent.browseNow()
            }
        }
    }

    // Phase 27.1 — the ghost: an inlay hint at the caret (sora line/column
    // are 0-based; cursorPos is 1-based). Cleared on every Hidden state —
    // including the instant shrink/clear path. (Composing is NOT a clear
    // trigger — soft-IME word composition would keep the ghost permanently
    // hidden on phones; see the device-round note below.)
    // Deduped: repeated null-application per caret move stays free.
    val lastAppliedGhost = remember(editor) { arrayOf<String?>(null) }
    LaunchedEffect(
        completionModel.ghost, cursorPos.line, cursorPos.column,
        ghostEnabled, completionMasterOn, browsingActive, caretPlaced
    ) {
        val ghost = completionModel.ghost
        if (caretPlaced && ghost is GhostState.Visible && ghostEnabled && completionMasterOn &&
            !browsingActive
        ) {
            runCatching {
                val lineCount = editor.text.lineCount
                val line = (cursorPos.line - 1).coerceIn(0, (lineCount - 1).coerceAtLeast(0))
                val column = (cursorPos.column - 1).coerceIn(0, editor.text.getColumnCount(line))
                val key = "$line:$column:${ghost.suffix}"
                if (key != lastAppliedGhost[0]) {
                    val container = InlayHintsContainer()
                    container.add(GhostInlayHint(line, column, ghost.suffix))
                    editor.setInlayHints(container)
                    lastAppliedGhost[0] = key
                }
            }.onFailure { editor.setInlayHints(null); lastAppliedGhost[0] = null }
        } else if (lastAppliedGhost[0] != null) {
            editor.setInlayHints(null)
            lastAppliedGhost[0] = null
        }
    }

    // Phase 35.4 — no insertion caret or forced caret scroll on open. A tap
    // focuses sora naturally; a CodeC Keys press marks the state placed and
    // this effect restores focus so the caret is visible beside the edit.
    LaunchedEffect(caretPlaced) {
        if (caretPlaced) {
            if (!editor.hasFocus()) editor.requestFocus()
            editor.setCursorBlinkPeriod(CaretBlinkPolicy.REARM_AFTER_MS.toInt())
        } else {
            editor.clearFocus()
            editor.setCursorBlinkPeriod(0)
        }
    }

    // Phase 35.3 — set a solid caret for the active input burst, then let
    // sora's normal blink resume after the settle window. This is keyed by the
    // buffer text, not selection replay, so taps do not restart the animation.
    val lastTypingText = remember(editor) { arrayOf<String?>(null) }
    LaunchedEffect(codeText.text, caretPlaced) {
        val previous = lastTypingText[0]
        lastTypingText[0] = codeText.text
        if (!caretPlaced || previous == null || previous == codeText.text) return@LaunchedEffect
        editor.setCursorBlinkPeriod(0)
        delay(CaretBlinkPolicy.REARM_AFTER_MS)
        if (caretPlaced && lastTypingText[0] == codeText.text) {
            editor.setCursorBlinkPeriod(CaretBlinkPolicy.REARM_AFTER_MS.toInt())
        }
    }

    // Reactive settings/context.
    // Phase 29 — the context the TextMate registries read assets through.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    // Crash #123 — a very large file, or one with a very long line, is shown
    // without colours: analysing it is what ran the app out of memory.
    val tooHeavyToHighlight = remember(codeText.text) {
        EditorFileLimits.tooHeavyToHighlight(codeText.text)
    }
    LaunchedEffect(language, fileName, tooHeavyToHighlight) {
        if (tooHeavyToHighlight) {
            val plain = CodeCLanguage.createPlain(language, fileName)
            plain.indentStepSpaces = editor.tabWidth
            editor.setEditorLanguage(plain)
            return@LaunchedEffect
        }
        // Phase 29 — the analyzer is sora TextMate (VS Code grammars). Init
        // + grammar loading (already parsed by the warm-up thread, or parsed
        // here on the very first open of an unwarmed language) happen OFF
        // the main thread; only the view call below runs on main.
        // createLanguage() holds the same lock as grammar loading — the
        // analyzer registers itself with the theme registry on construction
        // and must not race the warm-up thread or a theme switch (device
        // CME crash, 2026-09-06).
        val lang = withContext(Dispatchers.Default) {
            TextMateSupport.ensureInitialized(appContext)
            // Phase 30.1 — the snippet packs ride the same off-main hop: the
            // first completion for this language then hits a warm cache
            // instead of parsing pack JSON on the completion thread.
            com.codeci.ide.ui.editor.snippets.SnippetLibrary.warmUp(appContext, listOf(language))
            TextMateSupport.createLanguage(language, fileName)
        }
        // Phase 75.1 — sora asks the LANGUAGE for the indent delta, in spaces,
        // and the editor's own tab width is the number the VM rule is given per
        // call. A fresh language must therefore start on the current width, or
        // the IME route and the CodeC Keys route would indent by different
        // amounts on a file opened after a Settings change.
        lang.indentStepSpaces = editor.tabWidth
        // Fresh Language per editor (sora: one language instance serves one editor).
        editor.setEditorLanguage(lang)
    }
    LaunchedEffect(theme) {
        // Phase 29 — the scheme resolves TextMate token scopes through the
        // active theme asset (vscode-dark-plus / monokai / dracula /
        // github-dark). Init runs off-main (it may still be behind the
        // warm-up thread's first parse); the SWITCH itself is main-thread:
        // the theme models are parsed once and cached, and sora notifies
        // its registry listeners synchronously — its threading model (and
        // demo) apply themes on the UI thread. Dispatching from a worker
        // raced analyzer construction on another worker
        // (ConcurrentModificationException, device crash 2026-09-06);
        // TextMateThemes.applyTheme additionally holds the registry
        // monitor, and attaching the fresh scheme re-runs the analysis so
        // token colors pick up the new theme immediately.
        withContext(Dispatchers.Default) {
            TextMateSupport.ensureInitialized(appContext)
        }
        editor.setColorScheme(TextMateThemes.applyTheme(theme))
        // A fresh scheme resets every custom colour, so the caret handle's one
        // colour is re-applied with it (57.2), and so is the colour of the
        // Phase 75.2 indentation dots. sora's own default for that slot is a
        // light grey the four shipped themes happen to suit, and a theme that
        // ever grows an `invisibles` entry would override it — stating it here
        // keeps "the indentation is visible" a property of the editor, not of
        // whichever theme file is current.
        editor.colorScheme.setColor(EditorColorScheme.SELECTION_HANDLE, CodecPalette.CARET_HANDLE)
        editor.colorScheme.setColor(EditorColorScheme.NON_PRINTABLE_CHAR, CodecPalette.INDENT_MARK)
    }
    LaunchedEffect(fontSizeSp) { editor.setTextSize(fontSizeSp) }
    LaunchedEffect(fontFamily) {
        editor.setTypefaceText(
            when (fontFamily) {
                FontFamily.SansSerif -> Typeface.SANS_SERIF
                FontFamily.Serif -> Typeface.SERIF
                else -> Typeface.MONOSPACE
            }
        )
    }
    LaunchedEffect(tabSize) {
        editor.setTabWidth(tabSize)
        // Phase 75.1 — the language answers sora in SPACES, so it has to know
        // the width the editor just moved to. One step for every Enter route.
        val attached = editor.editorLanguage
        if (attached is CodeCLanguage) attached.indentStepSpaces = tabSize
    }
    LaunchedEffect(wordWrap) { editor.setWordwrap(wordWrap) }
    LaunchedEffect(showLineNumbers) { editor.setLineNumberEnabled(showLineNumbers) }

    // The string sora's Content is known to hold (reference-compared first).
    var soraHasText by remember { mutableStateOf<String?>(null) }
    // The selection sora is known to hold (kept by BOTH directions so the
    // VM-driven caret moves — find-next navigation, quick fixes — replay).
    var syncedSelection by remember { mutableStateOf(TextRange.Zero) }
    // The last full-text snapshot pushed to the VM (cheap selection pushes).
    var syncedText by remember { mutableStateOf("") }
    // Suppresses the sora→VM echo while WE replay a VM-driven change into sora.
    val pushing = remember { arrayOf(false) }

    // The sora→VM content listener, hoisted to the composable level: the
    // VM→sora replay below replaces sora's Content OBJECT wholesale
    // (setText), and the listener must be re-attached to each new instance.
    val contentListener = remember(editor) {
        object : ContentListener {
            fun pushToVm(content: Content) {
                if (pushing[0]) return // our own replay; the VM already holds this text
                val newText = content.toString()
                syncedText = newText
                soraHasText = newText
                val cursor = content.cursor
                val range = TextRange(cursor.left, cursor.right)
                syncedSelection = range
                viewModel.onEditorInteraction()
                viewModel.updateCode(TextFieldValue(newText, range))
            }

            override fun beforeReplace(content: Content) = Unit

            override fun afterInsert(
                content: Content, startLine: Int, startColumn: Int,
                endLine: Int, endColumn: Int, insertedContent: CharSequence
            ) = pushToVm(content)

            override fun afterDelete(
                content: Content, startLine: Int, startColumn: Int,
                endLine: Int, endColumn: Int, deletedContent: CharSequence
            ) = pushToVm(content)
        }
    }
    DisposableEffect(editor) {
        editor.text.addContentListener(contentListener)

        // Focus is the first-tap signal for the quiet-on-open state. This is
        // installed once per editor view and never edits the buffer itself.
        editor.setOnFocusChangeListener { _, hasFocus ->
            viewModel.onEditorFocusChanged(hasFocus)
        }

        val selectionReceipt = editor.subscribeEvent(
            SelectionChangeEvent::class.java,
            EventReceiver { event, _ ->
                // Our own replays move the caret too; the VM already holds
                // this text, and `syncedText` is STALE mid-replay (it still
                // holds the pre-replay string). Letting this through rolled
                // the VM back and ping-ponged replays — the 25.2 device
                // crash. Same guard as pushToVm.
                if (pushing[0]) return@EventReceiver
                // Phase 75.3 — CodeEditor (`contentListeners[0]`) dispatches
                // `SelectionChangeEvent(CAUSE_TEXT_MODIFICATION)` inside its own
                // `afterInsert`/`afterDelete` BEFORE our `contentListener`
                // (`contentListeners[1]`, `pushToVm`) runs. At that instant
                // `syncedText` is still the pre-edit text while `event.left` is
                // the post-edit cursor — pushing that pair into `updateCode`
                // shifted `old.selection` ahead by 1 before `pushToVm` arrived
                // and broke `SmartTyping` (`handleTypeOver`, `handleAutoPair`,
                // `handleAutoIndent`) whenever any char followed the caret
                // (e.g. `)` in `int main(|)`). `pushToVm` delivers the text and
                // cursor together on the very next listener step.
                if (event.cause == SelectionChangeEvent.CAUSE_TEXT_MODIFICATION) {
                    return@EventReceiver
                }
                // A tap can dispatch selection before the platform focus
                // callback. Mark it here so the exact sora-selected offset is
                // retained rather than replaced with the typing origin.
                viewModel.onEditorInteraction()
                if (soraHasText == null) {
                    // First replay hasn't run: sora holds nothing meaningful
                    // yet. Pushing now would overwrite the VM's real text
                    // with the empty synced snapshot.
                    return@EventReceiver
                }
                val base = syncedText
                // Phase 75.3 — if the VM already holds a newer buffer waiting
                // for the next Compose frame's `AndroidView.update` replay (a
                // strip key, suggestion chip, or SmartTyping correction), a
                // selection event from Sora's pre-replay buffer must never push
                // `syncedText` back over `_codeText.value` and erase the edit.
                if (base != viewModel.codeText.value.text) {
                    return@EventReceiver
                }
                val left = event.left
                val right = event.right
                val startIdx = left.index.coerceIn(0, base.length)
                val endIdx = right.index.coerceIn(0, base.length)
                syncedSelection = TextRange(startIdx, endIdx)
                viewModel.updateCode(
                    TextFieldValue(base, TextRange(startIdx, endIdx))
                )
            }
        )
        // Phase 27.1 G3 — tapping the ghost text accepts it (in full):
        // sora dispatches InlayHintClickEvent from its touch handler.
        val ghostClickReceipt = editor.subscribeEvent(
            InlayHintClickEvent::class.java,
            EventReceiver { event, _ ->
                if (event.inlayHint.type == GhostInlayHint.TYPE_NAME) {
                    event.intercept()
                    viewModel.acceptGhost(AcceptGranularity.FULL)
                }
            }
        )
        // Phase 27.1 G4 — the ghost clears when the USER scrolls (it re-arms on
        // the next edit). Phase 69.2 narrows it to the user's own scrolls:
        //   - CAUSE_USER_DRAG / CAUSE_USER_FLING — the thumb moved the view.
        //     That is G4's "suppress while navigating" and it still hides it.
        //   - CAUSE_MAKE_POSITION_VISIBLE — the editor keeping the caret on
        //     screen (sora's own reveal while typing, and the 48/69 air rule's
        //     rescroll after the keyboard or the chrome settles). The ghost
        //     rides the caret, so the editor moving the viewport to follow the
        //     caret must not take the suggestion away — that was the "about a
        //     second it vanished" the owner reported (2026-09-28).
        //   - CAUSE_TEXT_SELECTING / CAUSE_SCALE_TEXT — selection is its own
        //     suppression upstream, and a pinch changes scale, not position.
        // Causes verified against sora 0.24.6 `event/ScrollEvent.java`.
        val scrollReceipt = editor.subscribeEvent(
            ScrollEvent::class.java,
            EventReceiver { event, _ ->
                if (event.cause == ScrollEvent.CAUSE_USER_DRAG ||
                    event.cause == ScrollEvent.CAUSE_USER_FLING
                ) {
                    viewModel.onCompletionScroll()
                }
            }
        )
        onDispose {
            runCatching { selectionReceipt.unsubscribe() }
            runCatching { ghostClickReceipt.unsubscribe() }
            runCatching { scrollReceipt.unsubscribe() }
            runCatching { editor.text.removeContentListener(contentListener) }
            editor.setOnFocusChangeListener(null)
        }
    }

    // VM → Sora replay.

    // Phase 48 — the ONE rescroll owner in the app (`CaretCallSiteTest`
    // pins the single ensurePositionVisible call site). A chrome change
    // resizes the sora box (imePadding / CodeC Keys / the keys row / the
    // output panel / the status bar), and sora never re-scrolls on a
    // resize: only its own edits and selection changes scroll
    // (CAUSE_MAKE_POSITION_VISIBLE). The pure CaretVisibilityPolicy decides
    // WHEN the caret is owed a re-scroll; this edge performs it AFTER the
    // new layout pass (`postDelayed`, never inline — inside onSizeChanged
    // sora still holds the OLD metrics), with noAnimation (a chrome-driven
    // scroll must not animate — the README's seasickness risk), coalesced
    // (cancel-and-replace: the IME animation reports many sizes), and
    // crash-proof (runCatching — the editor can be mid-release() when a
    // late size change lands; a cosmetic call must never kill the app, the
    // Phase 44 law applied to a layout callback).
    //
    // Phase 69.1 — WHAT it asks for is the caret one line lower
    // (`CaretVisibilityPolicy.revealLine`): sora's own reveal only runs when
    // the row is below the fold, so a caret flush on the last visible row kept
    // its row and lost its drop handle (drawn below the row). The target is
    // clamped against the live buffer here, because the buffer can be shorter
    // than the position the schedule was made from; at EOF the clamp returns
    // the caret's own line, i.e. the pre-69.1 call, and the caret is never
    // MOVED — only the viewport is (no selection, no buffer write: the air
    // comes from scrolling, never from editing).
    val lastViewport = remember(editor) { arrayOf<EditorViewport?>(null) }
    val pendingRescroll = remember(editor) { arrayOf<Runnable?>(null) }
    fun scheduleCaretRescroll(line: Int, column: Int, delayMs: Long) {
        pendingRescroll[0]?.let { editor.removeCallbacks(it) }
        val task = Runnable {
            pendingRescroll[0] = null
            runCatching {
                val targetLine = CaretVisibilityPolicy.revealLine(line, editor.text.lineCount)
                val targetColumn = CaretVisibilityPolicy.revealColumn(
                    column,
                    editor.text.getColumnCount(targetLine)
                )
                editor.ensurePositionVisible(targetLine, targetColumn, true)
            }
        }
        pendingRescroll[0] = task
        editor.postDelayed(task, if (delayMs < 0L) 0L else delayMs)
    }

    AndroidView(
        factory = { editor },
        update = { ed ->
            val target = codeText
            val known = soraHasText
            if (target.text !== known && target.text != known) {
                pushing[0] = true
                try {
                    // Phase 27.1 — a full replay invalidates ghost anchors;
                    // the effect above repaints from the fresh VM state.
                    ed.setInlayHints(null)
                    // Crash #123 — the previous file's analyser must be gone
                    // BEFORE a heavy text arrives, or it starts on that text
                    // while the effect above is still waiting its turn.
                    if (tooHeavyToHighlight && (ed.editorLanguage as? CodeCLanguage)?.isPlain != true) {
                        ed.setEditorLanguage(CodeCLanguage.createPlain(language, fileName))
                    }
                    // Device round 2026-09-13 (owner: *"when i use app
                    // dedicate keyboard and typing it's blinking the full
                    // code"*): a small programmatic edit must NOT go through
                    // setText. Every CodeC Keys keystroke / keys-row tap /
                    // snippet / ghost accept landed here and setText (sora
                    // 0.24.6, CodeEditor.java:3951) builds a NEW Content,
                    // RESETS the analyzer (full re-tokenize — the colors
                    // flash), rebuilds the layout asynchronously (big files
                    // draw empty rows until the TaskMonitor lands), restarts
                    // input and invalidates every render node — the whole
                    // code blinking once per keystroke. The pure
                    // IncrementalEdit plan turns the change into ONE
                    // Content.replace — the same delta primitive normal
                    // typing uses, applied incrementally by sora's layout
                    // and analyzer. The atomic path below stays for the
                    // first replay (known == null: the listener must follow
                    // the new Content object), a formatter-sized rewrite,
                    // replace-all, and any failure (the VM text is the
                    // source of truth, so a wholesale setText is always a
                    // safe recovery).
                    val plan = if (known != null) IncrementalEdit.between(known, target.text) else null
                    // Device round 2026-09-29 (owner: *"I write p, it shows
                    // print(, I click it and it is on the screen — then I
                    // write the next letter and print( is gone, only p and
                    // the letters I typed"*): the soft keyboard was COMPOSING
                    // the word `p` when the accept landed. sora tracks that
                    // word as a range and grows it over any insert that
                    // touches its end (ComposingText.shiftOnInsert:
                    // `startIndex <= insertStart && endIndex >= insertStart`),
                    // so the replayed delta `rint(` was absorbed into the IME's
                    // own word, and Gboard's next update —
                    // setComposingText("pr") — replaced the WHOLE range
                    // (EditorInputConnection.setComposingText →
                    // setComposingTextCompat: `print(` starts with `pr`, so it
                    // deleted the tail). Nothing in our VM ever held `pr`: the
                    // keystroke arrived through the IME as a replacement of
                    // the range sora believed was still being composed. The
                    // wholesale setText never met this because it restarts the
                    // input method; the incremental path (2026-09-13) must do
                    // the same, exactly the way sora's own
                    // EditorAutoCompletion.select() brackets performCompletion:
                    // restartInput() BEFORE the edit (sora's range and the
                    // IME's word are both dropped, so the delta lands outside
                    // any composing text) and AFTER it (the restarted IME
                    // reads the post-edit text and selection). Gated on a live
                    // composing text: CodeC Keys and hardware keyboards never
                    // compose, so their one-replay-per-keystroke path keeps its
                    // zero per-keystroke cost (restartInput is an IPC to the
                    // input method manager — TerminalKeyView's Phase 19.2
                    // lesson). Every VM-driven replay was exposed, not only the
                    // chips and the ghost: a keys-row `(` after `foo`, a
                    // snippet, an Emmet expansion, strip undo/redo, a quick fix.
                    val composing = plan != null &&
                        runCatching { ed.hasComposingText() }.getOrDefault(false)
                    if (composing) runCatching { ed.restartInput() }
                    val appliedIncrementally = plan != null && runCatching {
                        ed.text.replace(plan.start, plan.end, plan.replacement)
                        true
                    }.getOrDefault(false)
                    if (!appliedIncrementally) {
                        // 2026-09-06 (crash 2 follow-up, device round): ATOMIC
                        // wholesale replacement. The old incremental delete-all +
                        // insert dispatched afterDelete into sora's layout at a
                        // moment it can legitimately be empty-handed:
                        // createLayout() — run by setTextSize / setText /
                        // wordwrap / inlay-renderer changes, i.e. by our own
                        // config effects around a file open — rebuilds the
                        // per-line width lists ASYNCHRONOUSLY (LineBreakLayout.
                        // measureAllLines uses a TaskMonitor). A multi-line
                        // delete in that window hits BlockIntList.removeRange
                        // on an EMPTY list → IndexOutOfBoundsException
                        // (reproduced in CI by EditorLaunchMeasureReproTest's
                        // nav-transition case; the same mid-measure churn fed
                        // the on-device detached-LayoutNode crash). setText
                        // replaces the Content object wholesale — one
                        // ACTION_SET_NEW_TEXT event, no incremental delete
                        // dispatch — and rebuilds the layout AFTER the new
                        // content is set. Our listener follows the Content
                        // object, so re-attach it to the new instance.
                        ed.setText(target.text)
                        ed.text.addContentListener(contentListener)
                    }
                    // Opening a file must not replay its default zero
                    // selection into a visible caret. A placed edit replays
                    // when `target.selection` differs from `syncedSelection` OR
                    // when `ed.text.replace` / `ed.setText` moved sora's real
                    // cursor away from `target.selection` (Phase 75.3: e.g.
                    // `SmartTyping.handleTypeOver` deletes the duplicate `)` in
                    // `int main())`, shifting `ed.cursor.left` back to 9 while
                    // `target.selection` and `syncedSelection` are both 10).
                    val start = target.selection.start.coerceIn(0, target.text.length)
                    val end = target.selection.end.coerceIn(0, target.text.length)
                    val cursorDrifted = runCatching {
                        ed.cursor.left != start || ed.cursor.right != end
                    }.getOrDefault(false)
                    if (caretPlaced && (target.selection != syncedSelection || cursorDrifted)) {
                        val indexer = ed.text.indexer
                        val startPos = indexer.getCharPosition(start)
                        val endPos = indexer.getCharPosition(end)
                        if (start == end) {
                            ed.setSelection(startPos.line, startPos.column)
                        } else {
                            ed.setSelectionRegion(
                                startPos.line, startPos.column,
                                endPos.line, endPos.column
                            )
                        }
                        // Phase 48 — a replayed caret move (suggestion
                        // accept, snippet, undo, keys-row insert) is NOT one
                        // of sora's own edits, so sora never scrolls for it
                        // and the caret can land below the fold exactly as
                        // the owner described (*"when i use a suggestion it
                        // go down and hide behind the keyboard"*). Follow
                        // it — selection end, the side the eye is on. The
                        // quiet-on-open branch below stays scroll-free.
                        scheduleCaretRescroll(endPos.line, endPos.column, 0L)
                    } else if (!caretPlaced) {
                        ed.clearFocus()
                    }
                    // The second half of sora's own bracket (see `composing`
                    // above): the input method restarts on the text and
                    // selection as they are NOW, so its next composing update
                    // begins a fresh word after the accepted text instead of
                    // continuing the one it was typing before the replay.
                    if (composing) runCatching { ed.restartInput() }
                    syncedText = target.text
                    soraHasText = target.text
                    syncedSelection = target.selection
                } finally {
                    pushing[0] = false
                }
            } else if (caretPlaced && target.selection != syncedSelection) {
                // VM-driven caret move (find-next, quick fix): text unchanged.
                val start = target.selection.start.coerceIn(0, target.text.length)
                val end = target.selection.end.coerceIn(0, target.text.length)
                val indexer = ed.text.indexer
                val startPos = indexer.getCharPosition(start)
                val endPos = indexer.getCharPosition(end)
                pushing[0] = true
                try {
                    if (start == end) {
                        ed.setSelection(startPos.line, startPos.column)
                    } else {
                        ed.setSelectionRegion(
                            startPos.line, startPos.column,
                            endPos.line, endPos.column
                        )
                    }
                    syncedSelection = target.selection
                } finally {
                    pushing[0] = false
                }
                // Phase 48 — same follow for the text-unchanged moves
                // (find-next, quick fix, the CodeC Keys caret trackpad):
                // the caret the VM just moved is the caret that must be on
                // screen.
                scheduleCaretRescroll(endPos.line, endPos.column, 0L)
            }
        },
        modifier = modifier.onSizeChanged { size ->
            // Phase 48 — the chrome edge: every resize of the sora box is
            // observed; the pure policy answers whether the caret is owed a
            // re-scroll into the new, smaller (or bigger) viewport.
            val previous = lastViewport[0]
            val vp = EditorViewport(
                heightPx = size.height,
                imeVisible = imeVisible,
                codecKeysVisible = codecKeysVisible,
                stripVisible = stripVisible,
                outputExpanded = outputExpanded,
                statusVisible = statusVisible,
                fontSizeSp = fontSizeSp
            )
            lastViewport[0] = vp
            if (CaretVisibilityPolicy.owesRescroll(previous, vp)) {
                // Sora's own caret (0-based) — not the VM's readout: the
                // scroll target must be what sora will actually draw.
                runCatching { editor.cursor.left() }.getOrNull()?.let { at ->
                    scheduleCaretRescroll(
                        at.line, at.column,
                        CaretVisibilityPolicy.debounceMs(previous, vp)
                    )
                }
            }
        }
    )
}
