package com.codeci.ide.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GetApp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codeci.ide.ui.theme.CodecTokens
import com.codeci.ide.ui.theme.CodecTokens.Radius
import com.codeci.ide.ui.theme.CodecTokens.Space
import com.codeci.ide.MainActivity
import com.codeci.ide.R
import com.codeci.ide.ui.components.HapticMoment
import com.codeci.ide.ui.components.rememberCodecHaptics
import com.codeci.ide.ui.components.TerminalEmulatorView
import com.codeci.ide.ui.components.TerminalExtraKeys
import com.codeci.ide.ui.components.openTerminalUrl
import com.codeci.ide.ui.components.parseExtraKeysMacros
import com.codeci.ide.ui.components.shareTerminalText
import com.codeci.ide.ui.editor.SourceTarget
import com.codeci.ide.ui.terminal.LogicalLines
import com.codeci.ide.ui.terminal.SessionLabel
import com.codeci.ide.ui.terminal.SetupFacts
import com.codeci.ide.ui.terminal.SetupGatePolicy
import com.codeci.ide.ui.terminal.TerminalIntro
import com.codeci.ide.ui.terminal.TerminalIntroFacts
import com.codeci.ide.ui.terminal.TerminalIntroPolicy
import com.codeci.ide.ui.terminal.ShellEnvironment
import com.codeci.ide.ui.terminal.TerminalLifecycle
import com.codeci.ide.ui.terminal.TerminalSessionItem
import com.codeci.ide.ui.terminal.TerminalStatusLabel
import com.codeci.ide.ui.terminal.UrlScan
import com.codeci.ide.ui.theme.CodecPalette
import com.codeci.ide.ui.theme.getTerminalTheme
import com.codeci.ide.ui.viewmodels.TerminalViewModel

