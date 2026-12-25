package com.codeci.ide.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeci.ide.ui.components.HapticMoment
import com.codeci.ide.ui.components.PressableSurface
import com.codeci.ide.ui.components.SkeletonPackageRow
import com.codeci.ide.ui.components.rememberCodecHaptics
import com.codeci.ide.ui.theme.CodecTokens
import com.codeci.ide.ui.theme.CodecMotion
import com.codeci.ide.ui.theme.CodecTokens.Radius
import com.codeci.ide.ui.theme.CodecTokens.Space
import com.codeci.ide.ui.theme.CodecType
import com.codeci.ide.ui.theme.rememberMotionSpecs
import com.codeci.ide.R
import com.codeci.ide.ui.modules.CardFace
import com.codeci.ide.ui.modules.InstallFacts
import com.codeci.ide.ui.modules.InstallLabel
import com.codeci.ide.ui.modules.InstallMoment
import com.codeci.ide.ui.modules.InstallOutcome
import com.codeci.ide.ui.modules.InstallOutcomes
import com.codeci.ide.ui.modules.InstallSets
import com.codeci.ide.ui.modules.ListSource
import com.codeci.ide.ui.modules.PackagePins
import com.codeci.ide.ui.modules.PackagesState
import com.codeci.ide.ui.modules.PkgResult
import com.codeci.ide.ui.modules.PackageCatalog
import com.codeci.ide.ui.modules.PackageItem
import com.codeci.ide.ui.modules.PackageSection
import com.codeci.ide.ui.modules.PkgState
import com.codeci.ide.ui.modules.QuickAction
import com.codeci.ide.ui.terminal.SessionLabel
import com.codeci.ide.ui.terminal.SetupAction
import com.codeci.ide.ui.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.codeci.ide.ui.terminal.SetupGatePolicy
import com.codeci.ide.ui.terminal.ShellEnvironment
import com.codeci.ide.ui.viewmodels.PackagesViewModel
import com.codeci.ide.ui.viewmodels.TerminalViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.DateFormat
import java.util.Date

/**
 * Phase 106.2: activity-scoped, like the terminal: INSTALL sends the user to the
 * Terminal, and an install must still be known when they come back.
 */
