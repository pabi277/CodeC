package com.codeci.ide.ui.screens

import android.content.ClipData
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.runtime.saveable.rememberSaveable
import com.codeci.ide.ui.editor.SingleFileTransfer
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codeci.ide.ui.ai.AiContextBuilder
import com.codeci.ide.ui.ai.AiGate
import com.codeci.ide.ui.ai.AiAvailability
import com.codeci.ide.ui.ai.AiBubblePolicy
import com.codeci.ide.ui.ai.AiChatSheet
import com.codeci.ide.ui.ai.AiCopy
import com.codeci.ide.ui.ai.AiFloatingButton
import com.codeci.ide.ui.ai.AiHome
import com.codeci.ide.ui.ai.AiPhase
import com.codeci.ide.ui.ai.AiSheetEvent
import com.codeci.ide.ui.ai.AiSheetPolicy
import com.codeci.ide.ui.ai.AiSheetState
import com.codeci.ide.ui.ai.AiViewModel
import com.codeci.ide.ui.viewmodels.OutputPhase
import com.codeci.ide.ui.theme.CodecMotion
import com.codeci.ide.ui.theme.CodecTokens
import com.codeci.ide.ui.theme.rememberMotionSpecs
import com.codeci.ide.ui.theme.CodecTokens.Radius
import com.codeci.ide.ui.theme.CodecTokens.Space
import com.codeci.ide.MainActivity
import com.codeci.ide.R
import com.codeci.ide.ui.components.EditorStatusBar
import com.codeci.ide.ui.components.EditorTabBar
import com.codeci.ide.ui.components.EditorTabUi
import com.codeci.ide.ui.components.TabRowRevealStrip
import com.codeci.ide.ui.components.FileIconView
import com.codeci.ide.ui.components.FindReplaceBar
import com.codeci.ide.ui.components.EditorKeysRow
import com.codeci.ide.ui.components.EditorProjectDrawer
import com.codeci.ide.ui.components.EditorSidePanel
import com.codeci.ide.ui.components.SearchPanelState
import com.codeci.ide.ui.editor.NavCell
import com.codeci.ide.ui.editor.ProjectSearch
import com.codeci.ide.ui.editor.RailPanel
import com.codeci.ide.ui.editor.RecentProjects
import com.codeci.ide.ui.editor.SidePanelPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.codeci.ide.ui.components.HapticMoment
import com.codeci.ide.ui.components.RunHapticRule
import com.codeci.ide.ui.components.rememberCodecHaptics
import com.codeci.ide.ui.editor.EditorEmptyAction
import com.codeci.ide.ui.editor.EditorEmptyFacts
import com.codeci.ide.ui.editor.EditorEmptyState
import com.codeci.ide.ui.editor.RunButtonRole
import com.codeci.ide.ui.editor.RunButtonState
import com.codeci.ide.ui.editor.RunButtonStyle
import com.codeci.ide.ui.components.OutputPanelView
import com.codeci.ide.ui.components.PillNotice
import com.codeci.ide.ui.components.RunKeysRow
import com.codeci.ide.ui.components.SpckIcons
import com.codeci.ide.ui.components.SuggestionStrip
import com.codeci.ide.ui.editor.AcceptGranularity
import com.codeci.ide.ui.editor.CompletionPolicy
import com.codeci.ide.ui.editor.NoticePolicy
import com.codeci.ide.ui.editor.CompletionSettings
import com.codeci.ide.ui.editor.CompletionItem
import com.codeci.ide.ui.editor.CompletionSurface
import com.codeci.ide.ui.editor.CompilerDiagnostics
import com.codeci.ide.ui.editor.DiagnosticSeverity
import com.codeci.ide.ui.editor.DrawerCloseReason
import com.codeci.ide.ui.editor.DrawerPolicy
import com.codeci.ide.ui.editor.DrawerProjectList
import com.codeci.ide.ui.editor.EditorChromeState
import com.codeci.ide.ui.editor.EditorDiagnostic
import com.codeci.ide.ui.editor.EditorOpenMode
import com.codeci.ide.ui.editor.EditorOpenModePolicy
import com.codeci.ide.ui.editor.EditorJump
import com.codeci.ide.ui.editor.EditorRouteOpen
import com.codeci.ide.ui.editor.KeysStayPolicy
import com.codeci.ide.ui.editor.OutputPanelHeight
import com.codeci.ide.ui.editor.EditorKey
import com.codeci.ide.ui.editor.EditorKeySet
import com.codeci.ide.ui.keyboard.CodecKeyboard
import com.codeci.ide.ui.keyboard.KeyboardDefaults
import com.codeci.ide.ui.keyboard.KeyboardLayoutCodec
import com.codeci.ide.ui.keyboard.KeyboardLayers
import com.codeci.ide.ui.keyboard.ShiftState
import com.codeci.ide.ui.editor.EditorShellUi
import com.codeci.ide.ui.editor.SmartTyping
import com.codeci.ide.ui.editor.FileTreeCollapse
import com.codeci.ide.ui.editor.GhostState
import com.codeci.ide.ui.editor.StripContext
import com.codeci.ide.ui.editor.SuggestionStripModel
import com.codeci.ide.ui.editor.RunKey
import com.codeci.ide.ui.editor.sora.SoraEditorHost
import com.codeci.ide.ui.navigation.BackAction
import com.codeci.ide.ui.navigation.BackRouter
import com.codeci.ide.ui.navigation.BackState
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import com.codeci.ide.ui.projects.EditorLaunchState
import com.codeci.ide.ui.projects.ProjectInfo
import com.codeci.ide.ui.projects.ProjectManager
import com.codeci.ide.ui.projects.ProjectPathUtils
import com.codeci.ide.ui.projects.ProjectRunTarget
import com.codeci.ide.ui.ai.AiRunDigest
import com.codeci.ide.ui.services.ExecutionRunner
import com.codeci.ide.ui.services.LanguageRegistry
import com.codeci.ide.ui.settings.SettingsManager
import com.codeci.ide.ui.theme.EditorThemeType
import com.codeci.ide.ui.theme.ThemeManager
import com.codeci.ide.ui.theme.getEditorTheme
import com.codeci.ide.ui.terminal.SendToTerminal
import com.codeci.ide.ui.terminal.TerminalHandoff
import com.codeci.ide.ui.terminal.TerminalInput
import com.codeci.ide.ui.utils.FileManager
import com.codeci.ide.ui.utils.LanguageType
import com.codeci.ide.ui.utils.WebFileSupport
import com.codeci.ide.ui.viewmodels.EditorFileEntry
import com.codeci.ide.ui.viewmodels.EditorViewModel
import com.codeci.ide.ui.viewmodels.GuiRunRequest
import java.io.File
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Mockup-exact RUN affordance green (Spck's run action color). */
private val RunGreen = Color(0xFF3DDC84)

/** Tap-anchor for the inline diagnostic tooltip. */

@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EditorScreen(
    modifier: Modifier = Modifier,
    projectName: String? = null,
    fileName: String? = null,
    /**
     * Phase 46.2 — the route's `single=1` flag: open [fileName] of
     * [projectName] as a SINGLE_FILE peek (one tab, real path in the status
     * bar, no project chrome, no launch-state write). Absent → PROJECT.
     */
    singleFile: Boolean = false,
    /**
     * Phase 73.7 — the route's `panel` hand-off: `"repository"` (the hub
     * ⋮'s "Source Control") selects the side panel's Repository slot and
     * opens the drawer on entry. Absent → the default slot. Any other
     * value is ignored — the route never promises more than one slot.
     */
    panel: String? = null,
    onNavigateBack: () -> Unit = {},
    onFileRenamed: (String) -> Unit = {},
    onProjectSelected: (ProjectInfo) -> Unit = {},
    onOpenInTerminal: (String?) -> Unit = {},
    /**
     * Phase 105.2 — the ⋮ menu's two send actions: the open file's path at the
     * prompt, or the selected text as a command. The terminal comes forward.
     */
    onSendToTerminal: (TerminalInput) -> Unit = {},
    /**
     * Opens the static Web Preview. The project travels with the file because
     * the Nav route argument can be stale after an in-editor folder switch
     * (Phase 9.2) — the caller supplies the file's real project instead.
     */
    onOpenPreview: (projectName: String?, fileName: String) -> Unit = { _, _ -> },
    /** Phase 14 — open Web Preview on a live server URL detected by RUN ▶. */
    onOpenPreviewUrl: (projectName: String?, url: String) -> Unit = { _, _ -> },
    /** Phase 16 — the drawer footer jumps to the app Settings screen. */
    onOpenSettings: () -> Unit = {},
    /**
     * Phase 47.1 — the drawer's `+ New project…` row: the Projects tab with
     * its `+` sheet open. Project creation keeps its wizard in the hub; the
     * drawer never creates projects (one truth about how projects begin).
     */
    onOpenProjects: () -> Unit = {},
    /**
     * Phase 55 — the side panel's **Projects** cell: the Projects screen
     * itself, with no sheet up. [onOpenProjects] above stays what it always
     * was (the drawer's `+ New project…` row, which opens the hub's `+` sheet):
     * two doors, two meanings, one route.
     */
    onOpenProjectsHub: () -> Unit = {},
    /** Phase 55 — the side panel's **Packages** cell: the Packages tab. */
    onOpenPackages: () -> Unit = {},
    /** Phase 107.2 — "Run with GUI": the activity starts the display run and opens it. */
    onGuiRun: (GuiRunRequest) -> Unit = {},
    viewModel: EditorViewModel = viewModel()
) {
    val context = LocalContext.current
    // Phase 50.4 — transition (3): the one motion hook; the find bar
    // below resolves through it, instant when the platform says so.
    val motion = rememberMotionSpecs()
    // Phase 51.4 — the one haptics hook. Every moment this screen fires goes
    // through it, and the Settings switch is read inside it (default on).
    val haptics = rememberCodecHaptics()
    // Phase 25.2 — the edit core is sora-editor's CodeEditor, chosen by the
    // 25.1 device bench (keystroke p95 14.5 ms vs the old stack's 404 ms on a
    // 5 000-line file). Declared early: both the find-searcher effect below
    // and the SoraEditorHost call need it. The ViewModel remains the source
    // of truth; SoraEditorHost bridges both ways.
    val soraEditor = remember { CodeEditor(context) }
    val themeManager = remember { ThemeManager(context) }
    val settingsManager = remember { SettingsManager(context) }
    // Phase 29.1 — Dark+ is the default editor theme (matches the TextMate
    // default); a stored preference replaces it as soon as DataStore emits.
    val currentEditorTheme by themeManager.editorThemeFlow.collectAsState(initial = EditorThemeType.VS_CODE_DARK_PLUS)
    val editorColors = getEditorTheme(currentEditorTheme)

    val fontSize by settingsManager.fontSizeFlow.collectAsState(initial = 16f)
    val fontFamilyName by settingsManager.fontFamilyFlow.collectAsState(initial = "Monospace")
    val tabSize by settingsManager.tabSizeFlow.collectAsState(initial = 4)
    val showLineNumbers by settingsManager.lineNumbersFlow.collectAsState(initial = true)
    val wordWrap by settingsManager.wordWrapFlow.collectAsState(initial = false)
    val autoIndent by settingsManager.autoIndentFlow.collectAsState(initial = true)

    val editorFont = when (fontFamilyName) {
        "Courier" -> FontFamily.Monospace
        "Sans Serif" -> FontFamily.SansSerif
        "Serif" -> FontFamily.Serif
        else -> FontFamily.Monospace
    }

    // Phase 69.4 — the route's file is opened ONCE per editor session, not on
    // every re-entry. Owner: *"If i run a file but it is not in 1st of the
    // editor and back from preview it again opens the 1st file on the editor
    // not the file i opened"*. Opening a file from the drawer does not
    // navigate, so the route still names the file the editor was ENTERED with;
    // returning from the Web Preview re-composes this screen and that effect
    // used to re-activate the route's tab over the one the user was on (and
    // reset the caret, and re-point "open where I left off" at it). The
    // decision is pure (EditorRouteOpen) and the session marker lives in the
    // ViewModel, so it survives a rotation and dies with the tabs.
    // Phase 55 — the side panel's selected slot. Owner follow-up: Files is
    // the editor menu's default; the user's own tap always wins afterwards.
    // Declared ahead of the route-open effect (Phase 73.7): the
    // `panel=repository` hand-off selects the Repository slot there, and a
    // local is only visible after its declaration.
    var sidePanel by remember { mutableStateOf(SidePanelPlan.DEFAULT_PANEL) }
    // Declared here with it (Phase 73.7): the same hand-off opens the
    // drawer on the Repository slot.
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val editorRouteKey = EditorRouteOpen.key(projectName, fileName, singleFile)
    LaunchedEffect(editorRouteKey) {
        if (!EditorRouteOpen.shouldOpen(editorRouteKey, viewModel.openedRoute())) {
            return@LaunchedEffect
        }
        viewModel.markRouteOpened(editorRouteKey)
        // Phase 73.7 — the hub "Source Control" hand-off: entering with
        // `panel=repository` selects the Repository slot and opens the
        // drawer on it. PROJECT opens only — a peek has no panel chrome.
        if (panel == RailPanel.REPOSITORY.id && !singleFile && projectName != null) {
            sidePanel = RailPanel.REPOSITORY
            drawerState.open()
        }
        if (projectName != null && fileName != null) {
            if (singleFile) {
                // Phase 46.2 — the peek: no onProjectSelected (the hub tap
                // already set the terminal cwd; a peek must not flip the
                // editor's project session), no launch state, no chrome.
                viewModel.openSingleProjectFile(context, projectName, fileName)
            } else {
                viewModel.openFile(context, projectName, fileName)
                // A file the editor cannot show must not keep its project shut:
                // the user would be left in the folder that was open before.
                if (viewModel.projectName.value != projectName) {
                    viewModel.openProjectWithoutFile(context, projectName)
                }
                ProjectManager(context).project(projectName)?.let(onProjectSelected)
            }
        } else if (projectName != null) {
            // An imported project with nothing the editor can show as text:
            // the project itself still opens, with its files in the drawer.
            viewModel.openProjectWithoutFile(context, projectName)
            ProjectManager(context).project(projectName)?.let(onProjectSelected)
        } else if (fileName != null) {
            viewModel.openFile(context, null, fileName)
        }
    }
    // Phase 105.1 — a location tapped in the terminal. Declared after the
    // route-open effect on purpose: effects start in this order, so on a fresh
    // editor the tapped file opens over the route's own, never under it.
    val pendingJump by EditorJump.pending.collectAsState()
    LaunchedEffect(pendingJump) {
        val target = pendingJump ?: return@LaunchedEffect
        EditorJump.consume(target)
        viewModel.openSource(context, target)
    }

    val codeText by viewModel.codeText.collectAsState()
    val currentFileName by viewModel.fileName.collectAsState()
    val outputState by viewModel.outputState.collectAsState()
    // Phase 51.4 — the run's own moments, from the TRANSITION and never from a
    // re-render: RUN_STARTED when a job begins, one of PROGRAM_FINISHED /
    // PROGRAM_FAILED when it ends. `previousRunBusy` starts at the state the
    // screen was born into, so opening onto an already-finished run is silent
    // (the same discipline as Phase 48's CaretVisibilityPolicy) and a rotation
    // cannot buzz twice. ONE watcher covers every way a run starts — the RUN
    // button, the tour's tap on it, the F5 accelerator and the ⁝ menu — which
    // is why the moments are not fired from the tap handlers.
    var previousRunBusy by remember { mutableStateOf(outputState.busy) }
    LaunchedEffect(outputState.busy, outputState.runExitCode) {
        val moment = RunHapticRule.momentFor(
            wasRunning = previousRunBusy,
            running = outputState.busy,
            exitCode = outputState.runExitCode,
        )
        previousRunBusy = outputState.busy
        if (moment != null) haptics.perform(moment)
    }
    val outputExpanded by viewModel.outputExpanded.collectAsState()
    val isDirty by viewModel.isDirty.collectAsState()
    val isRenaming by viewModel.isRenaming.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    // Phase 21.2 — toolchain auto-install gate.
    val installPrompt by viewModel.installPrompt.collectAsState()
    // Phase 107.2 — the GUI offer (a prompt, never a silent switch). Collected
    // here, above the editor-modal flag, so Back routing can see it.
    val guiOffer by viewModel.guiOffer.collectAsState()
    val canUndo by viewModel.canUndo.collectAsState()
    val canRedo by viewModel.canRedo.collectAsState()
    val findState by viewModel.find.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    val caretPlaced by viewModel.caretPlaced.collectAsState()
    val cursorPos by viewModel.cursorPos.collectAsState()
    val isFormatting by viewModel.formatting.collectAsState()
    val openTabs by viewModel.openTabs.collectAsState()
    val activeTabPath by viewModel.activeTabPath.collectAsState()
    val currentProject by viewModel.projectName.collectAsState()
    // Phase 46.2 — the mode decides the chrome; `_projectName` staying set in
    // SINGLE_FILE is the save/run root, NOT chrome (see EditorViewModel note).
    val openMode by viewModel.openMode.collectAsState()
    val projectChrome = EditorOpenModePolicy.showsProjectChrome(openMode)
    // Phase 76 (AI Level 1) — the fifth rail slot's read-only Gemini helper.
    // Its state is in memory only (D6) and is cleared whenever the project
    // (or the mode) changes, so one project's exchange never follows you.
    val aiViewModel: AiViewModel = viewModel()
    val aiState by aiViewModel.state.collectAsState()
    LaunchedEffect(currentProject, openMode) {
        aiViewModel.onProjectChanged(if (openMode == EditorOpenMode.PROJECT) currentProject else null)
    }
    // Level 9: re-key agent file reuse when the active buffer or any stashed
    // dirty project tab changes; snapshots are always taken from this live map.
    LaunchedEffect(currentProject, openMode, activeTabPath, codeText.text, isDirty, openTabs, aiState.phase) {
        aiViewModel.updateAgentDirtyBuffers(viewModel.dirtyProjectBuffers())
    }
    // The peek's real path for the status bar — null outside SINGLE_FILE, so
    // PROJECT/SCRATCH rendering is byte-identical to today. Project lookup is
    // remembered (it touches disk), keyed on the triple that can change it.
    val statusBarPathLabel = remember(openMode, currentProject, currentFileName) {
        if (openMode != EditorOpenMode.SINGLE_FILE) {
            null
        } else {
            val root = currentProject?.let { name ->
                runCatching { ProjectManager(context).project(name)?.root }.getOrNull()
            }?.absolutePath
            EditorOpenModePolicy.statusBarPath(openMode, root, currentFileName)
        }
    }
    // Phase 16 — drawer + shell state.
    val collapsedDirs by viewModel.collapsedDirs.collectAsState()
    val gitBranch by viewModel.gitBranch.collectAsState()
    val gitBadges by viewModel.gitBadges.collectAsState()
    val gitChangeCount by viewModel.gitChangeCount.collectAsState()
    val launchDefault by viewModel.launchDefault.collectAsState()
    val activeLineEnding by viewModel.activeLineEnding.collectAsState()
    val fileEntries by viewModel.fileEntries.collectAsState()
    val customSnippets by settingsManager.editorCustomSnippetsFlow.collectAsState(initial = "")
    // Phase 26.1 — persisted strip overrides (JSON) — when empty, defaults are used.
    val keyStripJson by settingsManager.editorKeyStripJsonFlow.collectAsState(initial = "")
    // Phase 28.2 — CodeC Keys: master (default OFF since Phase 47.2 — the
    // SYSTEM keyboard is the default; a stored ON wins, and the feature is
    // unchanged), haptics, row height, and the dev-build layout JSON
    // override. The `initial = false` matches the store default so the first
    // frame never flashes the code keyboard for a user who never chose it.
    val codecKeysOn by settingsManager.codecKeysEnabledFlow.collectAsState(initial = false)
    val keepKeysOpen by settingsManager.editorKeepKeysOpenFlow.collectAsState(initial = true)
    val codecKeysHaptics by settingsManager.codecKeysHapticsFlow.collectAsState(initial = true)
    val codecKeysHeight by settingsManager.codecKeysHeightFlow.collectAsState(initial = 1f)
    val codecKeysLayoutJson by settingsManager.codecKeysLayoutJsonFlow.collectAsState(initial = "")
    // Phase 27.3 — completion law settings + the ONE completion model.
    val completionMaster by settingsManager.completionMasterFlow.collectAsState(initial = true)
    val completionGhostOn by settingsManager.completionGhostFlow.collectAsState(initial = false)
    val completionStripOn by settingsManager.completionStripFlow.collectAsState(initial = true)
    val completionPanelOn by settingsManager.completionPanelFlow.collectAsState(initial = true)
    val completionDebounceMs by settingsManager.completionDebounceMsFlow.collectAsState(initial = 120)
    val completionSettings = remember(
        completionMaster, completionGhostOn, completionStripOn, completionPanelOn, completionDebounceMs
    ) {
        CompletionSettings(
            master = completionMaster,
            ghost = completionGhostOn,
            strip = completionStripOn,
            panel = completionPanelOn,
            debounceMs = completionDebounceMs.toLong()
        )
    }
    LaunchedEffect(completionSettings) { viewModel.setCompletionConfig(completionSettings) }
    val completionModel by viewModel.completionModel.collectAsState()
    // True only while sora's panel is ACTUALLY attached (host callback) —
    // the policy never claims PANEL for an invisible surface (invariant: the
    // look tells the truth).
    var completionPanelBrowsing by remember { mutableStateOf(false) }
    // Phase 26.2 — smart typing toggles.
    val typeOverEnabled by settingsManager.smartTypingTypeOverFlow.collectAsState(initial = true)
    val wrapEnabled by settingsManager.smartTypingWrapSelectionFlow.collectAsState(initial = true)
    val emptyPairEnabled by settingsManager.smartTypingEmptyPairFlow.collectAsState(initial = true)
    val smartAutoIndentEnabled by settingsManager.smartTypingAutoIndentFlow.collectAsState(initial = true)
    val stringAwareEnabled by settingsManager.smartTypingStringAwareFlow.collectAsState(initial = true)
    // Phase 38.2 audit: the stored deleteWord toggle was dead (never
    // read anywhere) and is deleted; the gesture itself is always on.

    LaunchedEffect(typeOverEnabled, wrapEnabled, emptyPairEnabled, smartAutoIndentEnabled, stringAwareEnabled, autoIndent) {
        viewModel.setSmartTypingConfig(
            SmartTyping.Config(
                typeOver = typeOverEnabled,
                wrapSelection = wrapEnabled,
                emptyPairBackspace = emptyPairEnabled,
                autoIndent = smartAutoIndentEnabled && autoIndent,
                stringAware = stringAwareEnabled,
                deleteWord = true
            )
        )
    }

    // Phase 22.2 — "is the soft keyboard up?". WindowInsets.ime animates, so
    // the bottom inset is > 0 for the whole show/hide animation; that is
    // exactly the window during which the keys row must ride the keyboard.
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    val uiScope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var fileSearchOpen by remember(currentProject) { mutableStateOf(false) }
    var fileSearchQuery by remember(currentProject) { mutableStateOf("") }
    var searchCollapsed by remember(currentProject, fileSearchQuery) { mutableStateOf(emptySet<String>()) }
    val filteredEntries = remember(fileEntries, fileSearchQuery) {
        FileTreeCollapse.search(fileEntries, fileSearchQuery)
    }
    val displayedCollapsed = if (fileSearchQuery.isBlank()) collapsedDirs else searchCollapsed
    val visibleEntries = remember(filteredEntries, displayedCollapsed) {
        FileTreeCollapse.visible(filteredEntries, displayedCollapsed)
    }
    val allCollapsed = remember(filteredEntries, displayedCollapsed) {
        val dirs = FileTreeCollapse.allDirs(filteredEntries)
        dirs.isNotEmpty() && displayedCollapsed.containsAll(dirs)
    }

    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showSaveToProject by remember { mutableStateOf(false) }
    // Phase 47.1 — the Open-folder-titled context-picker DIALOG is retired;
    // its list lives in the drawer (EditorProjectDrawer's PROJECTS section).
    // The section's expanded flag is local and resets when the drawer closes.
    var drawerProjectsExpanded by remember { mutableStateOf(false) }
    // Read ONCE per expansion (and on a context change, for the ● marker) —
    // exactly how the retired dialog read its list once in `remember`; never
    // lazily per recomposition (PART_47_1 §4).
    val drawerProjectRows = remember(drawerProjectsExpanded, currentProject) {
        if (!drawerProjectsExpanded) {
            emptyList()
        } else {
            val names = runCatching {
                ProjectManager(context).listProjects().map { it.name }
            }.getOrDefault(emptyList())
            DrawerProjectList.build(names, currentProject)
        }
    }
    // Phase 16 — drawer dialogs: create entry (parent, isFolder), per-row rename,
    // delete confirm and go-to-line. (The footer row's Source Control used
    // to open a git sheet here; Phase 73.7 moved git into the panel, so the
    // row just selects the Repository slot — see openSourceControl.)
    var pendingCreate by remember { mutableStateOf<Pair<String?, Boolean>?>(null) }
    var entryName by remember { mutableStateOf("") }
    var pendingRenameEntry by remember { mutableStateOf<EditorFileEntry?>(null) }
    var pendingDelete by remember { mutableStateOf<EditorFileEntry?>(null) }
    var showGoToLineDialog by remember { mutableStateOf(false) }
    var goToLineText by remember { mutableStateOf("") }
    // Phase 24.9 — per-project .codec.json run-config editor.
    var showCodecConfig by remember { mutableStateOf(false) }
    // Phase 17 — Switch Branch, opened from the drawer footer.
    var gitBranchDialogRoot by remember { mutableStateOf<File?>(null) }
    var keysRowVisible by remember { mutableStateOf(true) }
    // Phase 69.1 — the coding row's horizontal position is owned HERE, not
    // inside the row. The caps a phone thumb reaches for most (`;`, `/`, `=`,
    // then the arrows) sit in the row's right half, so the row gets scrolled
    // — and the row is composed at two call sites (keyboard down / keyboard
    // up) plus three branches of the one strip (Keys | Suggestions | Run),
    // each of which used to hand back a fresh `rememberScrollState()` and snap
    // the row to its left edge. One state, one owner: the position now
    // survives the keyboard, the chips and the run keys. The row's caps,
    // order and height are unchanged (owner answer Q3 = A).
    val keysRowScroll = rememberScrollState()
    // Phase 60 — the tab menu's *Hide tabs*: one flag that parks BOTH the
    // tab row (it becomes its reveal strip, below) and the app's bottom bar
    // (published to `EditorChromeState`, where MainActivity's NavBarPolicy
    // reads it). Session-scoped like `keysRowVisible`: a view choice, not a
    // setting, so it never survives into a fresh launch as a missing row.
    var tabsHidden by remember { mutableStateOf(false) }
    // Phase 68.1 (completed part) — the sort door's ✓ now reads the view
    // model's own last sort: leaving and re-entering the editor keeps both
    // the sorted order AND the checkmark, so the ✓ never lies about the row.
    val lastTabSort by viewModel.lastTabSort.collectAsState()
    var showSortMenu by remember { mutableStateOf(false) }
    // ---- Phase 55 — the side panel's search state ------------------------
    var searchQuery by remember { mutableStateOf("") }
    var searchOptions by remember { mutableStateOf(ProjectSearch.Options()) }
    var searchHits by remember { mutableStateOf<List<ProjectSearch.Hit>>(emptyList()) }
    var searchResultKey by remember { mutableStateOf<Triple<String, ProjectSearch.Options, String?>?>(null) }
    var searchMessage by remember { mutableStateOf<String?>(null) }
    var searchCapped by remember { mutableStateOf(false) }
    val searchKey = Triple(searchQuery, searchOptions, currentProject)

    // The screen remains the focused editor session while the output panel or
    // a transient IME state changes. Only the explicit toolbar collapse and
    // interactive stdin are allowed to remove the keyboard.
    val keysVisible = KeysStayPolicy.isVisible(
        keepOpen = keepKeysOpen,
        editorFocused = true,
        waitingForInput = outputState.waitingForInput,
        explicitlyCollapsed = !keysRowVisible
    )
    // Phase 70.1 — Q3: the run-keys row survives the stdin yield above, so the
    // touch path back to a waiting program (↵ submit, Ctrl+C, Tab) exists.
    val runStripVisible = KeysStayPolicy.isRunStripVisible(
        keepOpen = keepKeysOpen,
        waitingForInput = outputState.waitingForInput,
        explicitlyCollapsed = !keysRowVisible
    )
    val stripVisible = keysVisible || runStripVisible
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var pendingCloseTab by remember { mutableStateOf<String?>(null) }
    // Phase 33 — non-null while the RUN ▶ chooser is up (the user's default file).
    var runChooserDefault by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Keep an immutable selected-file snapshot while the Android destination picker is open.
    var pendingDownloadPath by rememberSaveable { mutableStateOf<String?>(null) }
    var fileTransferBusy by remember { mutableStateOf(false) }
    val downloadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val path = pendingDownloadPath
        pendingDownloadPath = null
        uiScope.launch {
            val snapshot = withContext(Dispatchers.IO) { runCatching { SingleFileTransfer.pending(context.cacheDir, path) }.getOrNull() }
            if (snapshot == null) {
                if (uri != null) snackbarHostState.showSnackbar("The prepared file is no longer available. Download it again.")
                return@launch
            }
            try {
                if (uri != null) {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri, "wt")
                            ?: error("Could not open the selected destination")
                        output.use { SingleFileTransfer.copy(snapshot, it) }
                    }
                    snackbarHostState.showSnackbar("File saved to the selected location")
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbarHostState.showSnackbar("Could not save the file. The destination may contain an incomplete copy; please retry.")
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    SingleFileTransfer.discard(context.cacheDir, snapshot)
                }
            }
        }
    }
    val exportFile: (EditorFileEntry, Boolean) -> Unit = { entry, share ->
        if (fileTransferBusy || pendingDownloadPath != null) {
            uiScope.launch { snackbarHostState.showSnackbar("Finish the current file export first") }
        } else {
            val source = viewModel.fileForExport(context, entry)
            if (source != null) {
                fileTransferBusy = true
                uiScope.launch {
                    var snapshot: File? = null
                    var handedOff = false
                    try {
                        val prepared = withContext(Dispatchers.IO) {
                            SingleFileTransfer.snapshot(source, context.cacheDir).also { snapshot = it }
                        }
                        if (share) {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", prepared)
                            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(prepared.extension.lowercase())
                                ?: "application/octet-stream"
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = mime
                                putExtra(Intent.EXTRA_STREAM, uri)
                                clipData = ClipData.newRawUri(prepared.name, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(send, "Share as file")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } else {
                            pendingDownloadPath = prepared.path
                            downloadLauncher.launch(prepared.name)
                        }
                        handedOff = true
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        pendingDownloadPath = null
                        snackbarHostState.showSnackbar(if (share) "Could not share this file" else "Could not prepare this download")
                    } finally {
                        fileTransferBusy = false
                        if (!handedOff) withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                            snapshot?.let { SingleFileTransfer.discard(context.cacheDir, it) }
                        }
                    }
                }
            }
        }
    }

    val toggleDrawer: () -> Unit = {
        uiScope.launch {
            if (drawerState.targetValue == DrawerValue.Open) drawerState.close() else {
                sidePanel = RailPanel.FILES
                drawerProjectsExpanded = false
                drawerState.open()
            }
        }
    }
    // Phase 47.1 — every close the app controls routes through ONE callback
    // over the pure DrawerPolicy, so ✕ / back / file-opened cannot drift (the
    // scrim stays Material3's own affordance, same result). Closing and
    // NOTHING else; a project pick is not a close at all — it switches the
    // context and the drawer stays open (device round 2).
    // Phase 49.1 (H2) — "open" means open or OPENING (targetValue): a
    // back/✕ inside the ~200 ms open animation CANCELS it instead of losing
    // the press (currentValue flips only at the animation's end). A closing
    // animation still refuses (targetValue == Closed) — never two close()
    // calls (the 47.1 law, unchanged).
    val closeDrawer: (DrawerCloseReason) -> Unit = { reason ->
        if (DrawerPolicy.shouldClose(reason, drawerState.targetValue == DrawerValue.Open)) {
            uiScope.launch { drawerState.close() }
        }
    }
    val onDrawerTap: () -> Unit = {
        toggleDrawer()
    }

    // Phase 12 — language-aware editing: the file's extension selects the
    // syntax highlighter and the completion engine's snippet set. (Phase 27:
    // suggestions render as ghost text / strip chips / the ⌄-more panel; the
    // floating auto popup is gone, dismissal is per-identifier and re-arms on
    // the next identifier.)
    val language = remember(activeTabPath, currentFileName) {
        LanguageType.fromFileName(activeTabPath ?: currentFileName)
    }
    // Phase 69.2 — the row now LEADS with the language's own caps, so a
    // language change (a different file) starts the row back at its head:
    // the 69.1 remembered offset belonged to the previous file's caps. Within
    // one file the position is still remembered exactly as the owner asked.
    LaunchedEffect(language) { keysRowScroll.scrollTo(0) }
    // Phase 27.2 — ONE strip context: Keys | Suggestions | Run (| Hidden).
    // An interactive run waiting for stdin ALWAYS wins (S6 / 23.2 law);
    // multi-candidate completions become chips (S1); otherwise the editor's
    // per-language keys show, with dual-mood TAB ▸ / →▸ caps while the ghost
    // is visible (27.3 — the look tells the truth).
    val completionSurface = CompletionPolicy.surfaceFor(
        ghostVisible = completionModel.ghost is GhostState.Visible && completionSettings.ghost,
        candidateCount = completionModel.items.size,
        stripEnabled = completionSettings.master && completionSettings.strip,
        panelBrowsing = completionPanelBrowsing,
        hasSelection = codeText.selection.length != 0
    )

    // Phase 28.2 — CodeC Keys owns key input. The 28.1 spike certified this
    // lever (S2 = programmatic VM edits, the grid never fights an IME): with
    // the grid up, sora's SOFT input is switched off — the editor keeps focus
    // and the caret, hardware keyboards keep working (sora's own
    // hard-keyboard rule), and an interactive run waiting for stdin hands
    // the IME straight back (23.2 law). Leaving the screen always restores
    // the system keyboard: no other surface can inherit a dead IME.
    val codecKeysUp = codecKeysOn && keysVisible
    LaunchedEffect(codecKeysUp) { soraEditor.setSoftKeyboardEnabled(!codecKeysUp) }
    DisposableEffect(soraEditor) {
        onDispose { soraEditor.setSoftKeyboardEnabled(true) }
    }
    // Phase 32.1 — tell the app scaffold whether CodeC Keys is on screen so
    // the 5-tab bar can hide (one meaning row: code → strip → keys). Cleared
    // on dispose so no other surface inherits a stale "keys visible" signal.
    LaunchedEffect(codecKeysUp) { EditorChromeState.setKeysVisible(codecKeysUp) }
    // Back routing still needs to know whether an editor-owned modal is open.
    val editorModalOpen = showUnsavedDialog || showRenameDialog || showMoreMenu ||
        showSaveToProject || showGoToLineDialog ||
        showCodecConfig || showDiagnosticsDialog ||
        installPrompt != null || runChooserDefault != null || guiOffer != null
    // Phase 57.3 — the pill: the VM owns WHICH message is owed, the screen owns
    // how long it stays. The timer is re-keyed by the message, so two pills in a
    // row each get their full window (a second refresh must not inherit the
    // first one's remainder).
    val notice by viewModel.notice.collectAsState()
    LaunchedEffect(notice) {
        if (notice != null) {
            kotlinx.coroutines.delay(NoticePolicy.AUTO_DISMISS_MS)
            viewModel.clearNotice()
        }
    }
    // Phase 60 — the editor owns the tab-row flag but the bar it also parks
    // lives in the app scaffold, so the fact is published exactly like the
    // keyboard's (and cleared on dispose for the same reason).
    LaunchedEffect(tabsHidden) { EditorChromeState.setTabsHidden(tabsHidden) }
    DisposableEffect(Unit) {
        onDispose {
            EditorChromeState.setKeysVisible(false)
            // A stale "hidden" would greet the next visit with a parked bar.
            EditorChromeState.setTabsHidden(false)
        }
    }
    var codecKeysLayer by remember { mutableStateOf(KeyboardLayers.LETTERS) }
    var codecKeysShift by remember { mutableStateOf(ShiftState.OFF) }
    // Ghost law (27.1) rides the keyboard too: the TAB / → caps take their
    // dual mood while a ghost is visible — same function the strip uses.
    val codecKeysLetters = remember(codecKeysLayoutJson, completionSurface, codecKeysHeight) {
        val devOverride =
            if (codecKeysLayoutJson.isNotBlank()) KeyboardLayoutCodec.deserialize(codecKeysLayoutJson) else null
        (devOverride ?: KeyboardDefaults.codeQwerty { row ->
            EditorKeySet.keysWithGhostMood(row, completionSurface)
        }).copy(heightScale = codecKeysHeight)
    }
    val codecKeysSymbols = remember(completionSurface, codecKeysHeight) {
        KeyboardDefaults.symbols { row -> EditorKeySet.keysWithGhostMood(row, completionSurface) }
            .copy(heightScale = codecKeysHeight)
    }

    val stripContext = remember(
        stripVisible, outputState.waitingForInput, completionSettings,
        completionModel, language, codeText.selection, codeText.text.length
    ) {
        SuggestionStripModel.stripContextFor(
            stripVisible = stripVisible,
            runWaiting = outputState.waitingForInput,
            settings = completionSettings,
            items = completionModel.items,
            ghost = if (completionSettings.ghost) completionModel.ghost else GhostState.Hidden,
            dismissedAnchor = completionModel.dismissedAnchor,
            prefixAnchor = completionModel.prefixAnchor,
            hasSelection = codeText.selection.length != 0,
            textLength = codeText.text.length,
            language = language,
            acceptCounts = completionModel.acceptCounts,
            // Phase 57.2 — the chips are typing chrome: they dock with a
            // keyboard (the IME or CodeC Keys) and never without one. The key
            // caps stay either way (122157 has the touch row alone).
            typingSurfaceUp = imeVisible || codecKeysUp
        )
    }
    // Phase 23.2 — the run keys are VM actions, not editor buffer edits.
    val handleRunKey: (RunKey) -> Unit = { action ->
        when (action) {
            // Phase 70.1 — Q3: with the panel collapsed, ↵ opens the field
            // first (the strip's “tap to answer”); once it is there, ↵ submits.
            RunKey.SUBMIT -> {
                if (outputState.waitingForInput && !outputExpanded) {
                    viewModel.toggleOutput()
                } else {
                    viewModel.submitInput(context)
                }
            }
            RunKey.INTERRUPT -> viewModel.interruptRun()
            RunKey.TAB -> viewModel.appendInput("\t")
            RunKey.HISTORY_UP, RunKey.HISTORY_DOWN -> Unit
            // Phase 26.1 — run popups (HOME/END/PGUP/PGDN) send cursor/escape sequences to the PTY input line where useful.
            RunKey.HOME -> viewModel.appendInput("\u001b[H")
            RunKey.END -> viewModel.appendInput("\u001b[F")
            RunKey.PAGE_UP -> viewModel.appendInput("\u001b[5~")
            RunKey.PAGE_DOWN -> viewModel.appendInput("\u001b[6~")
        }
    }
    // Phase 27 — completions are phone-native now: the top item paints as
    // inline GHOST text at the caret (27.1, sora inlay hint), multiple items
    // fill the chip strip above the keyboard (27.2), and sora's NATIVE panel
    // remains ONLY as the explicit "⌄ more" browse surface — the auto popup
    // on every keystroke is gone, Enter is sacred, and one Settings master
    // switch removes the whole feature (CompletionPolicy / 27.3 law). The
    // items still come from the same Phase 12/22 engine, now driven by the
    // VM's instant + debounced pipeline.

    val isWebProject = remember(currentProject) {
        currentProject?.let { name ->
            ProjectManager(context).project(name)?.config?.type?.equals("web", ignoreCase = true)
        } == true
    }

    fun projectRunCommandOrNull(): String? {
        val project = currentProject ?: return null
        if (!viewModel.saveFile(context)) return null
        val info = ProjectManager(context).project(project) ?: return null
        if (info.config.type.equals("web", ignoreCase = true)) return null
        return TerminalHandoff.projectRunCommand(info.root.absolutePath, info.config)
    }

    // Phase 16 — the preview/Launch target: Spck's "Launch default" wins over
    // the config entry; a `web` project still falls back to its entry, and RUN
    // ▶ keeps its Phase 11/14 behavior (this only refines WHICH page opens).
    fun webDefaultEntryOrNull(): String? {
        val project = currentProject ?: return null
        // Phase 46.2 — a peek previews only its own file; project-default
        // resolution is PROJECT chrome.
        if (!projectChrome) return null
        if (!viewModel.saveFile(context)) return null
        val info = ProjectManager(context).project(project) ?: return null
        val isWeb = info.config.type.equals("web", ignoreCase = true)
        // Phase 33 — the launch default can now be a C/Python run file too;
        // the PREVIEW default only ever uses it when it names an HTML file,
        // else it falls back to the config entry (index.html).
        val candidate = launchDefault?.takeIf { WebFileSupport.isHtml(it) }
            ?: info.config.entry.takeIf { isWeb } ?: return null
        val entry = ProjectPathUtils.sanitizeRelativePath(candidate) ?: return null
        val target = ProjectPathUtils.resolveInside(info.root, entry) ?: return null
        return entry.takeIf { target.isFile && WebFileSupport.isHtml(target.name) }
    }

    /** The file the 👁 button previews: the active HTML/MD file, else the project default. */
    fun previewEntryOrNull(): String? {
        val name = viewModel.fileName.value
        return if (WebFileSupport.isPreviewable(name)) {
            if (viewModel.saveFile(context)) name else null
        } else {
            webDefaultEntryOrNull()
        }
    }

    // Phase 33 — RUN ▶ asks "default file or the open file" when the user has
    // SET a default (ProjectConfig.launchDefault) that differs from the file
    // currently open. No default set → RUN runs the open file directly. The
    // decision is pure (ProjectRunTarget); the helpers below carry it out.
    fun runChooserEntryOrNull(): String? {
        val project = currentProject ?: return null
        // Phase 46.2 — in SINGLE_FILE mode RUN ▶ means THIS file; the
        // default-vs-open chooser is PROJECT chrome.
        if (!projectChrome) return null
        val info = ProjectManager(context).project(project) ?: return null
        return ProjectRunTarget.chooserDefault(info.root, info.config.launchDefault, currentFileName)
    }

    /**
     * RUN the file that is open, by ITS OWN type: HTML/MD previews; a runnable
     * source (C/Python/…) runs in the panel even inside a `web` project
     * (Phase 33: "html project with c files"); otherwise a web project
     * previews its entry and anything else reports "no run profile".
     * Phase 68.1: MD preview via Run, no extra button (owner Q4=C).
     */
    fun runOpenFile() {
        if (WebFileSupport.isPreviewable(currentFileName)) {
            val entry = previewEntryOrNull()
            if (entry != null) {
                onOpenPreview(currentProject, entry)
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.file_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else if (ProjectRunTarget.isRunnableSource(currentFileName)) {
            viewModel.runActiveFile(context)
        } else if (isWebProject) {
            val entry = webDefaultEntryOrNull()
            if (entry != null) {
                onOpenPreview(currentProject, entry)
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.default_run_page_missing),
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            viewModel.runActiveFile(context)
        }
    }

    /** RUN the project's default file (HTML/MD → preview, else compile/run). */
    fun runDefaultFile(entryRel: String) {
        if (WebFileSupport.isPreviewable(entryRel)) {
            onOpenPreview(currentProject, entryRel)
        } else {
            viewModel.runFile(context, entryRel)
        }
    }
    LaunchedEffect(userMessage) {
        val message = userMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeMessage()
        }
    }

    // Auto-save: leaving the editor (tab switch, deep link, back) saves any
    // unsaved buffer immediately instead of waiting for the debounce.
    DisposableEffect(Unit) {
        onDispose { viewModel.flushAutoSave() }
    }

    // Phase 25.2 — the find bar's match highlighting rides sora's own
    // searcher (matches are drawn by the editor surface itself); navigation
    // stays on the VM (findNext/findPrev set the selection, which the bridge
    // mirrors into sora's caret).
    LaunchedEffect(findState.visible, findState.query) {
        val searcher = soraEditor.searcher
        if (findState.visible && findState.query.isNotEmpty()) {
            runCatching {
                val type = when {
                    findState.options.regex -> io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions.TYPE_REGULAR_EXPRESSION
                    findState.options.wholeWord -> io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions.TYPE_WHOLE_WORD
                    else -> io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions.TYPE_NORMAL
                }
                searcher.search(
                    findState.query,
                    io.github.rosemoe.sora.widget.EditorSearcher.SearchOptions(
                        type,
                        !findState.options.matchCase
                    )
                )
            }
        } else {
            runCatching { searcher.stopSearch() }
        }
    }

    // Phase 22.1 — narrowed keys: the tab strip only depends on the tab list,
    // which tab is active, and the active tab's dirty flag. Keying it on the
    // live buffer rebuilt every tab model on every keystroke.
    val tabViews = remember(openTabs, activeTabPath, isDirty) {
        openTabs.map { tab ->
            if (tab.relativePath == activeTabPath) {
                // The active tab's truth is the live buffer + VM dirtiness
                // (Phase 22.5: its `buffer` stash is deliberately stale
                // between boundaries, so it must NOT be read here).
                EditorTabUi(tab.relativePath, tab.displayName, isDirty)
            } else {
                EditorShellUi.tabModel(tab.relativePath, tab.buffer.text, tab.savedText)
            }
        }
    }


    // Phase 14 — when RUN ▶ detects a server's bind line, open the Web Preview
    // on that URL. rememberUpdatedState keeps the callback fresh without
    // restarting the effect, and the handler survives navigation. Auto
    // projects detected as static web (index.html) use the same preview
    // navigation as `web` projects.
    val openPreviewUrlState = rememberUpdatedState(onOpenPreviewUrl)
    val openPreviewState = rememberUpdatedState(onOpenPreview)
    // Phase 107.2 — the GUI offer is the ViewModel's; the run is the activity's.
    val openGuiRunState = rememberUpdatedState(onGuiRun)
    LaunchedEffect(Unit) {
        viewModel.setServerReadyHandler { project, url -> openPreviewUrlState.value(project, url) }
        viewModel.setWebPreviewHandler { project, entry -> openPreviewState.value(project, entry) }
        viewModel.setGuiRunHandler { request -> openGuiRunState.value(request) }
    }

    // Phase 16 — the drawer tree + git meta refresh on open (and the tree once
    // per folder switch so the launch-default marker is live even when closed).
    // Phase 46.2 — a SINGLE_FILE peek carries no tree and no git, so neither
    // refresh runs in that mode (the PROJECTS list reads its own data).
    LaunchedEffect(currentProject) {
        if (projectChrome) viewModel.refreshFileEntries(context)
    }
    LaunchedEffect(drawerState.currentValue, currentProject) {
        if (drawerState.currentValue == DrawerValue.Open) {
            if (projectChrome) {
                viewModel.refreshFileEntries(context)
                viewModel.refreshGitMeta(context)
            }
        } else {
            // Phase 47.1 — the PROJECTS section's expansion is local; a
            // closed drawer forgets it (fresh read on the next expansion).
            drawerProjectsExpanded = false
        }
    }

    // Phase 49.1 — ONE router-driven handler replaces 47.1's interim drawer
    // handler AND the old dirty-buffer handler: the pure table decides, and
    // the precedence — unsaved → drawer → sheet/dialog → find bar → output
    // panel — is pinned by BackRouterTest instead of living in registration
    // order. editorDrawerOpen keys on targetValue (H2, same as closeDrawer
    // above). With the soft keyboard up, back is the user closing it — the
    // platform owns that press (the router's row-9 guard). This screen leaves
    // the route/root fields at their defaults, so it cannot pop navigation or
    // exit the app behind its own editor surface.
    // Phase 77 — the AI surface on the editor: a floating button over the code
    // area and a chat sheet (HALF in the bottom slot, FULL as an overlay), both
    // reading the ONE AiViewModel. They show only when AiGate says READY (a
    // project is open AND a key is saved), so nobody who never set AI up sees
    // either. Prompts are built at TAP time from the live buffer / latest run
    // and only ever previewed; a request leaves the phone on Send alone (D4).
    val aiAvailability = AiGate.availability(openMode, currentProject, aiState.keySaved)
    val aiReady = aiAvailability == AiAvailability.READY
    val aiSheetOpen = aiReady && aiState.sheet != AiSheetState.HIDDEN
    val aiHasSelection = !codeText.selection.collapsed
    var aiQuestion by rememberSaveable { mutableStateOf("") }
    // A key deleted, or a mode change, while the sheet is up: put it away.
    LaunchedEffect(aiReady) { if (!aiReady) aiViewModel.closeSheet() }

    val aiExplainSelection: (String) -> Unit = { question ->
        val buffer = viewModel.codeText.value
        val fileLabel = viewModel.activeTabPath.value ?: viewModel.fileName.value
        aiViewModel.preview(
            AiContextBuilder.fromSelection(
                text = buffer.text,
                selectionStart = buffer.selection.start,
                selectionEnd = buffer.selection.end,
                fileLabel = fileLabel,
                languageLabel = LanguageType.fromFileName(fileLabel).label,
                unsaved = viewModel.isDirty.value,
                question = question
            )
        )
    }
    val aiExplainError: (String) -> Unit = { question ->
        val out = viewModel.outputState.value
        val fileLabel = viewModel.activeTabPath.value ?: viewModel.fileName.value
        val root = currentProject?.let { name ->
            runCatching { ProjectManager(context).project(name)?.root?.absolutePath }.getOrNull()
        }
        aiViewModel.preview(
            AiContextBuilder.fromRunOutput(
                lines = out.lines.map { it.text },
                failed = AiGate.runFailed(
                    phaseFailed = out.phase == OutputPhase.FAILED,
                    buildExitCode = out.buildExitCode,
                    runExitCode = out.runExitCode,
                    hasDiagnostics = viewModel.diagnostics.value.isNotEmpty()
                ),
                fileLabel = fileLabel,
                languageLabel = LanguageType.fromFileName(fileLabel).label,
                // The device's directory layout is not sent.
                pathLabels = listOfNotNull(
                    root?.let { it to "" },
                    context.filesDir.absolutePath to "~app"
                ),
                question = question
            )
        )
    }
    // One tap on the bubble opens the sheet; with code selected it lands
    // already on the Explain-selection PREVIEW (still one more tap to Send).
    val aiOnBubbleTap: () -> Unit = {
        aiViewModel.openSheet(outputOpen = outputExpanded)
        if (!codeText.selection.collapsed && aiState.phase == AiPhase.IDLE) aiExplainSelection(aiQuestion)
    }
    // Phase 77.3 — "Explain with AI" on the Output panel: only after a FAILED
    // run, and only when READY; otherwise null and the panel shows nothing.
    val aiRunFailed = AiGate.runFailed(
        phaseFailed = outputState.phase == OutputPhase.FAILED,
        buildExitCode = outputState.buildExitCode,
        runExitCode = outputState.runExitCode,
        hasDiagnostics = diagnostics.isNotEmpty()
    )
    val aiExplainWithAi: (() -> Unit)? = if (aiReady && aiRunFailed) {
        {
            aiViewModel.openSheet(outputOpen = outputExpanded)
            aiExplainError("")
        }
    } else {
        null
    }
    // Phase 78 → 80 — the whole-project question. Since Level 4 both project
    // chips run through the agent: the map goes out, the model pulls the files
    // it needs with the bounded read tools, and the timeline shows each step.
    // The reader still runs on IO inside the view model; this only hands it the
    // live buffer, so a file the user is editing is never described from stale
    // disk bytes.
    val aiAskProject: (String) -> Unit = { question ->
        aiViewModel.agentAsk(
            question = question,
            openPath = viewModel.activeTabPath.value ?: viewModel.fileName.value,
            openText = viewModel.completeCode(),
            openDirty = viewModel.isDirty.value,
            dirtyBuffers = viewModel.dirtyProjectBuffers(),
            // Phase 94 — the agent's `read_run_output` tool reads this snapshot:
            // the build/run output the panel shows right now, frozen at Send.
            runOutput = outputState.lines.map { it.text }
        )
    }
    // Phase 79 → 80 — propose reviewable multi-file edits. The agent reads what
    // it needs first; its `<<<CODEC_EDIT …>>>` blocks land in the same Level 3
    // diff review, so Apply, the per-file checkboxes, the conflict prompts and
    // the 1-task undo are unchanged (D1).
    val aiProposeEdits: (String) -> Unit = { question ->
        aiViewModel.agentPropose(
            question = question,
            openPath = viewModel.activeTabPath.value ?: viewModel.fileName.value,
            openText = viewModel.completeCode(),
            openDirty = viewModel.isDirty.value,
            dirtyBuffers = viewModel.dirtyProjectBuffers(),
            // Phase 94 — same snapshot as the ask door (see `aiAskProject`).
            runOutput = outputState.lines.map { it.text }
        )
    }
    // Phase 80 — the AI asked to run the project. The tap dispatches CodeC's
    // own RUN action (`runFile`, the ▶ button's entry point) and nothing else:
    // no second runner, no terminal, no package install. If the run cannot
    // start (an install prompt, no run profile, the runner busy), the view
    // model is told immediately so the loop does not wait forever.
    val aiApproveRun: () -> Unit = {
        val target = aiState.agentRun?.target
        aiViewModel.approveAgentRun()
        viewModel.runFile(context, target)
        if (!viewModel.outputState.value.busy) {
            aiViewModel.onAgentRunNotStarted(AiCopy.AGENT_RUN_NOT_STARTED)
        }
    }
    val aiSkipRun: () -> Unit = { aiViewModel.skipAgentRun() }
    // Phase 80 (Level 4) — the run the AI asked for has finished. Hand the loop
    // a digest of CodeC's OWN run result: exit codes, the signal lines and the
    // tail, and the diagnostics for the target. The digest is exactly what the
    // timeline shows, and it is the only thing that goes back to the model.
    var previousAgentRunBusy by remember { mutableStateOf(false) }
    LaunchedEffect(outputState.busy) {
        if (previousAgentRunBusy && !outputState.busy && aiState.agentRunRunning) {
            aiViewModel.onAgentRunFinished(
                AiRunDigest.RunResult(
                    targetLabel = viewModel.activeTabPath.value ?: viewModel.fileName.value,
                    buildExitCode = outputState.buildExitCode,
                    runExitCode = outputState.runExitCode,
                    buildDurationMs = outputState.buildDurationMs,
                    runDurationMs = outputState.runDurationMs,
                    timedOut = outputState.buildExitCode == ExecutionRunner.TIMED_OUT_EXIT_CODE ||
                        outputState.runExitCode == ExecutionRunner.TIMED_OUT_EXIT_CODE,
                    outputLines = outputState.lines.map { it.text },
                    diagnosticLines = diagnostics.map { "${it.line}:${it.column}: ${it.message}" },
                    cancelled = outputState.phase == OutputPhase.CANCELLED
                )
            )
        }
        previousAgentRunBusy = outputState.busy
    }
    val aiApplyEdits: () -> Unit = {
        aiViewModel.applyProposal(
            dirtyBuffers = viewModel.dirtyProjectBuffers(),
            onApplied = { updatedPaths, deletedPaths ->
                viewModel.syncAfterAiFileChanges(context, updatedPaths, deletedPaths)
            }
        )
    }
    val aiUndoEdits: (Boolean) -> Unit = { force ->
        aiViewModel.undoLastTask(
            dirtyPaths = viewModel.dirtyProjectBuffers().keys,
            force = force,
            onUndone = { restoredPaths, deletedCreatedPaths ->
                viewModel.syncAfterAiFileChanges(context, restoredPaths, deletedCreatedPaths)
            }
        )
    }
    val aiSheet: @Composable (Boolean, Modifier) -> Unit = { full, sheetModifier ->
        AiChatSheet(
            full = full,
            state = aiState,
            imeVisible = imeVisible,
            hasSelection = aiHasSelection,
            question = aiQuestion,
            onQuestionChange = { aiQuestion = it },
            onExplainSelection = aiExplainSelection,
            onExplainError = aiExplainError,
            onAskProject = aiAskProject,
            onCancelGather = aiViewModel::cancelGather,
            // Phase 95 — after Send the composer clears, so the owner's next
            // question starts on a blank line rather than sitting over the
            // answer. The value is only display state (rememberSaveable in this
            // composable); nothing changes about what was sent (D4).
            onSend = { aiQuestion = ""; aiViewModel.send() },
            onCancelPreview = aiViewModel::cancelPreview,
            onStop = aiViewModel::stop,
            onRetry = aiViewModel::retry,
            onClear = aiViewModel::clear,
            onNewChat = aiViewModel::newChat,
            // Phase 95 — the history drawer + welcome/agreement.
            onOpenHistory = aiViewModel::openHistory,
            onCloseHistory = aiViewModel::closeHistory,
            onSwitchChat = aiViewModel::switchChat,
            onToggleChatPin = aiViewModel::toggleChatPin,
            onAcceptWelcome = aiViewModel::acceptWelcome,
            // Phase 91 — the simple/technical face (the owner's Phase 90 round).
            onToggleMode = aiViewModel::toggleMode,
            // Phase 92 — the self-check (the owner: "give some command and I will run").
            onSelfCheckStart = aiViewModel::startSelfCheck,
            onSelfCheckNext = aiViewModel::selfCheckNext,
            onSelfCheckSkip = aiViewModel::selfCheckSkip,
            onSelfCheckStop = aiViewModel::stopSelfCheck,
            onSelfCheckReport = aiViewModel::selfCheckReport,
            onSelfCheckLive = aiViewModel::selfCheckLive,
            // Phase 93 — the preflight notice's one tap: the same door the storage
            // screen and the terminal use, which asks for the route this phone has.
            onGrantAccess = { (context as? MainActivity)?.requestStoragePermissions() },
            onDismissNotice = aiViewModel::dismissNotice,
            onExpand = { aiViewModel.sheetEvent(AiSheetEvent.EXPAND) },
            onMinimize = { aiViewModel.sheetEvent(AiSheetEvent.MINIMIZE) },
            onDragEnd = { fraction -> aiViewModel.sheetEvent(AiSheetEvent.DRAG_END, fraction) },
            onProposeEdits = aiProposeEdits,
            onToggleEditFile = aiViewModel::toggleProposalFile,
            onApplyEdits = aiApplyEdits,
            onRejectProposal = aiViewModel::rejectProposal,
            onUndoEdits = aiUndoEdits,
            onDismissUndoConflict = aiViewModel::dismissUndoConflict,
            onApproveRun = aiApproveRun,
            onSkipRun = aiSkipRun,
            onContinue = aiViewModel::continueAnswer,
            // Phase 87 (Level 10, 87.6) — the read-only budget extension. Both
            // routes go through the policy; declining changes nothing at all.
            onAcceptBudget = aiViewModel::acceptBudgetExtension,
            onDeclineBudget = aiViewModel::declineBudgetExtension,
            // Phase 87 (Level 10, 87.7) — the manual backup-provider offer. It
            // switches the recipient and re-previews; it never sends (S8, D4).
            onAcceptBackup = aiViewModel::acceptBackupProvider,
            onDeclineBackup = aiViewModel::declineBackupProvider,
            // Phase 87 (Level 10, 87.8) — the read-only reviewer. It builds a
            // preview of a tool-less request; Send still performs it (D4).
            onRequestReview = aiViewModel::requestReview,
            lastRunCommand = outputState.lastTerminalCommand,
            runBusy = outputState.busy,
            modifier = sheetModifier
        )
    }

    val editorBackAction = BackRouter.decide(
        BackState(
            unsavedChanges = isDirty,
            editorDrawerOpen = drawerState.targetValue == DrawerValue.Open,
            sheetOrDialogOpen = editorModalOpen || pendingCloseTab != null,
            findBarOpen = findState.visible,
            // Hidden behind the AI sheet → not something Back can collapse.
            outputPanelExpanded = AiSheetPolicy.outputVisible(outputExpanded, aiState.sheet),
            aiSheetOpen = aiSheetOpen,
            keyboardVisible = imeVisible
        )
    )
    BackHandler(enabled = editorBackAction != BackAction.None) {
        when (editorBackAction) {
            BackAction.CollapseAiSheet -> aiViewModel.sheetEvent(AiSheetEvent.BACK)
            BackAction.ShowUnsavedDialog -> showUnsavedDialog = true
            BackAction.CloseEditorDrawer -> closeDrawer(DrawerCloseReason.BACK)
            BackAction.CloseFindBar -> viewModel.hideFind()
            BackAction.CollapseOutputPanel -> viewModel.toggleOutput()
            else -> Unit
        }
    }

    // Phase 21.2 — RUN ▶ on a file whose toolchain package is missing asks
    // before downloading anything; Install streams `pkg install -y <pkg>` into
    // the Output Panel and then continues the run automatically.
    installPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissInstall() },
            title = { Text(stringResource(R.string.install_prompt_title, prompt.displayName)) },
            text = {
                Column {
                    Text(stringResource(R.string.install_prompt_body, prompt.packageName))
                    prompt.sizeHint?.let {
                        Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                        Text(
                            text = stringResource(R.string.install_prompt_size, it),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmInstall(context) }) {
                    Text(stringResource(R.string.install_prompt_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissInstall() }) {
                    Text(stringResource(R.string.install_prompt_cancel))
                }
            }
        )
    }

    // Phase 33 — RUN ▶ chooser: a USER-set default file exists and a different
    // file is open; let the user pick which one RUN means. Tapping outside
    // dismisses without running anything.
    runChooserDefault?.let { defaultEntry ->
        AlertDialog(
            onDismissRequest = { runChooserDefault = null },
            title = { Text(stringResource(R.string.run_chooser_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.run_chooser_body,
                        defaultEntry.substringAfterLast('/'),
                        currentFileName.substringAfterLast('/')
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    runChooserDefault = null
                    runDefaultFile(defaultEntry)
                }) {
                    Text(stringResource(R.string.run_chooser_run, defaultEntry.substringAfterLast('/')))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    runChooserDefault = null
                    runOpenFile()
                }) {
                    Text(stringResource(R.string.run_chooser_run, currentFileName.substringAfterLast('/')))
                }
            }
        )
    }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(currentFileName.substringAfterLast('/')) }
        AlertDialog(
            onDismissRequest = { if (!isRenaming) showRenameDialog = false },
            title = { Text(stringResource(R.string.rename_file)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.file_name)) },
                    singleLine = true,
                    enabled = !isRenaming
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isRenaming,
                    onClick = {
                        if (newName.isNotBlank()) {
                            viewModel.updateFileName(context, newName) { renamed ->
                                onFileRenamed(renamed)
                                showRenameDialog = false
                            }
                        }
                    }
                ) { Text(stringResource(R.string.rename)) }
            },
            dismissButton = {
                TextButton(enabled = !isRenaming, onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Phase 107.2 — a tkinter/turtle script: GUI mode is offered, never
    // switched on silently. Dismissing runs nothing; the two buttons are
    // remembered for this file for the rest of the session (the no-nag law).
    guiOffer?.let { offer ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelGuiOffer() },
            title = { Text(stringResource(R.string.gui_offer_title)) },
            text = { Text(stringResource(R.string.gui_offer_text, offer.names.joinToString(", "))) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmGuiRun() }) {
                    Text(stringResource(R.string.gui_offer_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.declineGuiRun(context) }) {
                    Text(stringResource(R.string.gui_offer_no))
                }
            },
        )
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text(stringResource(R.string.unsaved_changes)) },
            text = { Text(stringResource(R.string.unsaved_changes_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveFile(context)
                    showUnsavedDialog = false
                    onNavigateBack()
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showUnsavedDialog = false
                    onNavigateBack()
                }) { Text(stringResource(R.string.discard)) }
            }
        )
    }

    pendingCloseTab?.let { closingPath ->
        AlertDialog(
            onDismissRequest = { pendingCloseTab = null },
            title = { Text(stringResource(R.string.close_tab)) },
            text = {
                Text(
                    stringResource(
                        R.string.close_tab_unsaved_message,
                        closingPath.substringAfterLast('/')
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.closeTab(context, closingPath, saveFirst = true)
                    pendingCloseTab = null
                }) { Text(stringResource(R.string.save_and_close)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        viewModel.closeTab(context, closingPath, saveFirst = false)
                        pendingCloseTab = null
                    }) { Text(stringResource(R.string.discard)) }
                    TextButton(onClick = { pendingCloseTab = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        )
    }

    if (showDiagnosticsDialog) {
        AlertDialog(
            onDismissRequest = { showDiagnosticsDialog = false },
            title = { Text(stringResource(R.string.diagnostics)) },
            text = {
                if (diagnostics.isEmpty()) {
                    Text(stringResource(R.string.no_diagnostics))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(CodecTokens.space(Space.M))) {
                        diagnostics.forEach { diagnostic ->
                            val label = if (diagnostic.severity == DiagnosticSeverity.ERROR) {
                                stringResource(R.string.diagnostic_error)
                            } else {
                                stringResource(R.string.diagnostic_warning)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.jumpToDiagnostic(diagnostic)
                                        showDiagnosticsDialog = false
                                    }
                                    .padding(vertical = CodecTokens.space(Space.XXS))
                            ) {
                                Text(
                                    text = "$label · L${diagnostic.line}:${diagnostic.column}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (diagnostic.severity == DiagnosticSeverity.ERROR) {
                                        Color(0xFFFF5555)
                                    } else {
                                        Color(0xFFFFB347)
                                    }
                                )
                                Text(
                                    text = diagnostic.message,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (CompilerDiagnostics.semicolonFixLabel(diagnostic) != null) {
                                    TextButton(
                                        onClick = {
                                            viewModel.applyQuickFix(diagnostic)
                                        },
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                            horizontal = CodecTokens.space(Space.NONE),
                                            vertical = CodecTokens.space(Space.NONE)
                                        )
                                    ) {
                                        Text(
                                            stringResource(R.string.fix_add_semicolon),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton(
                        enabled = diagnostics.isNotEmpty(),
                        onClick = { viewModel.clearDiagnostics() }
                    ) { Text(stringResource(R.string.clear_action)) }
                    TextButton(onClick = { showDiagnosticsDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        // The Recent list under the card: the projects on this device, newest
        // first, with the age and the (real) External badge. Read only while
        // the Navigation slot is the one on screen.
        val panelOpen = drawerState.currentValue == DrawerValue.Open ||
            drawerState.isAnimationRunning
        val recentRows = remember(sidePanel, panelOpen, currentProject) {
            if (sidePanel != RailPanel.NAVIGATION || !panelOpen) {
                emptyList()
            } else {
                runCatching {
                    val manager = ProjectManager(context)
                    val entries = manager.listProjects().map { info ->
                        RecentProjects.Entry(
                            id = info.name,
                            name = info.name,
                            lastOpenedMillis = info.root.lastModified(),
                            rootPath = info.root.absolutePath
                        )
                    }
                    RecentProjects.build(
                        entries = entries,
                        nowMillis = System.currentTimeMillis(),
                        privateRoot = manager.projectsRoot().absolutePath,
                        externalRoot = context.getExternalFilesDir(null)
                            ?.let { File(it, "CodeC/projects").absolutePath }
                    )
                }.getOrDefault(emptyList())
            }
        }

        // Phase 73.7 — one action, two doors: the drawer footer's Source
        // Control row and the hub ⋮ both land on the panel's Repository
        // slot (the full git panel lives there now — the sheet is gone).
        // Scratch mode still toasts: there is no project to show.
        val openSourceControl: () -> Unit = {
            if (currentProject != null) {
                sidePanel = RailPanel.REPOSITORY
                uiScope.launch { drawerState.open() }
            } else {
                Toast.makeText(context, context.getString(R.string.editor_scratch_mode), Toast.LENGTH_SHORT).show()
            }
        }

        // The panel's Search slot: one query, the five glyphs' options, and the
        // same capped, in-project walk the pure engine pins on the host.
        LaunchedEffect(searchQuery, searchOptions, currentProject, sidePanel) {
            val key = searchKey
            searchHits = emptyList()
            searchResultKey = null
            searchMessage = null
            searchCapped = false
            val query = key.first
            val project = key.third
            if (query.isBlank()) { searchResultKey = key; return@LaunchedEffect }
            if (project == null) {
                searchMessage = "Choose a project to search saved files"
                searchResultKey = key
                return@LaunchedEffect
            }
            if (ProjectSearch.patternFor(query, key.second) == null) {
                searchMessage = "Invalid regular expression"
                searchResultKey = key
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(200)
            try {
                val root = ProjectManager(context).project(project)?.root
                if (root == null || !root.isDirectory) error("Project is no longer available")
                var unreadable = false
                val hits = withContext(Dispatchers.IO) {
                    val job = coroutineContext[kotlinx.coroutines.Job]
                    ProjectSearch.search(root, query, key.second, ProjectSearch.MAX_HITS + 1,
                        checkActive = { if (job?.isActive == false) throw kotlinx.coroutines.CancellationException() },
                        onUnreadable = { unreadable = true })
                }
                searchHits = hits.take(ProjectSearch.MAX_HITS)
                searchCapped = hits.size > ProjectSearch.MAX_HITS
                if (unreadable) searchMessage = "Some files could not be read; results may be incomplete"
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                searchMessage = "Could not search this project. Edit the query or reopen Search to retry."
            }
            searchResultKey = key
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            // Phase 25.2 device-round 3 (owner report): the edge-swipe zone
            // covers the editor's line-number gutter, so vertical scrolls
            // starting there (any slight horizontal drift) opened the file
            // drawer mid-scroll. The gesture stays available only when no
            // file is on screen; with a file open, use the folder button.
            gesturesEnabled = activeTabPath == null && currentFileName.isEmpty(),
            // Phase 55 — the ☰ opens the SIDE PANEL (the shots' shape): a rail
            // of five slots, the 3 × 2 Navigation card, Recent, Files, Search and
            // Repository. The project tree itself is unchanged and rides in the
            // Files slot; the bottom bar is untouched (the owner kept it).
            drawerContent = {
                EditorSidePanel(
                    panel = sidePanel,
                    onSelectPanel = { slot -> sidePanel = slot },
                    selectedCell = SidePanelPlan.SELECTED_CELL,
                    onNavCell = { cell ->
                        when (cell) {
                            // The Projects screen — the door Phase 56 leaves the
                            // bar's tab for. A tab-style close: the panel goes,
                            // the screen stays.
                            NavCell.PROJECTS -> {
                                uiScope.launch { drawerState.close() }
                                onOpenProjectsHub()
                            }
                            // Editor IS this screen: the cell just puts the
                            // panel away again.
                            NavCell.EDITOR -> closeDrawer(DrawerCloseReason.CLOSE_BUTTON)
                            NavCell.SETTINGS -> {
                                uiScope.launch { drawerState.close() }
                                onOpenSettings()
                            }
                            NavCell.TERMINAL -> {
                                uiScope.launch { drawerState.close() }
                                onOpenInTerminal(null)
                            }
                            NavCell.PACKAGES -> {
                                uiScope.launch { drawerState.close() }
                                onOpenPackages()
                            }
                        }
                    },
                    recent = recentRows,
                    onRecentRow = { row ->
                        // A recent row is "take me there": the same context
                        // switch the drawer's PROJECTS list runs, then the panel
                        // gets out of the way.
                        uiScope.launch { drawerState.close() }
                        viewModel.switchContext(context, row.id)
                        runCatching { ProjectManager(context).project(row.id) }
                            .getOrNull()
                            ?.let(onProjectSelected)
                    },
                    search = SearchPanelState(
                        query = searchQuery,
                        options = searchOptions,
                        hits = if (searchResultKey == searchKey) searchHits else emptyList(),
                        projectName = currentProject,
                        searching = searchQuery.isNotBlank() && searchResultKey != searchKey,
                        message = if (searchResultKey == searchKey) searchMessage else null,
                        capped = searchResultKey == searchKey && searchCapped
                    ),
                    onSearchQuery = { text -> searchQuery = text },
                    onSearchOptions = { options -> searchOptions = options },
                    onSearchHit = { hit ->
                        val project = searchResultKey?.third
                        if (searchResultKey == searchKey && project != null &&
                            viewModel.openSearchHit(context, project, hit)) {
                            closeDrawer(DrawerCloseReason.FILE_OPENED)
                        }
                    },
                    onClearSearch = {
                        searchQuery = ""
                        searchHits = emptyList()
                    },
                    // Phase 73.7 — the Repository slot hosts the full Source
                    // Control panel (install / init / changes / dialogs):
                    // the owner's screenshots show git living inside the
                    // side panel, not in a bottom sheet. Scratch mode has
                    // no project, so it keeps a one-line empty state.
                    repositoryContent = {
                        val gitRoot = currentProject?.let {
                            runCatching { ProjectManager(context).project(it)?.root }.getOrNull()
                        }
                        if (gitRoot != null) {
                            GitControlPanel(
                                projectRoot = gitRoot,
                                // Phase 39 device follow-up — keep editor
                                // buffers in lockstep with the checked-out
                                // branch (flush before, reload after).
                                onBeforeBranchSwitch = { viewModel.prepareForBranchSwitch(context) },
                                onAfterBranchSwitch = { viewModel.reloadAfterBranchSwitch(context) },
                                // Phase 73.3 — the panel's "Git Credentials"
                                // item reuses the same jump the drawer footer
                                // already has.
                                onOpenSettings = onOpenSettings
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.panel_repository_no_project),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(CodecTokens.space(Space.L))
                            )
                        }
                    },
                    repositoryBadgeCount = gitChangeCount,
                    // Phase 76 — the AI slot. Prompts are built at TAP time
                    // from the live buffer / latest run (never in the
                    // background), and the panel only ever previews them; a
                    // request leaves the phone only on its Send button (D4).
                    aiContent = {
                        // Phase 77.3 — the ✨ slot is AI HOME only: setup,
                        // model, Test, Delete key, Show AI button, Open AI
                        // chat. The chat itself is the sheet over the code.
                        AiHome(
                            state = aiState,
                            availability = aiAvailability,
                            onSaveKey = aiViewModel::saveKey,
                            onSaveModel = aiViewModel::saveModel,
                            onTest = aiViewModel::testConnection,
                            onDeleteKey = aiViewModel::deleteKey,
                            onShowBubbleChange = aiViewModel::setShowBubble,
                            onOpenChat = {
                                // The drawer leaves with what it opened (like a file row).
                                closeDrawer(DrawerCloseReason.FILE_OPENED)
                                aiViewModel.openSheet(outputOpen = outputExpanded)
                            },
                            onOutputConflictChange = aiViewModel::setOutputConflict,
                            onSelectProvider = aiViewModel::selectProvider,
                            onStop = aiViewModel::stop,
                            // Phase 87 (Level 10): the nine bounded agent controls.
                            // Each is clamped by AiOptionsPolicy before it is stored
                            // (S9), and *Clear now* reports the store's real result.
                            onOptionsChange = aiViewModel::setOptions,
                            onClearTaskMemory = {
                                aiViewModel.clearTaskMemoryNow { cleared ->
                                    aiViewModel.notice(
                                        if (cleared) AiCopy.TASK_MEMORY_CLEARED
                                        else AiCopy.TASK_MEMORY_CLEAR_EMPTY
                                    )
                                }
                            }
                        )
                    },
                    files = {
                EditorProjectDrawer(
                    projectName = currentProject,
                    branch = gitBranch,
                    changeCount = gitChangeCount,
                    entries = visibleEntries,
                    collapsedDirs = displayedCollapsed,
                    selectedPath = activeTabPath ?: currentFileName,
                    launchDefault = launchDefault,
                    gitBadges = gitBadges,
                    allCollapsed = allCollapsed,
                    // Phase 46.2 — the peek's drawer has no tree and no git.
                    showProjectTree = projectChrome,
                    // Phase 47.1 — the header tap EXPANDS the list (the
                    // Open-folder dialog is retired); the ✕ closes and does
                    // nothing else.
                    onSwitchProject = { drawerProjectsExpanded = !drawerProjectsExpanded },
                    onClose = { closeDrawer(DrawerCloseReason.CLOSE_BUTTON) },
                    projects = drawerProjectRows,
                    projectsExpanded = drawerProjectsExpanded,
                    onToggleProjects = { drawerProjectsExpanded = !drawerProjectsExpanded },
                    onSelectProject = { contextName ->
                        // Exactly the pair the retired dialog ran — one code
                        // path, two entry points (PART_47_1 §2).
                        contextName?.let { name ->
                            runCatching { ProjectManager(context).project(name) }
                                .getOrNull()?.let(onProjectSelected)
                        }
                        viewModel.switchContext(context, contextName)
                        // Device round 2 (owner: a pick "closes the pop up of
                        // the file selection option [but] it should drop down
                        // all the available projects") — a pick STAYS: the
                        // switch happens behind the drawer, the list stays
                        // dropped-down with the new current project marked,
                        // and the tree refreshes under it. The old
                        // close-unless-the-tour-waits guard is gone: staying
                        // is the behaviour for EVERYBODY, which also makes
                        // the tour's drawer beats unreachable-to-break.
                    },
                    onNewProject = {
                        // Navigation-driven close (not a policy reason): the
                        // row's action is the Projects tab, where project
                        // creation lives — the drawer never creates projects.
                        uiScope.launch { drawerState.close() }
                        onOpenProjects()
                    },
                    onSourceControl = openSourceControl,
                    onSwitchBranch = {
                        val root = currentProject?.let {
                            runCatching { ProjectManager(context).project(it)?.root }.getOrNull()
                        }
                        if (root != null) gitBranchDialogRoot = root else Toast.makeText(
                            context,
                            context.getString(R.string.editor_scratch_mode),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onNewFile = { parent ->
                        entryName = ""
                        pendingCreate = parent to false
                    },
                    onNewFolder = { parent ->
                        entryName = ""
                        pendingCreate = parent to true
                    },
                    // Phase 57.3 — the tree's OWN Refresh: the one re-read the
                    // user asked for, and the only one that confirms itself.
                    fileSearchOpen = fileSearchOpen,
                    fileSearchQuery = fileSearchQuery,
                    onFileSearchQuery = { fileSearchQuery = it },
                    onCloseFileSearch = { fileSearchOpen = false; fileSearchQuery = "" },
                    onSearch = { fileSearchOpen = !fileSearchOpen; if (!fileSearchOpen) fileSearchQuery = "" },
                    onLocate = { fileSearchQuery = ""; viewModel.revealActiveFile() },
                    onShareFile = { exportFile(it, true) },
                    onDownloadFile = { exportFile(it, false) },
                    onRefresh = { viewModel.refreshFilesFromUser(context) },
                    onToggleCollapseAll = {
                        if (fileSearchQuery.isNotBlank()) {
                            searchCollapsed = if (allCollapsed) emptySet() else FileTreeCollapse.allDirs(filteredEntries)
                        } else if (allCollapsed) viewModel.expandAllDirectories() else viewModel.collapseAllDirectories()
                    },
                    onOpenEntry = { entry ->
                        if (entry.isDirectory) {
                            if (fileSearchQuery.isNotBlank()) {
                                searchCollapsed = searchCollapsed.toMutableSet().apply {
                                    if (!add(entry.relativePath)) remove(entry.relativePath)
                                }
                            } else viewModel.toggleDirectory(entry.relativePath)
                        } else {
                            viewModel.openFile(context, entry.projectName, entry.relativePath)
                            closeDrawer(DrawerCloseReason.FILE_OPENED)
                        }
                    },
                    onRenameEntry = { pendingRenameEntry = it },
                    onDeleteEntry = { pendingDelete = it },
                    onRunInTerminal = { entry ->
                        val rootDir = if (entry.projectName != null) {
                            runCatching { ProjectManager(context).project(entry.projectName)?.root }.getOrNull()
                        } else {
                            runCatching { FileManager(context).getProjectDir() }.getOrNull()
                        }
                        val command = if (rootDir == null) null else if (entry.projectName != null) {
                            TerminalHandoff.projectFileRunCommand(rootDir, entry.relativePath)
                        } else {
                            TerminalHandoff.compileAndRunCommand(
                                File(rootDir, entry.relativePath).absolutePath
                            )
                        }
                        if (command != null) {
                            uiScope.launch { drawerState.close() }
                            onOpenInTerminal(command)
                        }
                    },
                    onLaunchEntry = { entry ->
                        uiScope.launch { drawerState.close() }
                        onOpenPreview(entry.projectName, entry.relativePath)
                    },
                    onSetLaunchDefault = { viewModel.setLaunchDefault(context, it.relativePath) },
                    onClearLaunchDefault = { viewModel.setLaunchDefault(context, null) },
                    onCopyPath = { entry ->
                        val path = runCatching {
                            val root = entry.projectName?.let {
                                runCatching { ProjectManager(context).project(it)?.root }.getOrNull()
                            } ?: runCatching { FileManager(context).getProjectDir() }.getOrNull()
                            if (root != null) File(root, entry.relativePath).absolutePath else entry.relativePath
                        }.getOrDefault(entry.relativePath)
                        clipboard.setText(AnnotatedString(path))
                        Toast.makeText(context, R.string.path_copied, Toast.LENGTH_SHORT).show()
                    }
                        )
                    }
                )
            }
        ) {
        // Phase 22.3 — the editor owns its IME inset. MainActivity already
        // opted into edge-to-edge (`enableEdgeToEdge()` =
        // `setDecorFitsSystemWindows(false)`), so the keyboard no longer
        // resizes the window by itself; `imePadding()` reserves exactly the
        // keyboard's height at the bottom of the editor column. That both
        // keeps the caret visible and lets the keys row (Phase 22.2) ride
        // directly on top of the keyboard. Only EditorScreen is padded —
        // Terminal/Settings keep their own inset handling.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // Phase 51.2 slot: run_action
            // Phase 68.1 — compact top bar like Spck: 48dp, breadcrumb for nested files,
            // no extra spaces. The file's mark + breadcrumb + dirty, then search + run.
            val breadcrumbText = remember(currentFileName, isDirty) {
                val dirtySuffix = if (isDirty) " *" else ""
                if (currentFileName.contains("/")) {
                    currentFileName.replace("/", " > ") + dirtySuffix
                } else {
                    currentFileName + dirtySuffix
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CodecTokens.space(Space.HUGE))
                    .background(MaterialTheme.colorScheme.surface),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDrawerTap) {
                    Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.project_files))
                }
                FileIconView(
                    name = currentFileName,
                    modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.NAV))
                )
                Spacer(Modifier.width(CodecTokens.space(Space.XS)))
                Text(
                    text = breadcrumbText,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showRenameDialog = true },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(onClick = {
                    if (findState.visible) viewModel.hideFind() else viewModel.showFind()
                }) {
                    Icon(Icons.Default.Search, contentDescription = stringResource(R.string.find), modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.ACTION)))
                }
                if (LanguageRegistry.testProfileForFile(currentFileName) != null) {
                    IconButton(onClick = { viewModel.runTests(context) }) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = stringResource(R.string.run_tests),
                            tint = RunGreen,
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.ACTION))
                        )
                    }
                }
                val onRunTap: () -> Unit = {
                    val defaultEntry = runChooserEntryOrNull()
                    if (defaultEntry != null) {
                        runChooserDefault = defaultEntry
                    } else {
                        runOpenFile()
                    }
                }
                val runButtonState = RunButtonState(
                    running = outputState.busy,
                    hasOpenFile = openTabs.isNotEmpty() || currentFileName.isNotEmpty(),
                )
                val runRole = RunButtonStyle.roleFor(runButtonState)
                IconButton(
                    onClick = onRunTap,
                    enabled = RunButtonStyle.isEnabled(runButtonState)
                ) {
                    if (RunButtonStyle.showsRunning(runButtonState)) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.ACTION)),
                            strokeWidth = 2.dp,
                            color = RunGreen
                        )
                    } else {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.run),
                            tint = if (runRole == RunButtonRole.HERO) RunGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.NAV))
                        )
                    }
                }
            }

            // Phase 57.1 — the shots' second row: the open tabs under the
            // file's name, with the editor-menu cell at their right edge. The
            // Phase 50.4 crossfade keeps its job (the row arrives and leaves
            // with the tab set); only its home moved out of the app bar — the
            // shots lay the tabs out as a row of their own, and a tab must
            // never take the file's NAME away from the top row.
            Crossfade(
                targetState = tabViews.isEmpty(),
                animationSpec = motion.floatOrSnap(CodecMotion.crossfadeSpec)
            ) { noTabs ->
                if (!noTabs) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Phase 51.2 slot: tab_bar
                        // Phase 60 — "Hide tabs" folds the strip into its reveal
                        // bar. The cell beside it is deliberately outside this
                        // choice: the editor's own action list (undo, save,
                        // format, rename, line endings…) lives there, and hiding
                        // the tabs must never hide the editor's actions with
                        // them.
                        if (tabsHidden) {
                            TabRowRevealStrip(
                                onReveal = { tabsHidden = false },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            EditorTabBar(
                                tabs = tabViews,
                                activePath = activeTabPath,
                                onSelect = { path -> viewModel.selectTab(path) },
                                onClose = { path ->
                                    val dirty = if (path == activeTabPath) {
                                        isDirty
                                    } else {
                                        openTabs.firstOrNull { it.relativePath == path }
                                            ?.let { it.buffer.text != it.savedText } == true
                                    }
                                    if (dirty) {
                                        pendingCloseTab = path
                                    } else {
                                        viewModel.closeTab(context, path, saveFirst = false)
                                        haptics.perform(HapticMoment.TAB_CLOSED)
                                    }
                                },
                                onCloseOthers = { path -> viewModel.closeOtherTabs(context, path) },
                                onCloseAll = { viewModel.closeAllTabs(context) },
                                onCloseUnmodified = { viewModel.closeUnmodifiedTabs(context) },
                                onHideTabs = { tabsHidden = true },
                                onCopyPath = { path ->
                                    clipboard.setText(AnnotatedString(path))
                                    Toast.makeText(context, R.string.path_copied, Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            // Phase 68.1 — sort door: Spck's ≡↓ icon at tab bar right edge,
                            // left of the editor menu. Short menu (4 rows) with checkmark.
                            Box {
                                IconButton(onClick = { showSortMenu = true }) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Sort,
                                        contentDescription = stringResource(R.string.tab_sort_name),
                                        modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.ACTION))
                                    )
                                }
                                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                    com.codeci.ide.ui.editor.TabSortPolicy.MENU_ORDER.forEach { sort ->
                                        val isCurrent = lastTabSort == sort
                                        DropdownMenuItem(
                                            text = { Text(stringResource(com.codeci.ide.ui.components.TabSortLabels.of(sort))) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = when (sort) {
                                                        com.codeci.ide.ui.editor.TabSort.QUEUE -> Icons.Default.List
                                                        com.codeci.ide.ui.editor.TabSort.NAME -> Icons.AutoMirrored.Filled.Sort
                                                        com.codeci.ide.ui.editor.TabSort.PATH -> Icons.Default.Folder
                                                        com.codeci.ide.ui.editor.TabSort.EXTENSION -> Icons.Default.Extension
                                                    },
                                                    contentDescription = null
                                                )
                                            },
                                            trailingIcon = if (isCurrent) {
                                                { Icon(Icons.Default.Check, contentDescription = null) }
                                            } else null,
                                            onClick = {
                                                showSortMenu = false
                                                viewModel.sortTabs(sort)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Phase 57.1 — the shots' trailing cell: the editor's
                        // action list (undo, save, format, rename, the launch
                        // default, line endings…). It is the SAME `showMoreMenu`
                        // list the top row used to own, so the row loses an icon
                        // and the app loses nothing (owner's answer, 2026-09-22).
                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(
                                    SpckIcons.EditorMenu,
                                    contentDescription = stringResource(R.string.more)
                                )
                            }
                            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                // Phase 16/57.1 — the former second toolbar row
                                // (undo/redo/save/format + keys toggle) lives here,
                                // in the tab row's trailing cell: the top row keeps
                                // only ☰ + the file's mark and name + 🔍 + ▶ RUN.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.undo)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null) },
                                    enabled = canUndo,
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.undo()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.redo)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = null) },
                                    enabled = canRedo,
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.redo()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (keysRowVisible) R.string.editor_hide_keys_row else R.string.editor_show_keys_row
                                            )
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (keysRowVisible) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        keysRowVisible = !keysRowVisible
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.save)) },
                                    onClick = {
                                        showMoreMenu = false
                                        // Phase 51.2/51.4 — the one-word
                                        // confirmation, as the surface's own
                                        // snackbar (never a dialog, and never a
                                        // toast racing a snackbar elsewhere), plus
                                        // the FILE_SAVED tick. Autosave stays
                                        // silent on purpose: a save the user did
                                        // not ask for does not deserve an
                                        // interruption (the no-nag law, 41/42/45).
                                        if (viewModel.saveFile(context)) {
                                            haptics.perform(HapticMoment.FILE_SAVED)
                                            uiScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    context.getString(R.string.editor_saved)
                                                )
                                            }
                                        } else {
                                            uiScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    context.getString(R.string.file_save_failed)
                                                )
                                            }
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.save_all)) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.saveAllTabs(context)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.rename_file)) },
                                    onClick = {
                                        showMoreMenu = false
                                        showRenameDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.reload_from_disk)) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.reloadActiveTab(context)
                                    }
                                )
                                if (LanguageRegistry.forFile(currentFileName)?.formatterTemplate != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.format)) },
                                        onClick = {
                                            showMoreMenu = false
                                            viewModel.formatActiveFile(context, tabSize)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.jump_to_line)) },
                                    onClick = {
                                        showMoreMenu = false
                                        goToLineText = cursorPos.line.toString()
                                        showGoToLineDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.find)) },
                                    onClick = {
                                        showMoreMenu = false
                                        if (findState.visible) viewModel.hideFind() else viewModel.showFind()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.diagnostics)) },
                                    onClick = {
                                        showMoreMenu = false
                                        showDiagnosticsDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.line_endings, activeLineEnding)) },
                                    enabled = activeTabPath != null,
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.toggleLineEnding(context)
                                    }
                                )
                                // Phase 46.2 — set/clear launch default and the
                                // per-project run-config editor are PROJECT chrome:
                                // a single-file peek never mutates project config.
                                if (projectChrome) {
                                    // Phase 33 — any run target (C, Python, HTML,
                                    // JS, shell, …) can be the project's default
                                    // run file, so RUN can offer "default vs open".
                                    if (ProjectRunTarget.isRunTarget(currentFileName) && launchDefault != currentFileName) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.editor_drawer_set_default)) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.setLaunchDefault(context, viewModel.fileName.value)
                                            }
                                        )
                                    }
                                    if (launchDefault != null) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.editor_drawer_clear_default)) },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.setLaunchDefault(context, null)
                                            }
                                        )
                                    }
                                    // Phase 24.9 — per-project `.codec.json` override.
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.edit_run_config)) },
                                        onClick = {
                                            showMoreMenu = false
                                            showCodecConfig = true
                                        }
                                    )
                                }
                                if (!isWebProject) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.run_in_terminal)) },
                                        onClick = {
                                            showMoreMenu = false
                                            val command = projectRunCommandOrNull()
                                                ?: viewModel.saveAndAbsolutePath(context)?.let(TerminalHandoff::compileAndRunCommand)
                                            if (command != null) {
                                                onOpenInTerminal(command)
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.file_save_failed),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    )
                                }
                                // Phase 105.2 — the path is saved first, so the
                                // shell can really list the file it is given.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.send_path_to_terminal)) },
                                    onClick = {
                                        showMoreMenu = false
                                        val input = SendToTerminal.path(viewModel.saveAndAbsolutePath(context))
                                        if (input != null) {
                                            onSendToTerminal(input)
                                        } else {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.file_save_failed),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.run_selection_in_terminal)) },
                                    enabled = !codeText.selection.collapsed,
                                    onClick = {
                                        showMoreMenu = false
                                        SendToTerminal.selection(
                                            codeText.text, codeText.selection.start, codeText.selection.end
                                        )?.let(onSendToTerminal)
                                    }
                                )
                                // 46.2 device round — "Save to project" is the
                                // scratch/PROJECT session's move-into-a-project
                                // action; a SINGLE_FILE peek already saves into
                                // its own project, so the row hides there.
                                if (currentProject == null || projectChrome) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.save_to_project)) },
                                        onClick = {
                                            showMoreMenu = false
                                            showSaveToProject = true
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Share as file") },
                                    onClick = {
                                        showMoreMenu = false
                                        exportFile(EditorFileEntry(currentProject, currentFileName,
                                            currentFileName.substringAfterLast('/'), 0, false), true)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Download file") },
                                    onClick = {
                                        showMoreMenu = false
                                        exportFile(EditorFileEntry(currentProject, currentFileName,
                                            currentFileName.substringAfterLast('/'), 0, false), false)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.close_file)) },
                                    onClick = {
                                        showMoreMenu = false
                                        val path = activeTabPath
                                        if (path != null) {
                                            val dirty = isDirty
                                            if (dirty) {
                                                pendingCloseTab = path
                                            } else {
                                                viewModel.closeTab(context, path, saveFirst = false)
                                                haptics.perform(HapticMoment.TAB_CLOSED)
                                            }
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    enabled = diagnostics.isNotEmpty(),
                                    text = {
                                        Text(
                                            stringResource(R.string.clear_diagnostics),
                                            color = if (diagnostics.isEmpty()) {
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.clearDiagnostics()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Phase 16, re-cut by 57.1: the chrome's top is TWO rows now, as
            // the shots have it — the bar (☰ + the file's mark and name + 🔍 +
            // ▶) and, under it, the tab row with the editor-menu cell at its
            // right edge. Undo/Redo and the keys-row toggle live in that cell's
            // list, never on the bar itself.

            // Phase 51.2 — the chrome never goes silent. With no tab open (and
            // no project loaded) the tab bar collapses and the editor shows a
            // scratch buffer: one sentence saying so, and ONE action back into
            // a real file. The facts and the decision are the pure
            // EditorEmptyState; the action reuses the ONE resume source
            // (`EditorLaunchState`, the same object 52.1 will speak through),
            // so there is no second place that decides what "last file" means.
            val lastLaunch = remember(context) { EditorLaunchState.load(context) }
            val emptyChrome = EditorEmptyState.chromeFor(
                EditorEmptyFacts(
                    openTabs = openTabs.size,
                    projectOpen = currentProject != null,
                    lastFileAvailable = lastLaunch != null,
                )
            )
            if (emptyChrome != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = CodecTokens.space(Space.L),
                            end = CodecTokens.space(Space.L),
                            top = CodecTokens.space(Space.S),
                        )
                        .clip(RoundedCornerShape(CodecTokens.radius(Radius.M)))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(
                            start = CodecTokens.space(Space.M),
                            end = CodecTokens.space(Space.S),
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE)),
                    )
                    Spacer(Modifier.width(CodecTokens.space(Space.S)))
                    Text(
                        text = stringResource(R.string.editor_empty_scratch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val target = lastLaunch
                            if (target != null) {
                                viewModel.openFile(context, target.projectName, target.fileName)
                            } else {
                                onOpenProjects()
                            }
                        }
                    ) {
                        Text(
                            when (emptyChrome.action) {
                                EditorEmptyAction.OPEN_LAST_FILE ->
                                    stringResource(R.string.editor_empty_open_last)
                                EditorEmptyAction.BROWSE_PROJECTS ->
                                    stringResource(R.string.editor_empty_browse)
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            // Phase 51.2 slot: find_bar
            // Phase 50.4 — transition (3): the find bar drops down on
            // the shared spec instead of the defaults nobody chose.
            AnimatedVisibility(
                visible = findState.visible,
                enter = motion.orNone(CodecMotion.findEnter),
                exit = motion.orNone(CodecMotion.findExit)
            ) {
                FindReplaceBar(
                    state = findState,
                    onQueryChange = { viewModel.setFindQuery(it) },
                    onReplacementChange = { viewModel.setFindReplacement(it) },
                    onToggleCase = { viewModel.toggleFindMatchCase() },
                    onToggleWord = { viewModel.toggleFindWholeWord() },
                    onToggleRegex = { viewModel.toggleFindRegex() },
                    onNext = { viewModel.findNext() },
                    onPrev = { viewModel.findPrev() },
                    onReplace = { viewModel.replaceCurrent() },
                    onReplaceAll = { viewModel.replaceAll(context) },
                    onClose = { viewModel.hideFind() },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                )
            }

            HorizontalDivider()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(editorColors.background)
                    .onPreviewKeyEvent { event: androidx.compose.ui.input.key.KeyEvent ->
                        // Phase 12 — autocomplete keys while the popup is up:
                        // TAB/ENTER insert the highlighted suggestion, arrows
                        // move the highlight, ESC dismisses until next edit.
                        if (event.type == KeyEventType.KeyDown) {
                            // Phase 24.3 — hardware-keyboard shortcuts.
                            when {
                                // Phase 25.2 — undo/redo stays on the VM's per-tab
                                // EditorUndoManager (sora's own stack is disabled in
                                // the bridge, so Ctrl+Z must NOT reach it).
                                event.isCtrlPressed && !event.isShiftPressed && event.key == Key.Z -> {
                                    viewModel.undo(); true
                                }
                                event.isCtrlPressed && event.isShiftPressed && event.key == Key.Z -> {
                                    viewModel.redo(); true
                                }
                                event.isCtrlPressed && event.key == Key.Y -> {
                                    viewModel.redo(); true
                                }
                                event.isCtrlPressed && event.key == Key.R -> {
                                    viewModel.runActiveFile(context); true
                                }
                                event.isCtrlPressed && event.key == Key.F -> {
                                    if (findState.visible) viewModel.hideFind() else viewModel.showFind(); true
                                }
                                event.isCtrlPressed && event.key == Key.Slash -> {
                                    viewModel.toggleLineComment(language); true
                                }
                                event.isCtrlPressed && event.key == Key.D -> {
                                    viewModel.duplicateLine(); true
                                }
                                event.isCtrlPressed && event.key == Key.W -> {
                                    viewModel.closeActiveTab(context); true
                                }
                                event.isCtrlPressed && !event.isShiftPressed && event.key == Key.Tab -> {
                                    viewModel.nextTab(); true
                                }
                                event.isCtrlPressed && event.isShiftPressed && event.key == Key.Tab -> {
                                    viewModel.prevTab(); true
                                }
                                event.key == Key.F5 -> {
                                    viewModel.runActiveFile(context); true
                                }
                                // Phase 27.3 — hardware completion keys. PANEL
                                // browse mode returns `false` so sora's own
                                // handler owns Tab/Enter/arrows inside the
                                // panel; plain HW arrows are NEVER hijacked
                                // (Ctrl+→ is the partial-accept gesture).
                                event.isCtrlPressed && !event.isShiftPressed && event.key == Key.DirectionRight -> {
                                    if (completionSurface == CompletionSurface.GHOST_ONLY ||
                                        completionSurface == CompletionSurface.STRIP
                                    ) {
                                        viewModel.acceptGhost(AcceptGranularity.WORD); true
                                    } else {
                                        false
                                    }
                                }
                                event.key == Key.Tab && !event.isCtrlPressed -> {
                                    when (completionSurface) {
                                        CompletionSurface.GHOST_ONLY,
                                        CompletionSurface.STRIP -> {
                                            viewModel.acceptGhost(AcceptGranularity.FULL); true
                                        }
                                        else -> false
                                    }
                                }
                                event.key == Key.Escape -> {
                                    when (completionSurface) {
                                        CompletionSurface.PANEL -> {
                                            soraEditor
                                                .getComponent(EditorAutoCompletion::class.java)
                                                .hide()
                                            true
                                        }
                                        CompletionSurface.GHOST_ONLY, CompletionSurface.STRIP -> {
                                            viewModel.dismissCompletionForIdentifier(); true
                                        }
                                        CompletionSurface.NONE -> false
                                    }
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    }
            ) {
                // Phase 51.2 slot: code_view
                // Phase 25.2 — the edit surface: sora-editor. Line numbers,
                // word wrap, current-line highlight, bracket-pair drawing,
                // pinch text-scale and the caret magnifier are sora-native;
                // the VM bridge keeps every VM-driven feature (keys strip,
                // completions, find, undo, autosave) working unchanged.
                SoraEditorHost(
                    editor = soraEditor,
                    viewModel = viewModel,
                    language = language,
                    theme = currentEditorTheme,
                    fontSizeSp = fontSize,
                    fontFamily = editorFont,
                    tabSize = tabSize,
                    wordWrap = wordWrap,
                    showLineNumbers = showLineNumbers,
                    // Phase 48 — the chrome facts the viewport snapshot
                    // carries (the pure policy decides on the HEIGHT these
                    // cause; statusVisible is the same condition the status
                    // bar's own `if` below runs).
                    imeVisible = imeVisible,
                    codecKeysVisible = codecKeysUp,
                    stripVisible = keysVisible,
                    outputExpanded = outputExpanded,
                    statusVisible = caretPlaced && !imeVisible && !codecKeysUp,
                    modifier = Modifier
                        .fillMaxSize(),
                    // Phase 29 — the file's own path: .ts vs .tsx pick
                    // different TextMate grammars inside one LanguageType.
                    fileName = activeTabPath ?: currentFileName,
                    // Phase 27 — ghost + gated browse panel.
                    completionModel = completionModel,
                    completionMasterOn = completionSettings.master,
                    ghostEnabled = completionSettings.ghost,
                    ghostPanelEnabled = completionSettings.panel,
                    // G5 contrast law: comment color at exactly 38 % alpha.
                    ghostColorArgb = editorColors.comment.copy(alpha = 0.38f).toArgb(),
                    // Phase 69.2 — the suggestion box: the same comment colour
                    // at 18 % so the ghost reads as a suggestion at a glance
                    // (owner: "the ghost suggestions text are way too real i
                    // think as i wrote the wrong word"). Both alphas are pinned
                    // by GhostContrastTest for all four editor themes.
                    ghostChipArgb = editorColors.comment.copy(alpha = 0.18f).toArgb(),
                    onBrowseVisibilityChanged = { completionPanelBrowsing = it }
                )

                if (isFormatting) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                // Phase 27.1 G3(b) — the small "Tab ▸" pill at the caret row
                // (right edge, top-aligned to the caret line): the obvious
                // tap target for accepting the ghost; swipe DOWN rejects it.
                val ghostVisible = completionModel.ghost is GhostState.Visible &&
                    completionSettings.ghost && completionSettings.master &&
                    completionSurface != CompletionSurface.PANEL
                if (ghostVisible) {
                    val density = LocalDensity.current
                    val pillY = remember(completionModel.ghost, cursorPos.line, cursorPos.column) {
                        runCatching {
                            val lc = soraEditor.text.lineCount
                            val line = (cursorPos.line - 1).coerceIn(0, (lc - 1).coerceAtLeast(0))
                            val col = (cursorPos.column - 1).coerceIn(0, soraEditor.text.getColumnCount(line))
                            soraEditor.getCharOffsetY(line, col).roundToInt()
                        }.getOrNull()
                    }
                    var pillDragDy by remember { mutableStateOf(0f) }
                    if (pillY != null && pillY >= 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset { IntOffset(0, (pillY - with(density) { CodecTokens.space(Space.S).roundToPx() }).coerceAtLeast(0)) }
                                .padding(end = CodecTokens.space(Space.S))
                                .defaultMinSize(minHeight = CodecTokens.space(CodecTokens.MIN_TOUCH), minWidth = CodecTokens.space(CodecTokens.MIN_TOUCH))
                                .clip(RoundedCornerShape(CodecTokens.radius(Radius.M)))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.92f))
                                .semantics { contentDescription = "Accept suggestion" }
                                .pointerInput(completionModel.ghost) {
                                    detectVerticalDragGestures(
                                        onDragStart = { pillDragDy = 0f },
                                        onDragEnd = {
                                            if (pillDragDy > 32f) {
                                                // G4 — swipe down on the pill rejects
                                                // the ghost for this identifier.
                                                viewModel.dismissCompletionForIdentifier()
                                            }
                                            pillDragDy = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            pillDragDy += dragAmount
                                            if (dragAmount > 0) change.consume()
                                        }
                                    )
                                }
                                .clickable { viewModel.acceptGhost(AcceptGranularity.FULL) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Tab ▸",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = CodecTokens.space(Space.M))
                            )
                        }
                    }
                }

                // Phase 77.1 — the floating AI button, inside the CODE AREA
                // only: the tab strip, the coding row, the keyboard and the
                // bottom bar are outside this box, so it can never cover
                // them. AiBubblePolicy.visible is the only show/hide rule
                // (READY + "Show AI button" + sheet closed): no key, no
                // bubble — no tooltip, no pulse.
                if (AiBubblePolicy.visible(aiAvailability, aiState.showBubble, aiSheetOpen)) {
                    AiFloatingButton(
                        position = aiState.bubble,
                        hasSelection = aiHasSelection,
                        onTap = aiOnBubbleTap,
                        onHide = {
                            aiViewModel.setShowBubble(false)
                            uiScope.launch { snackbarHostState.showSnackbar(AiCopy.BUBBLE_HIDDEN_NOTE) }
                        },
                        onMoved = aiViewModel::saveBubblePosition
                    )
                }
            }

            // Phase 16 — Spck bottom order: the snippet/keys row docks ABOVE
            // the status bar (the old SymbolBar sat below it); the toolbar
            // chevron toggles the row when it would crowd small screens.
            // Phase 22.2 — while the soft keyboard is up the row moves to the
            // very bottom of the column instead, so with `imePadding()` above
            // it lands DIRECTLY on top of the keyboard (Termux's extra-keys
            // behavior) rather than being stranded mid-screen.
            if (stripVisible && !imeVisible && !aiSheetOpen) {
                BottomStrip(
                    suppressKeysVariant = codecKeysUp,
                    context = stripContext,
                    customSnippets = customSnippets,
                    keyStripJson = keyStripJson,
                    textFieldValue = codeText,
                    onEditorValueChange = { viewModel.updateCode(it, autoIndent = autoIndent, tabSize = tabSize, suppressAutoPair = true) },
                    commitEditorKey = { key -> viewModel.applyEditorKey(key, autoIndent = autoIndent, tabSize = tabSize, suppressAutoPair = true) },
                    tabSize = tabSize,
                    // Phase 69.1 — one row position across both call sites.
                    keysRowScroll = keysRowScroll,
                    onRunKey = handleRunKey,
                    onCommentToggle = { viewModel.toggleLineComment(language) },
                    showMoreCap = completionSettings.panel,
                    onAcceptGhost = { viewModel.acceptGhost(it) },
                    onAcceptChip = { viewModel.acceptCompletionItem(it) },
                    onDismissIdentifier = { viewModel.dismissCompletionForIdentifier() },
                    onMore = { viewModel.requestCompletionPanel() }
                )
            }

            // Phase 22.4 — while the keyboard is up the status bar yields its
            // row to the editor. Ln/Col is a glance-value readout, not
            // something you consult mid-keystroke, and on a phone this is a
            // whole extra line of code kept visible above the keyboard. It
            // returns the moment the keyboard closes. (Phase 28.2: CodeC Keys
            // yields the row the same way — it is the keyboard now.)
            if (caretPlaced && !imeVisible && !codecKeysUp && !aiSheetOpen) {
                // Phase 51.2 slot: status_bar
                EditorStatusBar(
                    line = cursorPos.line,
                    column = cursorPos.column,
                    selectionLength = cursorPos.selectionLength,
                    tabSize = tabSize,
                    errorCount = EditorShellUi.errorCount(diagnostics),
                    warningCount = EditorShellUi.warningCount(diagnostics),
                    onDiagnosticsClick = {
                        // Phase 16 — the errors badge taps to the first error
                        // (Spck's jump); warnings-only still opens the review.
                        val target = EditorShellUi.firstError(diagnostics)
                        if (target != null) viewModel.jumpToDiagnostic(target) else showDiagnosticsDialog = true
                    },
                    languageLabel = language.label,
                    lineEnding = activeLineEnding,
                    onLineEndingClick = if (activeTabPath != null) {
                        { viewModel.toggleLineEnding(context) }
                    } else {
                        null
                    },
                    // Phase 46.2 — the SINGLE_FILE peek's real path; long-press
                    // copies the absolute one (the drawer's Copy path behaviour).
                    pathLabel = statusBarPathLabel,
                    onPathLongClick = if (openMode == EditorOpenMode.SINGLE_FILE) {
                        {
                            val absolute = currentProject?.let { name ->
                                runCatching {
                                    ProjectManager(context).project(name)?.root
                                }.getOrNull()
                            }?.let { root ->
                                runCatching { ProjectPathUtils.resolveInside(root, currentFileName) }
                                    .getOrNull()?.absolutePath
                            } ?: currentFileName
                            clipboard.setText(AnnotatedString(absolute))
                            Toast.makeText(context, R.string.path_copied, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        null
                    }
                )
            }

            // Phase 11: split-screen Output Panel. Expanded = draggable
            // splitter + panel; collapsed = one-line strip (tap to expand).
            // Phase 70.1 — Q5: the same request, clamped by the shared law,
            // which caps the panel lower while the keyboard is up.
            val panelScreen = LocalConfiguration.current.screenHeightDp.toFloat()
            // 2026-09-28 phone pass: the panel opens at OutputPanelHeight.DEFAULT_FRACTION
            // of the screen (defaultFor), no longer at a fixed 220 dp.
            var outputPanelHeight by remember { mutableStateOf(OutputPanelHeight.defaultFor(panelScreen)) }
            // Phase 50.4 — transition (2): the expanded panel grows
            // upward on the shared panel spec; the collapsed strip below
            // still swaps instantly, exactly as before.
            AnimatedVisibility(
                // Phase 77.2 — off screen while the AI sheet is up (either
                // Q3 variant); its expanded flag is untouched, so it is back
                // exactly as it was the moment the sheet is put away.
                visible = AiSheetPolicy.outputVisible(outputExpanded, aiState.sheet),
                enter = motion.orNone(CodecMotion.panelEnter),
                exit = motion.orNone(CodecMotion.panelExit)
            ) {
                Column {
                    OutputPanelSplitter(
                        onDragDelta = { dragAmount ->
                            outputPanelHeight = OutputPanelHeight.resolve(
                                requested = outputPanelHeight - dragAmount,
                                available = panelScreen,
                                imeVisible = imeVisible
                            )
                        }
                    )
                    // Phase 51.2 slot: output_panel
                    OutputPanelView(
                        state = outputState,
                        isExpanded = true,
                        onStop = { viewModel.stopRun() },
                        onClear = { viewModel.clearOutput() },
                        onToggleExpand = { viewModel.toggleOutput() },
                        onOpenInTerminal = { outputState.lastTerminalCommand?.let(onOpenInTerminal) },
                        // Phase 70.1 — Q6: tapping an error line takes you to
                        // its line and puts the panel away, so the code the
                        // error is about gets the screen back.
                        // Phase 105.1 — a tap that opened nothing leaves the
                        // panel up: closing it would look like a jump.
                        onDiagnosticTap = {
                            if (viewModel.jumpToOutputDiagnostic(context, it)) {
                                if (outputExpanded) viewModel.toggleOutput()
                            }
                        },
                        onApplyFix = { viewModel.applyFixForOutputDiagnostic(context, it) },
                        sourceTargetFor = { viewModel.sourceTargetFor(context, it) },
                        onSourceTap = {
                            if (viewModel.openSource(context, it)) {
                                if (outputExpanded) viewModel.toggleOutput()
                            }
                        },
                        onInputChange = { viewModel.onInputChange(it) },
                        onSubmitInput = { viewModel.submitInput(context) },
                        // The Output Panel's "open URL" button carries the same
                        // authoritative project as the RUN ▶ preview path.
                        onOpenPreviewUrl = { url -> onOpenPreviewUrl(currentProject, url) },
                        // Phase 37.1 — the LAN switch belongs to the whole session,
                        // so it lives in the panel next to the URLs it changes.
                        onToggleLanShare = { enabled -> viewModel.setLanShare(context, enabled) },
                        onStopAllServers = { viewModel.stopAllServers(context) },
                        onExplainWithAi = aiExplainWithAi,
                        modifier = Modifier.height(
                            OutputPanelHeight.resolve(outputPanelHeight, panelScreen, imeVisible).dp
                        )
                    )
                }
            }
            if (!outputExpanded && outputState.hasContent() && !imeVisible && !codecKeysUp && !aiSheetOpen) {
                // Phase 22.4 — the collapsed strip only exists once there IS
                // output, and never while you are typing. Before the first
                // RUN it was 64dp of permanently reserved height showing
                // nothing, which on a phone is a real chunk of the editor.
                // `clearOutput()` hides it again. The EXPANDED panel is left
                // alone even with the keyboard up — if you deliberately
                // opened it (e.g. to answer a prompt) it must stay.
                OutputPanelView(
                    state = outputState,
                    isExpanded = false,
                    onStop = { viewModel.stopRun() },
                    onClear = { viewModel.clearOutput() },
                    onToggleExpand = { viewModel.toggleOutput() },
                    onOpenInTerminal = { outputState.lastTerminalCommand?.let(onOpenInTerminal) },
                    onDiagnosticTap = { viewModel.jumpToOutputDiagnostic(context, it) },
                    onApplyFix = { viewModel.applyFixForOutputDiagnostic(context, it) },
                    sourceTargetFor = { viewModel.sourceTargetFor(context, it) },
                    onSourceTap = { viewModel.openSource(context, it) },
                    onInputChange = { viewModel.onInputChange(it) },
                    onSubmitInput = { viewModel.submitInput(context) },
                    onOpenPreviewUrl = { url -> onOpenPreviewUrl(currentProject, url) },
                    onToggleLanShare = { enabled -> viewModel.setLanShare(context, enabled) },
                    onStopAllServers = { viewModel.stopAllServers(context) },
                    modifier = Modifier.height(64.dp)
                )
            }

            // Phase 77.2 — the AI chat, HALF: one slot at the bottom of the
            // column (where the Output panel lives), sized by the Output
            // panel's own height rule, so the code stays visible above it
            // and the keyboard cap is the same 38 %.
            if (aiSheetOpen && aiState.sheet == AiSheetState.HALF) {
                aiSheet(false, Modifier)
            }

            // Phase 22.2 — the IME-anchored position. This is the last child
            // of the imePadding()'d column, so it sits flush on top of the
            // soft keyboard. Same composable, same key set, same actions as
            // the docked row above — only the position changes, so nothing
            // about find/replace, autocomplete or the status bar is affected.
            if (stripVisible && imeVisible && !aiSheetOpen) {
                BottomStrip(
                    suppressKeysVariant = codecKeysUp,
                    context = stripContext,
                    customSnippets = customSnippets,
                    keyStripJson = keyStripJson,
                    textFieldValue = codeText,
                    onEditorValueChange = { viewModel.updateCode(it, autoIndent = autoIndent, tabSize = tabSize, suppressAutoPair = true) },
                    commitEditorKey = { key -> viewModel.applyEditorKey(key, autoIndent = autoIndent, tabSize = tabSize, suppressAutoPair = true) },
                    tabSize = tabSize,
                    // Phase 69.1 — one row position across both call sites.
                    keysRowScroll = keysRowScroll,
                    onRunKey = handleRunKey,
                    onCommentToggle = { viewModel.toggleLineComment(language) },
                    showMoreCap = completionSettings.panel,
                    onAcceptGhost = { viewModel.acceptGhost(it) },
                    onAcceptChip = { viewModel.acceptCompletionItem(it) },
                    onDismissIdentifier = { viewModel.dismissCompletionForIdentifier() },
                    onMore = { viewModel.requestCompletionPanel() },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                )
            }

            // Phase 28.2 — CodeC Keys: last child of the column, exactly
            // where the soft keyboard would sit — because it IS the keyboard
            // now. Same actions as the strip (updateCode + ghost
            // interception), same model (`EditorKeySet.apply`), so every 26/27
            // law keeps holding over the full QWERTY — with ONE difference
            // (Phase 30 device round, 2026-09-07): CodeC Keys is a TYPING
            // surface, so auto-pair is NOT suppressed here. Its commits are
            // programmatic VM edits, which sora's SymbolPairMatch never sees,
            // and the strip's reason for suppressing (its own `()` cap) does
            // not exist on a one-key-per-char grid.
            if (codecKeysUp && !aiSheetOpen) {
                CodecKeyboard(
                    layout = if (codecKeysLayer == KeyboardLayers.SYMBOLS) codecKeysSymbols else codecKeysLetters,
                    shift = codecKeysShift,
                    onShiftChange = { codecKeysShift = it },
                    onLayerChange = { codecKeysLayer = it },
                    textFieldValue = codeText,
                    onValueChange = {
                        viewModel.updateCode(it, autoIndent = autoIndent, tabSize = tabSize)
                    },
                    tabSize = tabSize,
                    haptics = codecKeysHaptics,
                    // Round 2 — live-buffer commits: a tap that lands before
                    // the recomposition still counts (the arrow-key fix), and
                    // the space bar doubles as a caret trackpad (Samsung law).
                    commitKey = { key ->
                        viewModel.applyEditorKey(key, autoIndent = autoIndent, tabSize = tabSize)
                    },
                    onCaretDrag = { cols, lines -> viewModel.moveCaretBy(cols, lines) },
                    onCommentToggle = { viewModel.toggleLineComment(language) },
                    onInterceptKey = { key ->
                        when (key) {
                            EditorKey.GhostAccept -> {
                                viewModel.acceptGhost(AcceptGranularity.FULL); true
                            }
                            EditorKey.GhostAcceptWord -> {
                                viewModel.acceptGhost(AcceptGranularity.WORD); true
                            }
                            else -> false
                        }
                    },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                )
            }
        }
        }

        // Phase 77.2 — the AI chat, FULL: an overlay over the whole editor
        // (a sheet, not a route — no navigation state changes). It carries
        // its own IME inset, so the question field rides above the keyboard.
        if (aiSheetOpen && aiState.sheet == AiSheetState.FULL) {
            aiSheet(true, Modifier.imePadding())
        }

        // Phase 69.3 — the strip beside the panel closes it. Owner (2026-09-28,
        // verbatim): *"it have a gap side of that make it if user clicks the
        // empty space it will close the 3 ber"*.
        //
        // The strip keeps the Phase 55 look — undimmed, the editor still
        // visible through it — and only the TAP is ours. It is composed AFTER
        // the drawer in this wrapper Box, so it sits above the drawer and
        // above Material3's scrim: the tap cannot be spent on the editor (or
        // on a second close) before it closes the panel, which is the one
        // thing the scrim was trusted with and did not deliver on the phone.
        // Closing still goes through the one law — DrawerPolicy, reason SCRIM —
        // so ✕ / back / strip / a file row cannot drift. It exists only while
        // the panel is OPEN or OPENING (targetValue, the 49.1 rule): a closing
        // panel must not leave a dead strip behind.
        if (drawerState.targetValue == DrawerValue.Open) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(SidePanelPlan.STRIP_WIDTH_FRACTION)
                    .align(Alignment.CenterEnd)
                    // `clickable`, not a raw `pointerInput`: it CONSUMES the
                    // tap, so nothing below this box (the editor, and
                    // Material3's own scrim whose tap never reached this
                    // strip on the phone) can spend it first — and with
                    // `indication = null` it draws nothing at all, which is
                    // what "undimmed strip" means.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { closeDrawer(DrawerCloseReason.SCRIM) }
            )
        }

        if (isRenaming) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
        // Phase 57.3 — one pill, above the snackbar's own slot so the two can
        // never sit on top of each other: the pill confirms what the user just
        // did (the shot's “Refreshed Files”), or names a dead tap
        // (“Error opening file.”) that used to be silent.
        // Phase 58.2 — the same pill is the whole of what the userland setup
        // still says in the editor (the permanent strip is gone): ONE line when
        // a RUN ▶ needs a download the setup cannot install yet.
        val pill = notice
        AnimatedVisibility(
            visible = pill != null,
            enter = CodecMotion.tabEnter,
            exit = CodecMotion.tabExit,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    bottom = CodecTokens.space(Space.HUGE) +
                        CodecTokens.space(Space.XXL)
                )
        ) {
            if (pill != null) {
                PillNotice(kind = pill, onDismiss = { viewModel.clearNotice() })
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(CodecTokens.space(Space.L))
        )

        // Phase 16 — the drawer replaced the files bottom-sheet; its dialogs
        // (create entry, per-row rename, delete confirm) live here now.
        pendingCreate?.let { (parent, isFolder) ->
            var operationError by remember(pendingCreate) { mutableStateOf<String?>(null) }
            AlertDialog(
                onDismissRequest = { pendingCreate = null },
                title = { Text(stringResource(if (isFolder) R.string.new_folder else R.string.new_file)) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = entryName,
                            isError = operationError != null,
                            supportingText = { operationError?.let { Text(it) } },
                            onValueChange = { entryName = it; operationError = null },
                            label = { Text(if (isFolder) stringResource(R.string.new_folder) else "File name or relative path") },
                            placeholder = { if (!isFolder) Text("css/subjects.css") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(CodecTokens.space(Space.S)))
                        Text(
                            "Created in: " + (parent ?: (currentProject ?: stringResource(R.string.editor_scratch_mode))),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val ok = if (isFolder) viewModel.createFolderEntry(context, entryName, parent)
                        else viewModel.createAndOpenFile(context, entryName, parent)
                        if (ok) { pendingCreate = null; entryName = ""; fileSearchQuery = "" }
                        else operationError = viewModel.userMessage.value ?: "Could not create entry"
                    }) { Text(stringResource(R.string.create)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingCreate = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }

        pendingRenameEntry?.let { target ->
            var renameValue by remember(target) { mutableStateOf(target.name) }
            var operationError by remember(target) { mutableStateOf<String?>(null) }
            AlertDialog(
                onDismissRequest = { pendingRenameEntry = null },
                title = { Text(if (target.isDirectory) "Rename folder" else stringResource(R.string.rename_file)) },
                text = {
                    OutlinedTextField(
                        value = renameValue,
                        isError = operationError != null,
                        supportingText = { operationError?.let { Text(it) } },
                        onValueChange = { renameValue = it; operationError = null },
                        label = { Text(stringResource(R.string.file_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (viewModel.renameFileEntry(context, target, renameValue)) pendingRenameEntry = null
                        else operationError = viewModel.userMessage.value ?: "Could not rename entry"
                    }) { Text(stringResource(R.string.rename)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRenameEntry = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }

        if (pendingDelete != null) {
            var operationError by remember(pendingDelete) { mutableStateOf<String?>(null) }
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("Delete ${pendingDelete?.name ?: ""}?") },
                text = { Column {
                    Text(pendingDelete!!.relativePath)
                    Text(if (pendingDelete!!.isDirectory)
                        "This folder and all its contents, including unsaved edits in open files, will be deleted. This cannot be undone."
                        else "This file and its unsaved edits will be deleted. This cannot be undone.")
                    operationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                } },
                confirmButton = {
                    TextButton(onClick = {
                        val target = pendingDelete ?: return@TextButton
                        if (viewModel.deleteFileEntry(context, target)) pendingDelete = null
                        else operationError = viewModel.userMessage.value ?: "Could not delete entry"
                    }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }

        if (showGoToLineDialog) {
            AlertDialog(
                onDismissRequest = { showGoToLineDialog = false },
                title = { Text(stringResource(R.string.jump_to_line)) },
                text = {
                    Column {
                        Text(
                            stringResource(R.string.go_to_line_prompt),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(CodecTokens.space(Space.S)))
                        OutlinedTextField(
                            value = goToLineText,
                            onValueChange = { raw -> goToLineText = raw.filter { it.isDigit() }.take(7) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = goToLineText.toIntOrNull() != null,
                        onClick = {
                            showGoToLineDialog = false
                            goToLineText.toIntOrNull()?.let { viewModel.jumpToLine(it) }
                        }
                    ) { Text(stringResource(R.string.jump_to_line)) }
                },
                dismissButton = {
                    TextButton(onClick = { showGoToLineDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }

        // Phase 73.7 — no git sheet door, no drawer install prompt: the
        // Repository slot hosts the panel (install / init / changes /
        // dialogs all live there now), and the drawer's Source Control
        // row just selects that slot (openSourceControl above).

        // Phase 17 — Switch Branch from the drawer footer: closing refreshes
        // the drawer's branch chip and status letters.
        gitBranchDialogRoot?.let { root ->
            BranchSwitchDialog(
                projectRoot = root,
                onDismiss = {
                    gitBranchDialogRoot = null
                    viewModel.refreshGitMeta(context)
                },
                onBeforeSwitch = { viewModel.prepareForBranchSwitch(context) },
                onAfterSwitch = { viewModel.reloadAfterBranchSwitch(context) }
            )
        }

        // Phase 9.2 / 47.1 — the editor's project switcher DIALOG ("Open
        // folder") is RETIRED: it could not open a folder after 46.1, and its
        // list now lives in the drawer's PROJECTS section — reachable without
        // a modal, closeable without a file tap. The grep pin
        // (DrawerWiringTest) keeps the title from coming back.

        // Phase 9.1: save the current buffer into a real project folder —
        // scratch saves land outside every project, which is why the terminal
        // could not find main.c next to portfolio-system3.
        if (showSaveToProject) {
            val projectList = remember {
                runCatching { ProjectManager(context).listProjects() }.getOrDefault(emptyList())
            }
            AlertDialog(
                onDismissRequest = { showSaveToProject = false },
                title = { Text(stringResource(R.string.save_to_project)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            "The current file is written into the chosen project's folder and the " +
                                "editor switches to that project, so the terminal and Run can find it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(CodecTokens.space(Space.S)))
                        if (projectList.isEmpty()) {
                            Text(
                                "No projects yet — create one in the Projects tab first.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            projectList.forEach { project ->
                                TextButton(
                                    onClick = {
                                        showSaveToProject = false
                                        viewModel.saveToProject(context, project.name)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showSaveToProject = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }

        // Phase 24.9 — per-project `.codec.json` build/run override editor.
        if (showCodecConfig) {
            val existing = remember { viewModel.codecOverrideForActiveProject(context) }
            var buildText by remember(existing) { mutableStateOf(existing?.build ?: "") }
            var runText by remember(existing) { mutableStateOf(existing?.run ?: "") }
            AlertDialog(
                onDismissRequest = { showCodecConfig = false },
                title = { Text(stringResource(R.string.edit_run_config)) },
                text = {
                    Column {
                        Text(
                            stringResource(R.string.codec_config_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(CodecTokens.space(Space.S)))
                        OutlinedTextField(
                            value = buildText,
                            onValueChange = { buildText = it },
                            label = { Text(stringResource(R.string.build_command)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(CodecTokens.space(Space.S)))
                        OutlinedTextField(
                            value = runText,
                            onValueChange = { runText = it },
                            label = { Text(stringResource(R.string.run_command)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val saved = viewModel.saveCodecRunConfig(context, buildText, runText)
                        showCodecConfig = false
                        Toast.makeText(
                            context,
                            context.getString(
                                if (saved) R.string.run_config_saved else R.string.run_config_failed
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                    }) { Text(stringResource(R.string.save)) }
                },
                dismissButton = {
                    TextButton(onClick = { showCodecConfig = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }
    }
}


/**
 * Phase 27.2 — the one strip, three contexts. Renders exactly what the pure
 * [StripContext] resolver decided: the editor's per-language keys (with the
 * dual-mood TAB ▸ / →▸ caps while the ghost shows), the suggestion chips,
 * or the interactive-run keys (23.2's set — Run wins comparisons upstream).
 * [StripContext.Hidden] renders nothing — the strip's visibility is still
 * governed by the existing chevron toggle.
 *
 * The chip model stays in the pure pipeline (StripContext.kt /
 * SuggestionStripModelTest); this composable is a dumb renderer plus the
 * minimal key interception for the dual-mood caps.
 */
@Composable
private fun BottomStrip(
    // Phase 28.2 — with CodeC Keys up, its own bottom rows carry TAB/;/⌫/
    // arrows, so the Keys variant is redundant; every other variant (run
    // keys, suggestion chips) rides on above it untouched.
    suppressKeysVariant: Boolean = false,
    context: StripContext,
    customSnippets: String,
    keyStripJson: String,
    textFieldValue: TextFieldValue,
    onEditorValueChange: (TextFieldValue) -> Unit,
    commitEditorKey: ((EditorKey) -> Unit)? = null,
    tabSize: Int,
    /** Phase 69.1 — the keys row's horizontal position, owned by the screen. */
    keysRowScroll: ScrollState,
    onRunKey: (RunKey) -> Unit,
    onCommentToggle: (() -> Unit)? = null,
    showMoreCap: Boolean = true,
    onAcceptGhost: (AcceptGranularity) -> Unit = {},
    onAcceptChip: (CompletionItem) -> Unit = {},
    onDismissIdentifier: () -> Unit = {},
    onMore: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    when (context) {
        is StripContext.Hidden -> Unit
        is StripContext.Run -> RunKeysRow(onKeyAction = onRunKey, modifier = modifier)
        // Phase 51.2 slot: suggestion_strip
        is StripContext.Suggestions -> SuggestionStrip(
            chips = context.chips,
            showMore = showMoreCap,
            onAccept = { chip -> onAcceptChip(chip.item) },
            onDismissIdentifier = onDismissIdentifier,
            onMore = onMore,
            modifier = modifier
        )
        is StripContext.Keys -> {
            if (suppressKeysVariant) return
            val keys = remember(context.language, context.surface, customSnippets, keyStripJson) {
                EditorKeySet.keysWithGhostMood(
                    EditorKeySet.keysFor(context.language, customSnippets, keyStripJson),
                    context.surface
                )
            }
            // Phase 51.2 slot: keys_row
            EditorKeysRow(
                keys = keys,
                textFieldValue = textFieldValue,
                onValueChange = onEditorValueChange,
                tabSize = tabSize,
                onCommentToggle = onCommentToggle,
                // Phase 69.1 — the screen's one state: the same row, in the
                // same place, when the keyboard or the strip's context changes.
                scrollState = keysRowScroll,
                onInterceptKey = { key ->
                    when (key) {
                        EditorKey.GhostAccept -> {
                            onAcceptGhost(AcceptGranularity.FULL); true
                        }
                        EditorKey.GhostAcceptWord -> {
                            onAcceptGhost(AcceptGranularity.WORD); true
                        }
                        else -> false
                    }
                },
                commitKey = commitEditorKey,
                modifier = modifier
            )
        }
    }
}

/**
 * Phase 11 — the draggable splitter between the editor pane and the Output
 * Panel. Dragging up grows the panel; dragging down shrinks it. The caller
 * clamps the resulting height.
 */
@Composable
private fun OutputPanelSplitter(onDragDelta: (Float) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(CodecTokens.space(Space.M))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    onDragDelta(dragAmount)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(CodecTokens.space(Space.HUGE))
                .height(CodecTokens.space(Space.XS))
                .background(
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    RoundedCornerShape(CodecTokens.radius(Radius.XS))
                )
        )
    }
}