@Composable
fun activityTerminalViewModel(): TerminalViewModel {
    val activity = requireNotNull(LocalActivity.current) as ComponentActivity
    return viewModel(viewModelStoreOwner = activity)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    modifier: Modifier = Modifier,
    initialCommand: String? = null,
    commandNonce: String? = null,
    /** Phase 105.1 — a tapped `file:line` that names a real project file. */
    onOpenSource: (SourceTarget) -> Unit = {},
    viewModel: TerminalViewModel = activityTerminalViewModel()
) {
    val context = LocalContext.current
    val haptics = rememberCodecHaptics()
    val snapshot by viewModel.snapshot.collectAsState()
    val lifecycle by viewModel.lifecycle.collectAsState()
    val exitCode by viewModel.exitCode.collectAsState()
    // Phase 44.1 — the setup truth, so this screen can say "downloading
    // userland 62 %" instead of the fixed "starting shell…" that hid a 200 MB
    // one-time download behind a lie by omission.
    val setupProgress by viewModel.setupProgress.collectAsState()
    // Phase 51.3 — the SAME facts the setup bar and Packages render, so the
    // terminal's first frame cannot disagree with them about "is it ready?".
    val setupFacts by viewModel.setupFacts.collectAsState()
    val fontSize by viewModel.fontSizeSp.collectAsState()
    val fontFamily by viewModel.fontFamily.collectAsState()
    val terminalThemeType by viewModel.terminalTheme.collectAsState()
    val terminalTheme = getTerminalTheme(terminalThemeType)
    val ctrl by viewModel.ctrlLatched.collectAsState()
    val alt by viewModel.altLatched.collectAsState()
    val macrosRaw by viewModel.extraKeysMacros.collectAsState()
    val customMacros = remember(macrosRaw) { parseExtraKeysMacros(macrosRaw) }

    // Phase 7 multi-session state.
    val sessions by viewModel.sessions.collectAsState()
    val activeSessionId by viewModel.activeSessionId.collectAsState()
    val activeItem = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()

    var activeSelection by remember { mutableStateOf<String?>(null) }
    var bellTrigger by remember { mutableLongStateOf(0L) }
    var sessionsOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var closeTarget by remember { mutableStateOf<String?>(null) }
    // Phase 105.3 — the links to choose from; null while the list is closed. Taken
    // once when it opens, so running output cannot move a row under the finger.
    var urlChoices by remember { mutableStateOf<List<String>?>(null) }
    val openUrlChoices = { urlChoices = UrlScan.unique(LogicalLines.all(viewModel.snapshot.value)) }
    // Phase 71.1 — ⬇ closes EVERY session and re-downloads the tools: ask first.
    var confirmUserland by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.ensureStarted() }
    LaunchedEffect(Unit) {
        viewModel.bellEvents.collect {
            bellTrigger = System.currentTimeMillis()
        }
    }
    LaunchedEffect(Unit) {
        viewModel.storagePermissionRequests.collect {
            (context as? MainActivity)?.requestStoragePermissions()
        }
    }
    LaunchedEffect(Unit) {
        viewModel.permissionRequests.collect { request ->
            val activity = context as? MainActivity ?: return@collect
            if (request.op == com.codeci.ide.ui.terminal.CodecApiProtocol.Op.CAMERA_CAPTURE) {
                activity.requestCameraPermission(request)
            } else {
                activity.requestNotificationPermission(request)
            }
        }
    }
    LaunchedEffect(Unit) {
        viewModel.sessionLimitEvents.collect {
            Toast.makeText(context, context.getString(R.string.session_limit), Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(commandNonce, initialCommand) {
        if (!initialCommand.isNullOrBlank()) {
            viewModel.sendCommand(initialCommand)
        }
    }

    renameTarget?.let { targetId ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.session_rename)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.session_name_hint)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameSession(targetId, renameText)
                    renameTarget = null
                }) { Text(stringResource(R.string.session_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(stringResource(R.string.session_cancel))
                }
            }
        )
    }

    if (confirmUserland) {
        // The words follow what is true right now: with working tools the tap
        // is destructive (sessions + a re-download); with none it is the setup.
        val toolsWork = setupFacts.usable
        AlertDialog(
            onDismissRequest = { confirmUserland = false },
            title = {
                Text(
                    stringResource(
                        if (toolsWork) R.string.terminal_userland_confirm_title
                        else R.string.terminal_userland_setup_title
                    )
                )
            },
            text = {
                Text(
                    stringResource(
                        if (toolsWork) R.string.terminal_userland_confirm_body
                        else R.string.terminal_userland_setup_body
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUserland = false
                    viewModel.installUserland()
                }) {
                    Text(
                        stringResource(
                            if (toolsWork) R.string.terminal_userland_confirm_action
                            else R.string.terminal_userland_setup_action
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUserland = false }) {
                    Text(stringResource(R.string.session_cancel))
                }
            }
        )
    }

    urlChoices?.let { urls ->
        SelectUrlDialog(
            urls = urls,
            onOpen = {
                urlChoices = null
                openTerminalUrl(context, it)
            },
            onCopy = {
                urlChoices = null
                copyText(context, it)
            },
            onDismiss = { urlChoices = null }
        )
    }

    closeTarget?.let { targetId ->
        AlertDialog(
            onDismissRequest = { closeTarget = null },
            title = { Text(stringResource(R.string.session_confirm_close)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.closeSession(targetId)
                    closeTarget = null
                }) { Text(stringResource(R.string.session_close)) }
            },
            dismissButton = {
                TextButton(onClick = { closeTarget = null }) {
                    Text(stringResource(R.string.session_cancel))
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .imePadding()
            .background(terminalTheme.background)
    ) {
        // Phase 104.3 — keep the screen on while the terminal is open (in memory;
        // the window flag is cleared when the screen leaves or the toggle is off).
        val keepScreenOn by viewModel.keepScreenOn.collectAsState()
        val hostActivity = LocalActivity.current
        DisposableEffect(keepScreenOn, hostActivity) {
            val window = hostActivity?.window
            if (keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        var terminalMenuOpen by remember { mutableStateOf(false) }
        val checkIcon: @Composable () -> Unit = {
            Icon(Icons.Default.Check, contentDescription = null)
        }
        TopAppBar(
            navigationIcon = {
                Box {
                    IconButton(onClick = { sessionsOpen = true }) {
                        Text(
                            text = "${activeItem?.sessionNumber ?: 1}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    SessionSwitcherMenu(
                        expanded = sessionsOpen,
                        onDismiss = { sessionsOpen = false },
                        sessions = sessions,
                        activeId = activeSessionId,
                        onSwitch = { id ->
                            viewModel.switchSession(id)
                            sessionsOpen = false
                        },
                        onRename = { item ->
                            renameTarget = item.id
                            renameText = item.customTitle.orEmpty()
                            sessionsOpen = false
                        },
                        onClose = { item ->
                            if (item.isAlive) {
                                closeTarget = item.id
                            } else {
                                viewModel.closeSession(item.id)
                            }
                            sessionsOpen = false
                        },
                        onNew = {
                            viewModel.newSession()
                            sessionsOpen = false
                        }
                    )
                }
            },
            title = {
                // Phase 71.1 — the session is named in the bar, not only counted
                // by the badge: "Session 2", or "2 · build" for a renamed one.
                val base = activeItem?.let { SessionLabel.titled(it.sessionNumber, it.displayTitle) }
                    ?: snapshot.title.takeIf { it.isNotBlank() && it != "Terminal" }
                    ?: stringResource(R.string.nav_terminal)
                val suffix = when (lifecycle) {
                    TerminalLifecycle.STARTING -> " — starting"
                    TerminalLifecycle.RUNNING -> ""
                    TerminalLifecycle.FAILED -> " — failed"
                    TerminalLifecycle.EXITED -> " — exited"
                }
                Text(
                    text = base + suffix,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            actions = {
                IconButton(onClick = {
                    if (ShellEnvironment.hasStoragePermission(context)) {
                        val home = ShellEnvironment.homeDir(context.filesDir)
                        ShellEnvironment.setupStorageDirectory(home)
                        Toast.makeText(context, context.getString(R.string.storage_permission_granted), Toast.LENGTH_SHORT).show()
                    } else {
                        (context as? MainActivity)?.requestStoragePermissions()
                    }
                }) {
                    Icon(
                        Icons.Default.FolderOpen,
                        contentDescription = stringResource(R.string.terminal_storage_title)
                    )
                }
                // Phase 103.1 copy law: Copy writes the selection, or is
                // disabled. The whole-transcript fallback is gone.
                IconButton(
                    enabled = activeSelection != null,
                    onClick = {
                        activeSelection?.let { copyText(context, it) }
                    }
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = stringResource(R.string.terminal_copy)
                    )
                }
                IconButton(onClick = { pasteFromClipboard(context, viewModel) }) {
                    Icon(
                        Icons.Default.ContentPaste,
                        contentDescription = stringResource(R.string.terminal_paste)
                    )
                }
                IconButton(onClick = { confirmUserland = true }) {
                    Icon(
                        Icons.Default.GetApp,
                        contentDescription = stringResource(R.string.terminal_install_userland)
                    )
                }
                IconButton(onClick = { viewModel.restart() }) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.terminal_restart)
                    )
                }
                // Phase 104.3 — the terminal menu: keep-screen-on and kill-process.
                Box {
                    IconButton(onClick = { terminalMenuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Terminal menu")
                    }
                    DropdownMenu(
                        expanded = terminalMenuOpen,
                        onDismissRequest = { terminalMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.terminal_select_url)) },
                            onClick = {
                                terminalMenuOpen = false
                                openUrlChoices()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.terminal_share_transcript)) },
                            onClick = {
                                terminalMenuOpen = false
                                shareTerminalText(context, viewModel.transcriptText())
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Keep screen on") },
                            trailingIcon = if (keepScreenOn) checkIcon else null,
                            onClick = {
                                terminalMenuOpen = false
                                viewModel.setKeepScreenOn(!keepScreenOn)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Kill process") },
                            onClick = {
                                terminalMenuOpen = false
                                viewModel.killActiveProcess()
                            }
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color(0xFF1E1E1E),
                titleContentColor = Color.White,
                actionIconContentColor = Color.White,
                navigationIconContentColor = Color.White
            )
        )
        // Phase 44.1 — the chip tells the truth: pure (lifecycle, setup stage)
        // → label, pinned by TerminalStatusLabelTest.
        val statusLabel = TerminalStatusLabel.label(
            lifecycle = lifecycle,
            stage = setupProgress.stage,
            percent = setupProgress.percent,
            exitCode = exitCode
        )
        val statusColor = when (statusLabel.kind) {
            TerminalStatusLabel.Kind.RUNNING -> Color(0xFF66BB6A)
            TerminalStatusLabel.Kind.FAILED -> Color(CodecPalette.ERROR_TEXT)
            TerminalStatusLabel.Kind.EXITED -> Color(0xFF9E9E9E)
            TerminalStatusLabel.Kind.SETUP, TerminalStatusLabel.Kind.STARTING -> Color(0xFFFFC107)
        }
        // The owner's own solution to the invisible download, kept almost
        // verbatim: one line, no dialog, and NO dismiss — closing it would not
        // stop the download, and hiding the information is the bug this removes.
        SetupGatePolicy.dontCloseText(setupProgress)?.let { warning ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF2E2A1E))
                    .padding(horizontal = CodecTokens.space(Space.M), vertical = CodecTokens.space(Space.S)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color(0xFFFFC107),
                    modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE))
                )
                Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                Text(
                    text = warning,
                    color = Color(0xFFFFC107),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF292929))
                .padding(horizontal = CodecTokens.space(Space.M), vertical = CodecTokens.space(Space.XS))
                // Phase 45.2 — the chip Phase 44.1 made stage-aware gets one
                // mark: "starting / downloading / running" is the sentence that
                // stops a user closing the app mid-download.
        ) {
            Text(
                text = statusLabel.text,
                color = statusColor,
                style = MaterialTheme.typography.labelMedium
            )
        }
        // Phase 51.3 — the terminal's first frame. One line, from the pure
        // policy: INSTALLING while the setup bar is showing an install, READY
        // when the tools are usable, NEEDS_SETUP when they are neither (and the
        // C-is-offline sentence still holds). Nothing at all once the shell has
        // spoken — the terminal is the shell's, and this is only its introduction.
        val intro = TerminalIntroPolicy.introFor(
            TerminalIntroFacts(
                setup = setupFacts,
                // "the shell has produced a line": any non-blank cell row.
                hasOutput = snapshot.lines.any { it.readableText().isNotBlank() },
            )
        )
        if (!TerminalIntroPolicy.isSilent(intro)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S))
                    .clip(RoundedCornerShape(CodecTokens.radius(Radius.M)))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = CodecTokens.space(Space.M), vertical = CodecTokens.space(Space.S)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.GetApp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE))
                )
                Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                Text(
                    text = when (intro) {
                        TerminalIntro.INSTALLING -> stringResource(R.string.terminal_intro_installing)
                        TerminalIntro.READY -> stringResource(R.string.terminal_intro_ready)
                        TerminalIntro.NEEDS_SETUP -> stringResource(R.string.terminal_intro_needs_setup)
                        TerminalIntro.NONE -> ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        TerminalEmulatorView(
            snapshot = snapshot,
            fontSizeSp = fontSize,
            fontFamily = fontFamily,
            theme = terminalTheme,
            onInput = { viewModel.send(it) },
            onResize = { cols, rows, widthPx, heightPx ->
                viewModel.resize(cols, rows, widthPx, heightPx)
            },
            onFontScale = { viewModel.setFontSize(it) },
            onPaste = { pasteFromClipboard(context, viewModel) },
            onCopyText = { copyText(context, it) },
            cursorSequence = { viewModel.cursorKey(it) },
            bellTrigger = bellTrigger,
            onSelectionChanged = { activeSelection = it },
            onSelectionStarted = { haptics.perform(HapticMoment.DRAG_STARTED) },
            onUrlClick = { openTerminalUrl(context, it) },
            onSelectUrl = openUrlChoices,
            onSourceTap = { spans ->
                val target = viewModel.sourceTargetFor(spans)
                if (target != null) onOpenSource(target)
                target != null
            },
            onMouseEvent = { viewModel.sendKey(it) },
            onReset = { viewModel.resetEmulator() },
            resizeKey = activeSessionId,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
        TerminalExtraKeys(
            ctrlLatched = ctrl,
            altLatched = alt,
            onCtrl = { viewModel.toggleCtrl() },
            onAlt = { viewModel.toggleAlt() },
            onKey = { viewModel.sendKey(it) },
            cursorSequence = { viewModel.cursorKey(it) },
            customMacros = customMacros
        )
    }
}

/**
 * Phase 7 (D9): a dropdown anchored on the session-number badge — status dot,
 * number + title, inline rename/close, and the "+ New session" footer row.
 */
@Composable
private fun SessionSwitcherMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    sessions: List<TerminalSessionItem>,
    activeId: String?,
    onSwitch: (String) -> Unit,
    onRename: (TerminalSessionItem) -> Unit,
    onClose: (TerminalSessionItem) -> Unit,
    onNew: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        sessions.forEach { item ->
            val status = item.session.lifecycle.value
            val statusColor = when (status) {
                TerminalLifecycle.STARTING -> Color(0xFFFFC107)
                TerminalLifecycle.RUNNING -> Color(0xFF4CAF50)
                TerminalLifecycle.FAILED -> Color(0xFFEF5350)
                TerminalLifecycle.EXITED -> Color(0xFF9E9E9E)
            }
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "${item.sessionNumber} · ${item.displayTitle}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = when (status) {
                                TerminalLifecycle.STARTING -> "starting shell…"
                                TerminalLifecycle.RUNNING -> stringResource(R.string.session_status_running)
                                TerminalLifecycle.FAILED -> "shell failed"
                                TerminalLifecycle.EXITED -> "exited"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(CodecTokens.space(Space.M))
                            .background(statusColor, CircleShape)
                    )
                },
                trailingIcon = {
                    Row {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = stringResource(R.string.session_rename),
                            modifier = Modifier
                                .size(CodecTokens.icon(CodecTokens.Icon.ACTION))
                                .clickable { onRename(item) }
                        )
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.session_close),
                            modifier = Modifier
                                .size(CodecTokens.icon(CodecTokens.Icon.ACTION))
                                .clickable { onClose(item) }
                        )
                    }
                },
                onClick = { onSwitch(item.id) }
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.session_new)) },
            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
            onClick = onNew
        )
    }
}