@Composable
private fun activityPackagesViewModel(): PackagesViewModel {
    val activity = requireNotNull(LocalActivity.current) as ComponentActivity
    return viewModel(viewModelStoreOwner = activity)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModulesScreen(
    modifier: Modifier = Modifier,
    terminalViewModel: TerminalViewModel = activityTerminalViewModel(),
    packagesViewModel: PackagesViewModel = activityPackagesViewModel(),
    onNavigateToTerminal: () -> Unit = {}
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var customCommand by remember { mutableStateOf("") }
    // Phase 106 — the cards, what is on disk and what was run to prove it.
    val packages by packagesViewModel.state.collectAsState()
    // Phase 52.2 — skeleton rows match the loaded card rhythm until the saved
    // list and the disk have been read, instead of flashing a blank.
    val packageListReady = packages.loaded
    LaunchedEffect(Unit) { packagesViewModel.open() }
    // Phase 44.1 — the Packages tab stops lying. Every row here fires
    // `pkg …` into the terminal shell; while the one-time userland setup has
    // not produced a working `bin/pkg`, that produced a bare
    // "pkg: not found" — the owner's exact report. One gate
    // (SetupGatePolicy) now decides, one sentence explains, and the button
    // becomes VIEW SETUP instead of queueing a command that cannot work.
    val setupFacts by terminalViewModel.setupFacts.collectAsState()
    val installVerdict = remember(setupFacts) {
        SetupGatePolicy.can(SetupAction.INSTALL_PACKAGE, setupFacts)
    }
    val setupRefusal = installVerdict.message?.takeIf { !installVerdict.allowed }
    val prefixDir = remember(context) { ShellEnvironment.prefixDir(context.filesDir) }
    PackageOperationWatch(packages, packagesViewModel, prefixDir)
    // Phase 71.1 — the toast names the session the command is about to run in.
    val sessions by terminalViewModel.sessions.collectAsState()
    val activeSessionId by terminalViewModel.activeSessionId.collectAsState()
    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    val sessionNumber = activeSession?.sessionNumber
    val sessionTitle = activeSession?.displayTitle
    val runGated: (String, String) -> Unit = { command, label ->
        // A command that could actually run (CodeC's own `cc`, a compiled
        // executable, anything present in the userland or in /system/bin) is
        // never gated; only one that needs the missing `bin/pkg` is.
        val action = SetupGatePolicy.actionForCommand(command, prefixDir)
        val verdict = SetupGatePolicy.can(action, setupFacts)
        if (verdict.allowed) {
            Toast.makeText(
                context,
                SessionLabel.sentence("Running $label", sessionNumber, sessionTitle),
                Toast.LENGTH_SHORT
            ).show()
            terminalViewModel.sendCommand(command)
            onNavigateToTerminal()
        } else {
            // Refused out loud, never queued silently: a `pkg install` that
            // fires 40 s later with no visible cause is the same surprise this
            // phase exists to remove.
            Toast.makeText(
                context,
                verdict.message ?: NOT_READY,
                Toast.LENGTH_LONG
            ).show()
        }
    }
    // Phase 71.1 — the 📌 on a card. Stored as one string of catalog ids (most
    // recently pinned first); a pinned card rises into a "Pinned" group.
    val settingsManager = remember(context) { SettingsManager(context) }
    val pinnedRaw by settingsManager.pinnedPackagesFlow.collectAsState(initial = "")
    val pins = remember(pinnedRaw, packages.cards) {
        PackagePins.parse(pinnedRaw, packages.cards.map { it.id }.toSet())
    }
    val pinScope = rememberCoroutineScope()
    val togglePin: (PackageItem) -> Unit = { item ->
        val wasPinned = PackagePins.isPinned(pins, item.id)
        pinScope.launch {
            settingsManager.setPinnedPackages(PackagePins.serialize(PackagePins.toggle(pins, item.id)))
        }
        Toast.makeText(
            context,
            context.getString(if (wasPinned) R.string.package_unpinned else R.string.package_pinned, item.name),
            Toast.LENGTH_SHORT,
        ).show()
    }
    // Phase 33.2 — the "Unix tools" section is collapsed by default; a tap on
    // its header expands it. The language section is always open.
    var unixToolsExpanded by remember { mutableStateOf(false) }

    val filteredPackages = remember(searchQuery, packages.cards) {
        packages.cards.filter { item ->
            val query = searchQuery.trim().lowercase()
            query.isEmpty() ||
                item.name.lowercase().contains(query) ||
                item.id.lowercase().contains(query) ||
                item.binary.lowercase().contains(query) ||
                item.description.lowercase().contains(query) ||
                item.installCommand.lowercase().contains(query)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text("Packages & Tools", fontWeight = FontWeight.Bold)
            },
            actions = {
                // Phase 106.1/106.2 — a new list from the repository, and every
                // installed program is run once. Nothing else starts a check.
                IconButton(
                    onClick = { packagesViewModel.refresh() },
                    enabled = !packages.refreshing && packages.checking.isEmpty(),
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.packages_refresh),
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = CodecTokens.space(Space.L)),
            verticalArrangement = Arrangement.spacedBy(CodecTokens.space(Space.L))
        ) {
            // Phase 44.1 — the setup notice, once, at the top: what is
            // happening, and the tap that gets the user to where it happens.
            if (setupRefusal != null) {
                item(key = "setup_gate") {
                    SetupGateCard(
                        message = setupRefusal,
                        onViewSetup = onNavigateToTerminal
                    )
                }
            }
            // Phase 106.1 — an old list says so, and from when it is.
            if (packages.stale) {
                item(key = "list_source") { ListSourceNote(packages) }
            }
            // SEARCH BAR
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search packages or install commands…") },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = "Search")
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(CodecTokens.radius(Radius.M))
                )
            }

            // PACKAGES — Phase 33.2: "Languages & IntelliSense" is always open
            // and "Unix tools" is collapsed by default (tap the header to
            // expand). A typed search flattens both sections so a name is
            // found regardless of which section it lives in.
            if (!packageListReady) {
                items(
                    count = PackageCatalog.ALL_PACKAGES.size,
                    key = { "package_skeleton_$it" },
                ) {
                    SkeletonPackageRow()
                }
            } else if (filteredPackages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = CodecTokens.space(Space.XXL)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No packages match \"$searchQuery\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (searchQuery.isNotBlank()) {
                val (pinnedHits, otherHits) = PackagePins.arrange(filteredPackages, pins)
                items(pinnedHits + otherHits, key = { it.id }) { item ->
                    PackageCardRow(
                        item = item,
                        context = context,
                        terminalViewModel = terminalViewModel,
                        packages = packages,
                        packagesViewModel = packagesViewModel,
                        onNavigateToTerminal = onNavigateToTerminal,
                        setupRefusal = setupRefusal,
                        pinned = PackagePins.isPinned(pins, item.id),
                        onTogglePin = { togglePin(item) },
                        sessionNumber = sessionNumber,
                        sessionTitle = sessionTitle,
                    )
                }
            } else {
                // Phase 71.1 — the pinned group leads the list, in pin order; the
                // sections below hold everything that is not pinned.
                val (pinnedItems, unpinnedItems) = PackagePins.arrange(filteredPackages, pins)
                if (pinnedItems.isNotEmpty()) {
                    item(key = "section_PINNED") {
                        PackageSectionHeader(
                            title = stringResource(R.string.packages_pinned_header),
                            expanded = true,
                            collapsible = false,
                            onToggle = {},
                        )
                    }
                    items(pinnedItems, key = { "pinned_${it.id}" }) { item ->
                        PackageCardRow(
                            item = item,
                            context = context,
                            terminalViewModel = terminalViewModel,
                            packages = packages,
                            packagesViewModel = packagesViewModel,
                            onNavigateToTerminal = onNavigateToTerminal,
                            setupRefusal = setupRefusal,
                            pinned = true,
                            onTogglePin = { togglePin(item) },
                            sessionNumber = sessionNumber,
                            sessionTitle = sessionTitle,
                        )
                    }
                }
                PackageSection.ordered.forEach { section ->
                    val sectionItems = unpinnedItems.filter { PackageCatalog.sectionOf(it) == section }
                    if (sectionItems.isEmpty()) return@forEach
                    val expanded = section == PackageSection.LANGUAGES_INTELLISENSE || unixToolsExpanded
                    item(key = "section_${section.name}") {
                        PackageSectionHeader(
                            title = section.title,
                            expanded = expanded,
                            collapsible = section == PackageSection.UNIX_TOOLS,
                            onToggle = { unixToolsExpanded = !unixToolsExpanded },
                        )
                    }
                    if (expanded) {
                        itemsIndexed(sectionItems, key = { _, item -> item.id }) { _, item ->
                            PackageCardRow(
                                item = item,
                                context = context,
                                terminalViewModel = terminalViewModel,
                                packages = packages,
                                packagesViewModel = packagesViewModel,
                                onNavigateToTerminal = onNavigateToTerminal,
                                setupRefusal = setupRefusal,
                                pinned = false,
                                onTogglePin = { togglePin(item) },
                                sessionNumber = sessionNumber,
                                sessionTitle = sessionTitle,
                            )
                        }
                    }
                }
            }

            // QUICK SYSTEM ACTIONS
            item {
                Text(
                    text = "Quick Actions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(CodecTokens.space(Space.S))
                ) {
                    PackageCatalog.QUICK_ACTIONS.forEach { action ->
                        QuickActionChip(
                            action = action,
                            onClick = {
                                runGated(action.command, action.command)
                            }
                        )
                    }
                }
            }

            // CUSTOM COMMAND RUNNER
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(CodecTokens.radius(Radius.M))
                ) {
                    Column(modifier = Modifier.padding(CodecTokens.space(Space.L))) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.ACTION))
                            )
                            Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                            Text(
                                text = "Run Custom Command",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = customCommand,
                                onValueChange = { customCommand = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("e.g. pkg install -y git, cc main.c") },
                                singleLine = true,
                                shape = RoundedCornerShape(CodecTokens.radius(Radius.S))
                            )
                            Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                            Button(
                                onClick = {
                                    if (customCommand.isNotBlank()) {
                                        val cmd = customCommand.trim()
                                        runGated(cmd, cmd)
                                    }
                                },
                                enabled = customCommand.isNotBlank(),
                                shape = RoundedCornerShape(CodecTokens.radius(Radius.S))
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "Run", modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE)))
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(CodecTokens.space(Space.XXL)))
            }
        }
    }
}

/**
 * One package card inside a hub section, with the installed check and the
 * terminal hand-off wired. Shared by the sectioned list and the search-flat
 * list so both behave identically (Phase 33.2).
 */
@Composable
private fun PackageCardRow(
    item: PackageItem,
    context: Context,
    terminalViewModel: TerminalViewModel,
    packages: PackagesState,
    packagesViewModel: PackagesViewModel,
    onNavigateToTerminal: () -> Unit,
    setupRefusal: String? = null,
    pinned: Boolean = false,
    onTogglePin: () -> Unit = {},
    sessionNumber: Int? = null,
    sessionTitle: String? = null,
) {
    val motion = rememberMotionSpecs()
    // Phase 106.2 — what the disk and the last check say about every root of the
    // card. Before this a row asked whether one file existed.
    val status = packages.statusOf(item)
    val run = packages.runs[item.id]
    val installRunning = run?.active == true
    val checkingRoot = packages.checkingRoot(item)
    // Phase 71.1 — how the install ENDED, as `pkg` reports it. Cleared at the tap.
    var installFailed by remember(item.id, run) {
        mutableStateOf(run?.outcome == InstallOutcome.FAILED)
    }
    val isInstalled = status.installed
    // Phase 44.1 — a built-in package (the APK's own TCC `cc`) needs no
    // userland at all, so the setup gate never applies to it: C is never gated.
    val gated = setupRefusal != null && !item.isBuiltIn
    // Capability, not optimism, in both directions: `pkg install` and
    // `pkg uninstall` genuinely need the missing `bin/pkg`, but a binary that
    // is ALREADY in the prefix runs fine — so RUN stays live for an installed
    // package even while the setup gate is up.
    val runBlocked = gated && !isInstalled
    // Phase 51.3 — one policy decides what the row's primary action says at each
    // transition (INSTALL / INSTALLING / OPEN / UPDATE / RETRY); the copy itself
    // stays in strings.xml.
    val installFacts = InstallFacts(
        state = when {
            installRunning -> PkgState.INSTALLING
            isInstalled && status.face != CardFace.INCOMPLETE -> PkgState.INSTALLED
            else -> PkgState.NOT_INSTALLED
        },
        running = installRunning,
        progress = null,
        // Phase 71.1 — no longer a guess: `pkg` wrote a non-zero exit status for
        // THIS install (PkgResult). The terminal still holds the reason.
        failed = installFailed,
    )
    val installLabel = InstallMoment.labelFor(installFacts)
    val installLabelText = when (installLabel) {
        InstallLabel.INSTALL -> stringResource(R.string.install_label_install)
        InstallLabel.INSTALLING -> stringResource(R.string.install_label_installing)
        InstallLabel.OPEN -> stringResource(R.string.install_label_open)
        InstallLabel.UPDATE -> stringResource(R.string.install_label_update)
        InstallLabel.RETRY -> stringResource(R.string.install_label_retry)
    }
    val refuse: () -> Unit = {
        Toast.makeText(context, setupRefusal ?: NOT_READY, Toast.LENGTH_LONG).show()
        onNavigateToTerminal()
    }
    val failedRoot = run?.stoppedAt?.name?.takeIf { item.roots.size > 1 } ?: item.name
    val about = status.about.joinToString(", ") { it.name }
    // One line, and only when there is something to say: what is being done, what
    // failed, or why there is no ✓.
    val noteText = when {
        installRunning && run != null && run.roots.size > 1 -> stringResource(
            R.string.package_installing_step, run.current?.name.orEmpty(), run.index + 1, run.roots.size
        )
        installRunning -> null
        checkingRoot != null -> stringResource(R.string.package_checking, checkingRoot.name)
        InstallMoment.failureKind(installFacts) != null -> null
        // Ended without an error and without the package: declined, or given up on.
        run?.outcome == InstallOutcome.ENDED_WITHOUT_INSTALL && !isInstalled ->
            stringResource(R.string.package_not_installed, failedRoot)
        status.face == CardFace.UNCHECKED -> stringResource(R.string.package_unchecked)
        status.face == CardFace.FAILED -> stringResource(R.string.package_unverified, about)
        status.face == CardFace.INCOMPLETE -> stringResource(R.string.package_incomplete, about)
        else -> null
    }
    PackageItemCard(
        item = item,
        isInstalled = isInstalled,
        face = status.face,
        noteText = noteText,
        noteIsProblem = !installRunning && checkingRoot == null &&
            (status.face == CardFace.FAILED || status.face == CardFace.INCOMPLETE),
        installLabelText = installLabelText,
        installInFlight = installLabel == InstallLabel.INSTALLING,
        installFailedText = if (InstallMoment.failureKind(installFacts) != null) {
            stringResource(R.string.install_failed_retry, failedRoot)
        } else {
            null
        },
        pinned = pinned,
        onTogglePin = onTogglePin,
        onViewProgress = onNavigateToTerminal,
        crossfadeSpec = motion.floatOrSnap(CodecMotion.crossfadeSpec),
        setupRefusal = setupRefusal?.takeIf { gated && !isInstalled },
        packageActionsBlocked = gated,
        onViewSetup = onNavigateToTerminal,
        onInstall = {
            if (gated) {
                refuse()
            } else {
                // The moment the user's own install starts — the only state in
                // which the disk is polled for the finish. The command holds the
                // roots that need it, in order: a RETRY leaves the good ones alone.
                installFailed = false
                val installStartedAtSec = System.currentTimeMillis() / 1000
                val command = packagesViewModel.startInstall(item, installStartedAtSec)
                Toast.makeText(
                    context,
                    SessionLabel.sentence("Installing ${item.name}", sessionNumber, sessionTitle),
                    Toast.LENGTH_SHORT
                ).show()
                terminalViewModel.sendCommand(command)
                onNavigateToTerminal()
            }
        },
        onRun = {
            if (runBlocked) {
                refuse()
            } else {
                Toast.makeText(
                    context,
                    SessionLabel.sentence("Launching ${item.name}", sessionNumber, sessionTitle),
                    Toast.LENGTH_SHORT
                ).show()
                terminalViewModel.sendCommand(item.runCommand)
                onNavigateToTerminal()
            }
        },
        onUninstall = InstallSets.removeCommand(item.roots)?.let { command -> {
            if (gated) {
                refuse()
            } else {
                packagesViewModel.startRemoval(item)
                Toast.makeText(
                    context,
                    SessionLabel.sentence("Uninstalling ${item.name}", sessionNumber, sessionTitle),
                    Toast.LENGTH_SHORT
                ).show()
                terminalViewModel.sendCommand(command)
                onNavigateToTerminal()
            }
        } },
        onCopyCommand = { cmd ->
            copyToClipboard(context, cmd)
            Toast.makeText(context, "Copied: $cmd", Toast.LENGTH_SHORT).show()
        },
    )
}