/**
 * Phase 105.3 — every link in the terminal, history included, each with Copy and
 * Open. The row shortens a long link to read it; both buttons use all of it.
 */
@Composable
private fun SelectUrlDialog(
    urls: List<String>,
    onOpen: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.terminal_select_url)) },
        text = {
            if (urls.isEmpty()) {
                Text(stringResource(R.string.terminal_select_url_empty))
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(urls) { url ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = UrlScan.display(url),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = { onCopy(url) },
                                    modifier = Modifier.heightIn(min = CodecTokens.space(CodecTokens.MIN_TOUCH))
                                ) { Text(stringResource(R.string.terminal_copy)) }
                                TextButton(
                                    onClick = { onOpen(url) },
                                    modifier = Modifier.heightIn(min = CodecTokens.space(CodecTokens.MIN_TOUCH))
                                ) { Text(stringResource(R.string.terminal_select_url_open)) }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.terminal_select_url_close)) }
        }
    )
}

private fun copyText(context: Context, text: String) {
    if (text.isBlank()) {
        Toast.makeText(context, context.getString(R.string.terminal_copy_empty), Toast.LENGTH_SHORT).show()
        return
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Terminal", text))
    Toast.makeText(context, context.getString(R.string.terminal_copied), Toast.LENGTH_SHORT).show()
}

private fun pasteFromClipboard(context: Context, viewModel: TerminalViewModel) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
    if (text.isNullOrEmpty()) {
        Toast.makeText(context, context.getString(R.string.terminal_clipboard_empty), Toast.LENGTH_SHORT).show()
        return
    }
    viewModel.send(viewModel.wrapPaste(text))
}