/**
 * Phase 106.2 — while an install or an uninstall the user started is going on, look
 * at the disk every second and a half (never as a background poll for a screenful of
 * rows). The pure policies decide what it means; an install that has ended is
 * checked, and only then announced — once.
 */
@Composable
private fun PackageOperationWatch(
    packages: PackagesState,
    packagesViewModel: PackagesViewModel,
    prefixDir: java.io.File,
) {
    val context = LocalContext.current
    val haptics = rememberCodecHaptics()
    LaunchedEffect(packages.busy) {
        while (packages.busy) {
            delay(1_500)
            // The result is read FIRST: a `0` result then means that pkg had
            // finished before the disk was looked at.
            val (result, facts) = withContext(Dispatchers.IO) {
                val r = PkgResult.read(prefixDir)
                r to packagesViewModel.readFacts()
            }
            packagesViewModel.observe(facts) { run ->
                InstallOutcomes.decide(
                    packageNames = InstallSets.pkgTargets(run),
                    startedAtSec = run.startedAtSec,
                    installedOnDisk = InstallSets.landed(run, facts, result),
                    result = result,
                )
            }
        }
    }
    val finished = packages.toAnnounce()
    LaunchedEffect(finished) {
        if (finished == null) return@LaunchedEffect
        packagesViewModel.announced(finished.itemId)
        val item = packages.cards.firstOrNull { it.id == finished.itemId } ?: return@LaunchedEffect
        val before = if (finished.fresh) PkgState.NOT_INSTALLED else PkgState.INSTALLED
        val now = if (packages.statusOf(item).face == CardFace.VERIFIED) PkgState.INSTALLED else PkgState.NOT_INSTALLED
        if (InstallMoment.celebrateOnFinish(before, now)) {
            haptics.perform(HapticMoment.INSTALL_FINISHED)
            Toast.makeText(
                context,
                context.getString(R.string.install_finished, item.name),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}

/** Phase 106.1 — said only while the list on the screen is not the repository's own. */
@Composable
private fun ListSourceNote(packages: PackagesState) {
    val savedAt = packages.savedAtMs
    Text(
        text = if (packages.source == ListSource.BUNDLED || savedAt == null) {
            stringResource(R.string.packages_list_bundled)
        } else {
            stringResource(
                R.string.packages_list_saved,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(savedAt)),
            )
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Phase 44.1 — the one place the Packages tab explains why nothing can be
 * installed yet. The sentence is [SetupGatePolicy]'s, i.e. the same one the
 * setup bar and the terminal show; the button takes the user to the setup
 * instead of firing a command into a prefix that has no `pkg`.
 */
@Composable
private fun SetupGateCard(
    message: String,
    onViewSetup: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CodecTokens.radius(Radius.M)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = CodecTokens.space(Space.L), end = CodecTokens.space(Space.S), top = CodecTokens.space(Space.M), bottom = CodecTokens.space(Space.M)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.ACTION))
            )
            Spacer(modifier = Modifier.width(CodecTokens.space(Space.M)))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onViewSetup) {
                Text("VIEW SETUP")
            }
        }
    }
}

/**
 * Phase 33.2 — a hub section header. The language section is a plain label;
 * the "Unix tools" section carries a collapse/expand chevron.
 */
@Composable
private fun PackageSectionHeader(
    title: String,
    expanded: Boolean,
    collapsible: Boolean,
    onToggle: () -> Unit,
) {
    // Phase 51.4 — a press needs an edge to happen inside. A collapsible
    // header is a real surface, so it gets the phase's one containment rule
    // (radius + press state + the touch floor); a plain label keeps none of it
    // (`contained = collapsible`) and stays the flat line it was.
    PressableSurface(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CodecTokens.radius(Radius.S)),
        containerColor = Color.Transparent,
        contentPadding = PaddingValues(vertical = CodecTokens.space(Space.S)),
        contained = collapsible,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            if (collapsible) {
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    action: QuickAction,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .clickable { onClick() }
            .clip(RoundedCornerShape(CodecTokens.radius(Radius.S))),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = CodecTokens.space(Space.M), vertical = CodecTokens.space(Space.S)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Terminal,
                contentDescription = action.title,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE))
            )
            Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
            Column {
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = action.subtitle,
                    // Phase 50.3 — the caption role (11sp) instead of a 10sp
                    // literal: one step up, same place in the hierarchy.
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun PackageItemCard(
    item: PackageItem,
    isInstalled: Boolean,
    /** Phase 106.2 — which badge: only a card whose every check passed wears the ✓. */
    face: CardFace,
    /** Phase 106.2 — progress of a set, a running check, or why there is no ✓. */
    noteText: String? = null,
    noteIsProblem: Boolean = false,
    /** Phase 51.3 — the word the primary action wears (InstallMoment). */
    installLabelText: String,
    /** Phase 51.3 — true while the user's own install is in flight. */
    installInFlight: Boolean = false,
    /** Phase 71.1 — the one sentence under the command when the install failed. */
    installFailedText: String? = null,
    /** Phase 71.1 — the 📌 state and its toggle. */
    pinned: Boolean = false,
    onTogglePin: () -> Unit = {},
    /** Phase 71.1 — INSTALLING is a door to the Terminal, where the progress is. */
    onViewProgress: () -> Unit = {},
    /** Phase 51.3 — the shared spec for the badge's state change (50.4). */
    crossfadeSpec: androidx.compose.animation.core.FiniteAnimationSpec<Float>,
    onInstall: () -> Unit,
    onRun: () -> Unit,
    /** Null when the card holds something CodeC itself needs. */
    onUninstall: (() -> Unit)?,
    onCopyCommand: (String) -> Unit,
    setupRefusal: String? = null,
    packageActionsBlocked: Boolean = false,
    onViewSetup: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CodecTokens.radius(Radius.M)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = CodecTokens.elevation(CodecTokens.Elevation.RAISED))
    ) {
        Column(modifier = Modifier.padding(CodecTokens.space(Space.L))) {
            // HEADER
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "${item.category.title} · ${item.id}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.partOf != null) {
                        Text(
                            text = stringResource(R.string.package_part_of, item.partOf),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // STATUS BADGE — Phase 51.3: the INSTALLED badge does not
                // appear, it arrives, on the shared crossfade spec (and snaps
                // when the platform's animations are off). A state change the
                // user waited minutes for deserves to be seen.
                Crossfade(
                    targetState = face,
                    animationSpec = crossfadeSpec,
                    label = "installBadge",
                ) { shown ->
                    if (shown == CardFace.VERIFIED) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(CodecTokens.radius(Radius.S)))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = CodecTokens.space(Space.S), vertical = CodecTokens.space(Space.XS))
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Installed",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE))
                                )
                                Spacer(modifier = Modifier.width(CodecTokens.space(Space.XS)))
                                Text(
                                    text = if (item.isBuiltIn) "BUILT-IN" else "INSTALLED",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(CodecTokens.radius(Radius.S)))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = CodecTokens.space(Space.S), vertical = CodecTokens.space(Space.XS))
                        ) {
                            Text(
                                text = when (shown) {
                                    CardFace.FAILED -> stringResource(R.string.package_badge_unverified)
                                    CardFace.INCOMPLETE -> stringResource(R.string.package_badge_incomplete)
                                    CardFace.UNCHECKED -> if (item.isBuiltIn) "BUILT-IN" else "INSTALLED"
                                    else -> "AVAILABLE"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (shown == CardFace.FAILED || shown == CardFace.INCOMPLETE) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
                // Phase 71.1 — 📌 pin to the top of the list. A real IconButton (the
                // 48 dp floor is the component's own), named for TalkBack.
                IconButton(onClick = onTogglePin) {
                    Icon(
                        imageVector = if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (pinned) {
                            stringResource(R.string.package_unpin_action, item.name)
                        } else {
                            stringResource(R.string.package_pin_action, item.name)
                        },
                        tint = if (pinned) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.ACTION))
                    )
                }
            }

            Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))

            // DESCRIPTION
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))

            // COMMAND SNIPPET BOX
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CodecTokens.radius(Radius.S)))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(CodecTokens.radius(Radius.S)))
                    .padding(horizontal = CodecTokens.space(Space.M), vertical = CodecTokens.space(Space.S))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$ ${item.installCommand}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = CodecType.codeFamily,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onCopyCommand(item.installCommand) },
                        modifier = Modifier.size(CodecTokens.space(CodecTokens.MIN_TOUCH))
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Copy Command",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE))
                        )
                    }
                }
            }

            if (noteText != null) {
                Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                Text(
                    text = noteText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (noteIsProblem) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            if (installFailedText != null) {
                // Phase 71.1 — one sentence, the truth, and where to look
                // (Phase 44's law for failures); RETRY is the button below.
                Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                Text(
                    text = installFailedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))

            // ACTIONS
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isInstalled && !installInFlight) {
                    // Phase 44.1 — UNINSTALL/REINSTALL are `pkg` transactions:
                    // they disappear while the setup gate is up rather than
                    // failing with "pkg: not found". RUN stays: the binary is
                    // already in the prefix.
                    if (!item.isBuiltIn && !packageActionsBlocked) {
                        if (onUninstall != null) {
                            TextButton(onClick = onUninstall) {
                                Text("UNINSTALL", color = MaterialTheme.colorScheme.error)
                            }
                            Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                        }
                        // Phase 106.2 — RETRY and INSTALL touch only the roots the
                        // note names; REINSTALL puts the whole card back.
                        OutlinedButton(onClick = onInstall) {
                            Text(
                                when (face) {
                                    CardFace.FAILED -> stringResource(R.string.install_label_retry)
                                    CardFace.INCOMPLETE -> installLabelText
                                    else -> "REINSTALL"
                                }
                            )
                        }
                        Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                    }
                    Button(onClick = onRun) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE))
                        )
                        Spacer(modifier = Modifier.width(CodecTokens.space(Space.XS)))
                        Text(if (item.isBuiltIn) "RUN CC" else "RUN")
                    }
                } else if (setupRefusal != null) {
                    // Phase 44.1 — no `pkg` command is fired, silently queued
                    // or pretended to work: the row says where the setup is.
                    OutlinedButton(onClick = onViewSetup) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE))
                        )
                        Spacer(modifier = Modifier.width(CodecTokens.space(Space.XS)))
                        Text("VIEW SETUP")
                    }
                } else {
                    // Phase 71.1 — while the install runs the button is a door to
                    // the Terminal (where the progress is), not a dead control.
                    Button(onClick = if (installInFlight) onViewProgress else onInstall) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.INLINE))
                        )
                        Spacer(modifier = Modifier.width(CodecTokens.space(Space.XS)))
                        Text(installLabelText)
                    }
                }
            }
        }
    }
}

/** Fallback for a refusal whose sentence is somehow missing (never expected). */
private const val NOT_READY = "CodeC's Linux tools aren't ready yet."

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clip = ClipData.newPlainText("Command", text)
    clipboard?.setPrimaryClip(clip)
}
