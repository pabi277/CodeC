package com.codeci.ide.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.IconButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import com.codeci.ide.ui.theme.CodecType
import com.codeci.ide.ui.theme.CodecTokens
import com.codeci.ide.ui.theme.CodecTokens.Radius
import com.codeci.ide.ui.theme.CodecTokens.Space
import com.codeci.ide.ui.projects.GitErrors
import com.codeci.ide.ui.projects.StorageAccessAndroid
import com.codeci.ide.ui.projects.StorageAccessState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.TextFieldValue
import com.codeci.ide.ui.keyboard.CodecKeyboard
import com.codeci.ide.ui.keyboard.KeyboardDefaults
import com.codeci.ide.ui.keyboard.ShiftState
import com.codeci.ide.ui.services.EmbeddedCompiler
import com.codeci.ide.ui.services.LiveRunStamps
import com.codeci.ide.ui.services.TempGc
import com.codeci.ide.ui.services.TempMeasure
import com.codeci.ide.ui.stats.StatsManager
import com.codeci.ide.ui.stats.StreakFacts
import com.codeci.ide.ui.stats.StreakLine
import com.codeci.ide.ui.projects.GitCredentialsStore
import com.codeci.ide.ui.settings.SettingsManager
import com.codeci.ide.ui.settings.SettingsCatalog
import com.codeci.ide.ui.settings.SettingsDisclosure
import com.codeci.ide.ui.settings.SettingsSearch
import com.codeci.ide.ui.settings.SettingsViewState
import com.codeci.ide.ui.terminal.ShellEnvironment
import com.codeci.ide.ui.utils.DeviceDiagnostics
import com.codeci.ide.ui.theme.AccentPalette
import com.codeci.ide.ui.theme.AppThemeMode
import com.codeci.ide.ui.theme.CodecPalette
import com.codeci.ide.ui.theme.EditorThemeType
import com.codeci.ide.ui.theme.TerminalThemeType
import com.codeci.ide.ui.theme.ThemeManager
import com.codeci.ide.ui.theme.getEditorTheme
import com.codeci.ide.ui.theme.getTerminalTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onNavigateToLogs: () -> Unit = {},
    /** reportCrash=true is the crash-loop hand-off: feedback pre-ticks both attachments. */
    onNavigateToFeedback: (reportCrash: Boolean) -> Unit = {},
    /**
     * Phase 49.2 — the exit prompt's SECOND DOOR: the same
     * "Enjoying CodeC?" dialog the root back press shows, on demand. A
     * tester whose device never surfaces the prompt (a gesture-nav home
     * swipe sends no back event at all — PART_49_2 cause C) can still
     * reach it, and the exit-survey funnel does not depend on which phone
     * is in hand.
     */
    onShowExitPrompt: () -> Unit = {}
) {
    val context = LocalContext.current
    val themeManager = remember { ThemeManager(context) }
    val settingsManager = remember { SettingsManager(context) }
    // Phase 52.3 — read the counters that already exist; this screen never
    // writes them and introduces no DataStore key.
    val statsManager = remember { StatsManager(context) }
    val totalRuns by statsManager.totalRunsFlow.collectAsState(initial = 0)
    val totalFilesCreated by statsManager.totalFilesCreatedFlow.collectAsState(initial = 0)
    val currentStreak by statsManager.currentStreakFlow.collectAsState(initial = 0)
    val lastRunDate by statsManager.lastRunDateFlow.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    
    val currentAppTheme by themeManager.appThemeFlow.collectAsState(initial = AppThemeMode.SYSTEM)
    val currentEditorTheme by themeManager.editorThemeFlow.collectAsState(initial = EditorThemeType.VS_CODE_DARK_PLUS)
    val currentTerminalTheme by themeManager.terminalThemeFlow.collectAsState(initial = TerminalThemeType.DRACULA)

    val fontSize by settingsManager.fontSizeFlow.collectAsState(initial = 16f)
    val fontFamily by settingsManager.fontFamilyFlow.collectAsState(initial = "Monospace")
    val tabSize by settingsManager.tabSizeFlow.collectAsState(initial = 4)
    val lineNumbers by settingsManager.lineNumbersFlow.collectAsState(initial = true)
    val autoIndent by settingsManager.autoIndentFlow.collectAsState(initial = true)
    val wordWrap by settingsManager.wordWrapFlow.collectAsState(initial = false)

    // Phase 27.3 — completion surfaces (master off = the whole feature is gone).
    val completionMaster by settingsManager.completionMasterFlow.collectAsState(initial = true)
    val completionGhost by settingsManager.completionGhostFlow.collectAsState(initial = false)
    val completionStrip by settingsManager.completionStripFlow.collectAsState(initial = true)
    val completionPanel by settingsManager.completionPanelFlow.collectAsState(initial = true)
    val completionDebounceMs by settingsManager.completionDebounceMsFlow.collectAsState(initial = 120)

    // Phase 28.2 — CodeC Keys (the dedicated in-app code keyboard; opt-in
    // until the device round flips the default).
    val codecKeysOn by settingsManager.codecKeysEnabledFlow.collectAsState(initial = false) // 47.2 default OFF
    val keepKeysOpen by settingsManager.editorKeepKeysOpenFlow.collectAsState(initial = true)
    val codecKeysHaptics by settingsManager.codecKeysHapticsFlow.collectAsState(initial = true)
    val codecKeysHeight by settingsManager.codecKeysHeightFlow.collectAsState(initial = 1f)

    val cStandard by settingsManager.cStandardFlow.collectAsState(initial = "C11")
    val warningLevel by settingsManager.warningLevelFlow.collectAsState(initial = "Standard")
    val optimizationLevel by settingsManager.optimizationLevelFlow.collectAsState(initial = "O0")
    val terminalFontSize by settingsManager.terminalFontSizeFlow.collectAsState(initial = 12f)
    val terminalFontFamily by settingsManager.terminalFontFamilyFlow.collectAsState(initial = "JetBrains Mono")
    val terminalExtraKeysMacros by settingsManager.terminalExtraKeysMacrosFlow.collectAsState(initial = "")
    val accentColor by settingsManager.accentColorFlow.collectAsState(initial = AccentPalette.DEFAULT_STORAGE_HEX)
    val matchWallpaper by settingsManager.matchWallpaperFlow.collectAsState(initial = false)
    // Phase 51.4 — the app chrome's haptics (the eight moments), default on.
    val haptics by settingsManager.hapticsFlow.collectAsState(initial = true)

    // Phase 62 — two reads moved up from the About section: Developer Options reads them too, and
    // a folded section must never carry off a declaration its neighbour uses. Nothing else changed
    // — both were already evaluated on every recomposition.
    val devModeUnlocked by settingsManager.devModeUnlockedFlow.collectAsState(initial = false)
    val showFilePaths by settingsManager.showFilePathsFlow.collectAsState(initial = false)

    // Phase 62 + 74.1 — search and folds are view state, not preferences. Keep the
    // query over rotation; folds intentionally use `remember` so a fresh Settings
    // visit always starts with every section collapsed.
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    var foldedSectionsCsv by remember {
        mutableStateOf(SettingsDisclosure.initialCollapsedCsv())
    }
    // Phase 102 — the verified-update consent point. One tap must no longer
    // run straight from "an update exists" to a system install: the dialog
    // this state drives is where the user consents AND where the Play
    // Protect heads-up lives (the APK targets API 28 on purpose, so recent
    // Android will call it "built for an older version" — expected, not
    // unsafe). Null means no dialog.
    var pendingUpdate by remember {
        mutableStateOf<com.codeci.ide.ui.services.UpdateCheck.UpdateAvailable?>(null)
    }
    val foldedSections = remember(foldedSectionsCsv) { SettingsDisclosure.parse(foldedSectionsCsv) }
    val settingsView = remember(settingsQuery, foldedSections) {
        SettingsViewState(
            query = settingsQuery,
            folded = foldedSections,
            onToggleSection = { section ->
                foldedSectionsCsv = SettingsDisclosure.serialize(
                    SettingsDisclosure.toggle(foldedSections, section)
                )
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(com.codeci.ide.R.string.settings_title)) })
        SettingsSearchField(query = settingsQuery, onQueryChange = { settingsQuery = it })
        CompositionLocalProvider(LocalSettingsView provides settingsView) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            
            // EDITOR SETTINGS
            SettingsSection("Editor Settings") {
            SettingsSectionHeader("Editor Settings")
            
            SettingsSlider(
                title = "Font Size",
                value = fontSize,
                valueRange = 12f..32f,
                steps = 20,
                onValueChange = { scope.launch { settingsManager.setFontSize(it) } },
                valueLabel = "${fontSize.toInt()} sp"
            )
            
            SettingsDropdown(
                title = "Font Family",
                selectedOption = fontFamily,
                options = listOf("Monospace", "Courier", "Sans Serif", "Serif"),
                onOptionSelected = { scope.launch { settingsManager.setFontFamily(it) } }
            )
            
            SettingsDropdown(
                title = "Tab Size",
                selectedOption = "$tabSize spaces",
                options = listOf("2 spaces", "4 spaces", "8 spaces"),
                onOptionSelected = { scope.launch { settingsManager.setTabSize(it.split(" ")[0].toInt()) } }
            )
            
            SettingsSwitch(title = "Line Numbers", checked = lineNumbers, onCheckedChange = { scope.launch { settingsManager.setLineNumbers(it) } })
            SettingsSwitch(title = "Auto Indent", checked = autoIndent, onCheckedChange = { scope.launch { settingsManager.setAutoIndent(it) } })
            SettingsSwitch(title = "Word Wrap", checked = wordWrap, onCheckedChange = { scope.launch { settingsManager.setWordWrap(it) } })

            // Phase 27.3 — phone-native autocomplete surfaces. The master
            // switch removes ALL completion chrome (ghost, chips, panel).
            SettingsSwitch(
                title = "Autocompletion",
                checked = completionMaster,
                onCheckedChange = { scope.launch { settingsManager.setCompletionMaster(it) } }
            )
            SettingsItem(
                title = "How suggestions appear",
                subtitle = "Suggestions never steal Enter and never complete by themselves. " +
                    "Ghost text = dimmed hint in the code (tap it, \"TAB ▸\" or \"→\" to accept, " +
                    "long-press TAB still indents). Chips = tap targets in the keys row " +
                    "(swipe down dismisses for the word). \"⌄ more\" opens the full list."
            )
            if (completionMaster) {
                SettingsSwitch(
                    title = "Inline ghost text",
                    checked = completionGhost,
                    onCheckedChange = { scope.launch { settingsManager.setCompletionGhost(it) } }
                )
                SettingsSwitch(
                    title = "Suggestion chips in the keys row",
                    checked = completionStrip,
                    onCheckedChange = { scope.launch { settingsManager.setCompletionStrip(it) } }
                )
                SettingsSwitch(
                    title = "\"⌄ more\" opens the full completion panel",
                    checked = completionPanel,
                    onCheckedChange = { scope.launch { settingsManager.setCompletionPanel(it) } }
                )
                SettingsDropdown(
                    title = "Suggestion delay",
                    selectedOption = "$completionDebounceMs ms",
                    options = listOf("120 ms", "240 ms"),
                    onOptionSelected = {
                        scope.launch {
                            settingsManager.setCompletionDebounceMs(it.split(" ")[0].toInt())
                        }
                    }
                )
            }

            }
            SettingsSection("CodeC Keys") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            // CODEC KEYS — Phase 28.2, default flipped by Phase 47.2 (owner:
            // "System keyboard make default user can change to app keyboard
            // if they want"). The SYSTEM keyboard is the default now; this
            // switch turns the code keyboard ON and it works exactly as
            // Phases 26/27/28/30 built it (ghost accept, popups, haptics,
            // space-bar trackpad). While it is ON the system IME steps aside
            // for the editor surface (a run waiting for stdin always gets it
            // back, and leaving the editor restores it). A stored value
            // always wins over the default: nobody who chose CodeC Keys
            // loses it on upgrade.
            SettingsSectionHeader("CodeC Keys")
            SettingsItem(
                title = "Dedicated in-app code keyboard",
                subtitle = "Off by default — CodeC uses your phone's keyboard. Turn it on for a code-QWERTY " +
                    "the app draws itself: flick up for digits and symbols, hold for popups, ⌫ hold-repeats, " +
                    "flick-up on ⌫ deletes a word. It exists only inside the editor and is not a system IME."
            )
            SettingsSwitch(
                title = "CodeC Keys",
                checked = codecKeysOn,
                onCheckedChange = { scope.launch { settingsManager.setCodecKeysEnabled(it) } }
            )
            if (codecKeysOn) {
                SettingsSwitch(
                    title = "Keep the code keyboard open while editing",
                    checked = keepKeysOpen,
                    onCheckedChange = { scope.launch { settingsManager.setEditorKeepKeysOpen(it) } }
                )
                SettingsSwitch(
                    title = "Haptic tick per key",
                    checked = codecKeysHaptics,
                    onCheckedChange = { scope.launch { settingsManager.setCodecKeysHaptics(it) } }
                )
                SettingsSlider(
                    title = "Key row height",
                    value = codecKeysHeight,
                    valueRange = 0.7f..1.3f,
                    steps = 0,
                    onValueChange = { v -> scope.launch { settingsManager.setCodecKeysHeight(v) } },
                    valueLabel = "${(codecKeysHeight * 100).roundToInt()}%"
                )
                Text(
                    text = "Preview (live — taps here type nowhere)",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = CodecTokens.space(Space.L), top = CodecTokens.space(Space.XS), bottom = CodecTokens.space(Space.XS))
                )
                CodecKeyboard(
                    layout = KeyboardDefaults.codeQwerty().copy(heightScale = codecKeysHeight),
                    shift = ShiftState.OFF,
                    onShiftChange = {},
                    onLayerChange = {},
                    textFieldValue = TextFieldValue(""),
                    onValueChange = {},
                    haptics = false,
                    modifier = Modifier.padding(horizontal = CodecTokens.space(Space.S))
                )
            }

            }
            SettingsSection("Compiler") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            // COMPILER — Phase 38.2 merged the three compiler sections
            // (Compiler Settings + Built-in Compiler + Termux Engine)
            // into one. There is nothing to pick here: since Phase 21 the
            // app always runs AUTO (built-in TCC → bundled Clang → Termux
            // fallback), so the section carries the real settings (C
            // standard / warnings / optimization), the engine explanation
            // and the TCC status line — and the Termux *bridge UI* is gone
            // (the fallback engine itself is untouched; its setup steps
            // now appear only in the error path that needs them, via
            // CompilerRemediation in the Output Panel).
            SettingsSectionHeader("Compiler")

            SettingsDropdown(
                title = "C Standard",
                selectedOption = cStandard,
                options = listOf("C89", "C99", "C11", "C17"),
                onOptionSelected = { scope.launch { settingsManager.setCStandard(it) } }
            )

            SettingsDropdown(
                title = "Warning Level",
                selectedOption = warningLevel,
                options = listOf("None", "Standard", "All (-Wall -Wextra)"),
                onOptionSelected = { scope.launch { settingsManager.setWarningLevel(it) } }
            )

            SettingsDropdown(
                title = "Optimization Level",
                selectedOption = optimizationLevel,
                options = listOf("O0", "O1", "O2", "O3"),
                onOptionSelected = { scope.launch { settingsManager.setOptimizationLevel(it) } }
            )

            SettingsItem(
                title = "Engine",
                subtitle = "C compiles with the built-in TCC by default — offline, instant, " +
                    "no download. C++ and advanced C11/C17 code need the full LLVM " +
                    "toolchain: install it from Packages (or run \"pkg install clang\" in " +
                    "the terminal) and RUN \u25b6 offers it automatically when a file needs it. " +
                    "If the built-in compiler cannot run on your device, CodeC can use a " +
                    "compatible terminal app's compiler automatically."
            )

            var tccState by remember { mutableStateOf(loadTccUiState(context)) }
            SettingsItem(
                title = "Built-in TCC status",
                subtitle = buildTccStatusText(tccState)
            )

            }
            SettingsSection("Terminal") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            SettingsSectionHeader(stringResource(com.codeci.ide.R.string.terminal_settings))
            SettingsSlider(
                title = stringResource(com.codeci.ide.R.string.terminal_font_size),
                value = terminalFontSize,
                valueRange = 8f..28f,
                steps = 19,
                onValueChange = { scope.launch { settingsManager.setTerminalFontSize(it) } },
                valueLabel = "${terminalFontSize.toInt()} sp"
            )
            SettingsDropdown(
                title = stringResource(com.codeci.ide.R.string.terminal_font_family),
                selectedOption = terminalFontFamily,
                options = listOf("JetBrains Mono", "Monospace", "Courier", "Sans Serif", "Serif"),
                onOptionSelected = { scope.launch { settingsManager.setTerminalFontFamily(it) } }
            )
            SettingsDropdown(
                title = stringResource(com.codeci.ide.R.string.terminal_theme),
                selectedOption = currentTerminalTheme.name.lowercase().replaceFirstChar { it.uppercase() }.replace("_", " "),
                options = TerminalThemeType.values().map { it.name.lowercase().replaceFirstChar { char -> char.uppercase() }.replace("_", " ") },
                onOptionSelected = { option ->
                    val theme = TerminalThemeType.values().first { 
                        it.name.lowercase().replaceFirstChar { char -> char.uppercase() }.replace("_", " ") == option 
                    }
                    scope.launch { themeManager.setTerminalTheme(theme) }
                }
            )

            Box(modifier = Modifier.padding(CodecTokens.space(Space.L))) {
                TerminalThemePreview(
                    terminalTheme = currentTerminalTheme,
                    fontFamily = terminalFontFamily,
                    fontSize = terminalFontSize
                )
            }

            SettingsItem(
                title = stringResource(com.codeci.ide.R.string.nav_terminal),
                subtitle = "In-app VT/ANSI terminal with a real PTY, built-in TCC compiler (cc), and signed CodeC package manager (pkg)."
            )

            }
            SettingsSection("Terminal Extra-Keys & Shortcuts") {
            var editingMacros by remember(terminalExtraKeysMacros) { mutableStateOf(terminalExtraKeysMacros) }
            var macrosSaved by remember { mutableStateOf(false) }

            SettingsSectionHeader("Terminal Extra-Keys & Shortcuts")

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S)),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(CodecTokens.radius(Radius.M))
            ) {
                Column(modifier = Modifier.padding(CodecTokens.space(Space.L))) {
                    Text(
                        text = "Custom Extra-Key Shortcuts",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Add custom shortcut buttons to the terminal key bar (e.g. 'pkg install nano', 'git status', 'make', 'cc').",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))
                    OutlinedTextField(
                        value = editingMacros,
                        onValueChange = {
                            editingMacros = it
                            macrosSaved = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("pkg install nano, git status, make") },
                        label = { Text("Extra Keys (comma-separated)") },
                        singleLine = false,
                        maxLines = 3
                    )
                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = {
                            editingMacros = if (editingMacros.isBlank()) "pkg install nano, git status, make" else "$editingMacros, pkg install nano"
                            macrosSaved = false
                        }) {
                            Text("+ ADD EXAMPLE")
                        }
                        TextButton(onClick = {
                            scope.launch {
                                settingsManager.setTerminalExtraKeysMacros(editingMacros)
                                macrosSaved = true
                                Toast.makeText(context, "Shortcuts saved ✓", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Text(if (macrosSaved) "SAVED ✓" else "SAVE SHORTCUTS")
                        }
                    }
                }
            }

            }
            SettingsSection("Package Repository & Trust") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            // PACKAGE REPOSITORY & TRUST (Phase 4 Part 4.3)
            SettingsSectionHeader("Package Repository & Trust")

            var trustInfo by remember {
                mutableStateOf(ShellEnvironment.getRepositoryTrustInfo(context.filesDir))
            }
            var checkingRepo by remember { mutableStateOf(false) }
            var repoStatusMessage by remember { mutableStateOf<String?>(null) }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S)),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(CodecTokens.radius(Radius.M))
            ) {
                Column(modifier = Modifier.padding(CodecTokens.space(Space.L))) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (trustInfo.keyringInstalled) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = "Trust Status",
                            tint = if (trustInfo.keyringInstalled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.NAV))
                        )
                        Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                        Text(
                            text = if (trustInfo.keyringInstalled) "CodeC Official Signed Channel" else "Keyring Missing",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (trustInfo.keyringInstalled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))
                    Text(
                        text = "• Channel: ${trustInfo.channelName}\n" +
                            "• Repository: ${trustInfo.repositoryUrl}\n" +
                            (if (trustInfo.repositoryUrls.size > 1) {
                                "• Also: ${trustInfo.repositoryUrls.drop(1).joinToString(", ")}\n"
                            } else "") +
                            "• Families: ${if (trustInfo.families.isEmpty()) "single tree (migrating)" else trustInfo.families.joinToString(", ")}\n" +
                            "• Trust Model: OpenPGP gpgv (Fail-Closed)\n" +
                            "• Keyring: ${trustInfo.keyringName} (${if (trustInfo.keyringInstalled) "${trustInfo.keyringSize} bytes" else "missing"})\n" +
                            "• Signing Subkey: ${trustInfo.signingFingerprint.take(8)}...${trustInfo.signingFingerprint.takeLast(8)}\n" +
                            "• Userland: ${if (trustInfo.userlandInstalled) "Phase 3 (Installed, ${trustInfo.arch ?: "unknown"})" else "Not installed"}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = CodecType.codeFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (repoStatusMessage != null) {
                        Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                        Text(
                            text = repoStatusMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    checkingRepo = true
                                    repoStatusMessage = "Checking repository signature…"
                                    val isOnline = ShellEnvironment.checkRepositoryOnline()
                                    trustInfo = ShellEnvironment.getRepositoryTrustInfo(context.filesDir)
                                    repoStatusMessage = if (isOnline) {
                                        "Repository online & InRelease reachable ✓"
                                    } else {
                                        "Repository unreachable (offline or network error)"
                                    }
                                    checkingRepo = false
                                }
                            },
                            enabled = !checkingRepo
                        ) {
                            Text(if (checkingRepo) "CHECKING…" else "CHECK REPOSITORY")
                        }
                    }
                }
            }

            }
            SettingsSection("GitHub Account") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            // GITHUB ACCOUNT (Phase 13 — Git integration credentials)
            SettingsSectionHeader("GitHub Account")

            val gitStore = remember { GitCredentialsStore(context) }
            var gitHubUser by remember { mutableStateOf("") }
            var gitHubToken by remember { mutableStateOf("") }
            var gitAuthorName by remember { mutableStateOf("") }
            var gitAuthorEmail by remember { mutableStateOf("") }
            var tokenVisible by remember { mutableStateOf(false) }
            var gitSavedMessage by remember { mutableStateOf<String?>(null) }
            var gitLoaded by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                val stored = gitStore.stored()
                gitHubToken = stored.token
                gitHubUser = stored.username
                gitAuthorName = stored.authorName
                gitAuthorEmail = stored.authorEmail
                gitLoaded = true
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S)),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(CodecTokens.radius(Radius.M))
            ) {
                Column(modifier = Modifier.padding(CodecTokens.space(Space.L))) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (gitHubToken.isNotBlank()) Icons.Default.CheckCircle else Icons.Default.Info,
                            contentDescription = "GitHub Status",
                            tint = if (gitHubToken.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.NAV))
                        )
                        Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                        Text(
                            text = if (gitHubToken.isNotBlank()) {
                                "Connected (${gitHubUser.ifBlank { "oauth2" }} · ••••${gitHubToken.takeLast(4)})"
                            } else {
                                "Not connected"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (gitHubToken.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))
                    Text(
                        text = "A fine-grained Personal Access Token (repo contents read/write) enables push from the Source Control pane. The token stays in app-private storage — it is never written to repositories or logs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Phase 17 follow-up — a one-tap path to GitHub's token
                    // page, so "no token" never means "go figure it out".
                    Text(
                        text = "Create a GitHub token ↗",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = CodecTokens.space(Space.XS))
                            .clip(RoundedCornerShape(CodecTokens.radius(Radius.S)))
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(GitErrors.TOKEN_HELP_URL))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            .padding(vertical = CodecTokens.space(Space.XXS))
                    )

                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))
                    OutlinedTextField(
                        value = gitHubToken,
                        onValueChange = { gitHubToken = it },
                        label = { Text("Personal Access Token") },
                        singleLine = true,
                        visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { tokenVisible = !tokenVisible }) {
                                Text(if (tokenVisible) "HIDE" else "SHOW")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                    OutlinedTextField(
                        value = gitHubUser,
                        onValueChange = { gitHubUser = it },
                        label = { Text("GitHub username (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CodecTokens.space(Space.S))) {
                        OutlinedTextField(
                            value = gitAuthorName,
                            onValueChange = { gitAuthorName = it },
                            label = { Text("Commit name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = gitAuthorEmail,
                            onValueChange = { gitAuthorEmail = it },
                            label = { Text("Commit email") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (gitSavedMessage != null) {
                        Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
                        Text(
                            text = gitSavedMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(CodecTokens.space(Space.M)))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (gitHubToken.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        gitStore.clearCredentials()
                                        gitHubToken = ""
                                        gitHubUser = ""
                                        gitSavedMessage = "GitHub account disconnected"
                                    }
                                },
                                enabled = gitLoaded
                            ) {
                                Text("DISCONNECT")
                            }
                            Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    gitStore.save(gitHubToken, gitHubUser, gitAuthorName, gitAuthorEmail)
                                    gitSavedMessage = "GitHub credentials saved ✓"
                                    Toast.makeText(context, "GitHub credentials saved ✓", Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = gitLoaded
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(CodecTokens.icon(CodecTokens.Icon.ACTION)))
                            Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
                            Text("SAVE")
                        }
                    }
                }
            }

            }
            SettingsSection("Appearance") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            // APPEARANCE
            SettingsSectionHeader("Appearance")
            
            Text(
                text = "App Theme",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S))
            )
            // Phase 24.8 — "Auto (follow system)" is the first, default option.
            val appThemeOptions = listOf(AppThemeMode.SYSTEM, AppThemeMode.LIGHT, AppThemeMode.DARK)
            appThemeOptions.forEach { themeMode ->
                val label = when (themeMode) {
                    AppThemeMode.SYSTEM -> "Auto (follow system)"
                    AppThemeMode.LIGHT -> "Light"
                    AppThemeMode.DARK -> "Dark"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { scope.launch { themeManager.setAppTheme(themeMode) } }
                        .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.XS))
                ) {
                    RadioButton(
                        selected = currentAppTheme == themeMode,
                        onClick = { scope.launch { themeManager.setAppTheme(themeMode) } }
                    )
                    Text(
                        text = label,
                        modifier = Modifier.padding(start = CodecTokens.space(Space.S))
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(CodecTokens.space(Space.S)))
            SettingsDropdown(
                title = "Editor Theme",
                // Phase 29.1 — display names ("VS Code Dark+") instead of the
                // enum-name transform; Dark+ leads as the default.
                selectedOption = currentEditorTheme.displayName,
                options = EditorThemeType.values().map { it.displayName },
                onOptionSelected = { option ->
                    val theme = EditorThemeType.values().first { it.displayName == option }
                    scope.launch { themeManager.setEditorTheme(theme) }
                }
            )

            // Phase 38.2 audit — the Terminal Theme dropdown used to appear
            // HERE as well; one effect deserves one row, and the Terminal
            // section (with its live preview) owns it.

            // Phase 40.5 — the picker shows a swatch + a name instead of a raw
            // hex string, offers the app's own green, and only ever lists
            // accents that pass WCAG AA in BOTH themes (AppContrastTest
            // re-derives every choice; the accent itself is lightness-corrected
            // by AccentPalette.rolesFor, so the stored value is unchanged).
            SettingsDropdown(
                title = stringResource(com.codeci.ide.R.string.accent_color),
                selectedOption = AccentPalette.labelFor(accentColor),
                options = AccentPalette.choiceLabels,
                onOptionSelected = { label ->
                    AccentPalette.storageHexFor(label)?.let { hex ->
                        scope.launch { settingsManager.setAccentColor(hex) }
                    }
                },
                selectedSwatchArgb = AccentPalette.rgbOf(accentColor),
                optionSwatchArgb = { label -> AccentPalette.argbForLabel(label) }
            )

            // Phase 50.2 — the wallpaper opt-in sits next to the accent it
            // overrides: on Android 12+ the whole app follows the wallpaper
            // palette while this is on (IdentityPolicy.decide).
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                SettingsSwitch(
                    title = stringResource(com.codeci.ide.R.string.match_wallpaper),
                    checked = matchWallpaper,
                    onCheckedChange = { scope.launch { settingsManager.setMatchWallpaper(it) } }
                )
            }

            // Phase 51.4 — the app's own haptics, next to the look-and-feel
            // rows it belongs to. One switch, one key (`haptics`, default on),
            // one reader (`rememberCodecHaptics()` in ui/components/
            // CodecHaptics.kt), eight moments — and it is NOT the CodeC
            // keyboard's own row (`codec_keys_haptics`, CodeC Keys section,
            // Phase 47.2), which keeps working exactly as it did.
            SettingsSwitch(
                title = stringResource(com.codeci.ide.R.string.haptics_title),
                checked = haptics,
                onCheckedChange = { scope.launch { settingsManager.setHaptics(it) } }
            )

            Box(modifier = Modifier.padding(CodecTokens.space(Space.L))) {
                ThemePreview(editorTheme = currentEditorTheme, fontSize = fontSize)
            }

            }
            SettingsSection("Storage") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            // STORAGE
            SettingsSectionHeader(stringResource(com.codeci.ide.R.string.storage))
            
            var storageGranted by remember {
                mutableStateOf(ShellEnvironment.hasStoragePermission(context))
            }
            val storageLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { permissions ->
                val granted = permissions.values.any { it }
                storageGranted = ShellEnvironment.hasStoragePermission(context) || granted
                if (storageGranted) {
                    val home = ShellEnvironment.homeDir(context.filesDir)
                    ShellEnvironment.setupStorageDirectory(home)
                    Toast.makeText(context, context.getString(com.codeci.ide.R.string.storage_setup_complete), Toast.LENGTH_SHORT).show()
                }
            }

            SettingsItem(
                title = stringResource(com.codeci.ide.R.string.terminal_storage_title),
                subtitle = if (storageGranted) {
                    stringResource(com.codeci.ide.R.string.storage_permission_granted) + " — " +
                        stringResource(com.codeci.ide.R.string.terminal_storage_subtitle)
                } else {
                    stringResource(com.codeci.ide.R.string.storage_permission_needed)
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CodecTokens.space(Space.L)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    // Phase 93 — one implementation, shared with the terminal and the
                    // AI preflight. The old copy opened the all-files page itself and
                    // fell back to the legacy dialog, which Android 13+ can never
                    // grant (both are capped at API 32 now).
                    val facts = StorageAccessAndroid.read(context)
                    // `state != MISSING` is `granted` in the policy's own words; the
                    // spelling matters here because `SettingsSearchWiringTest` reads
                    // this file for a local named `granted` (the launcher's own
                    // callback) and a bare `.granted` below it reads as a use.
                    if (facts.state != StorageAccessState.MISSING) return@TextButton
                    val home = ShellEnvironment.homeDir(context.filesDir)
                    ShellEnvironment.setupStorageDirectory(home)
                    if (facts.allFilesApplies) {
                        StorageAccessAndroid.openAllFilesSettings(context)
                        return@TextButton
                    }
                    storageLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                }) {
                    Text(stringResource(com.codeci.ide.R.string.setup_storage_action))
                }
            }

            SettingsItem(
                title = stringResource(com.codeci.ide.R.string.projects_location),
                subtitle = context.getExternalFilesDir(null)?.absolutePath ?: "Internal Storage"
            )

            // Phase 39.1 — Temporary files row: size of CodeC/temp/runs +
            // a Clear that only touches idle run dirs (never the user's
            // project, never a live stamp). The number is why the user
            // tolerates the policy.
            val tempRoot = remember { File(context.filesDir, "CodeC/temp") }
            var tempMeasure by remember {
                mutableStateOf<TempMeasure>(TempGc.measure(tempRoot))
            }
            LaunchedEffect(Unit) {
                tempMeasure = withContext(Dispatchers.IO) {
                    TempGc.measure(tempRoot)
                }
            }
            SettingsItem(
                title = stringResource(com.codeci.ide.R.string.temporary_files_title),
                subtitle = stringResource(
                    com.codeci.ide.R.string.temporary_files_subtitle,
                    TempGc.formatMeasure(tempMeasure)
                )
            )
            SettingsAction(
                title = stringResource(com.codeci.ide.R.string.clear_temporary_files),
                actionText = stringResource(com.codeci.ide.R.string.clear),
                onClick = {
                    scope.launch {
                        val report = withContext(Dispatchers.IO) {
                            TempGc.clearIdle(
                                tempRoot,
                                busy = LiveRunStamps.snapshot(),
                            )
                        }
                        tempMeasure = withContext(Dispatchers.IO) {
                            TempGc.measure(tempRoot)
                        }
                        Toast.makeText(
                            context,
                            context.getString(
                                com.codeci.ide.R.string.temporary_files_cleared,
                                report.deleted,
                            ),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            )
            
            SettingsAction(
                title = stringResource(com.codeci.ide.R.string.clear_cache),
                actionText = stringResource(com.codeci.ide.R.string.clear),
                onClick = {
                    val cacheDir = File(context.cacheDir.absolutePath)
                    cacheDir.deleteRecursively()
                    Toast.makeText(context, context.getString(com.codeci.ide.R.string.cache_cleared), Toast.LENGTH_SHORT).show()
                }
            )

            }
            SettingsSection("About") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            // ABOUT
            SettingsSectionHeader("About")

            // Phase 38.1 — the About header carries the app mark
            // (@drawable/app_mark, the same ">_" drawing as the launcher
            // icon, self-contained so launcher and UI art can diverge).
            // Phase 33.3 — identity copy: CodeC is a multi-language IDE,
            // not C-only. Kept honest (C is the offline one).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.M))
            ) {
                Image(
                    painter = painterResource(com.codeci.ide.R.drawable.app_mark),
                    contentDescription = "CodeC",
                    modifier = Modifier.size(CodecTokens.space(Space.HUGE))
                )
                Spacer(modifier = Modifier.width(CodecTokens.space(Space.M)))
                Column {
                    Text(
                        text = "CodeC",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Write and run C, Python, JavaScript, and HTML on your phone. C works offline with no setup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // Phase 97 — the learning door the owner asked for (2026-10-08:
            // "add this somewhere the learning of the direct link of the
            // website"). The 19-chapter course already exists and is published;
            // this row is the app's way in. The subtitle states the one fact a
            // first-time reader needs: it opens in the browser and nothing about
            // them is sent — the same sentence DATA_AND_PRIVACY.md carries
            // (pinned by LearningLinksTest).
            SettingsLinkRow(
                // The label is written here rather than referenced because the
                // Settings catalog pins row labels as the screen's own text
                // (SettingsSearchPolicyTest); SetupFlowWiringTest pins this
                // literal equal to LearningLinks.LEARN_TITLE so the two copies
                // of the sentence cannot drift.
                title = "Learn to code — 19 short chapters",
                subtitle = com.codeci.ide.ui.setup.LearningLinks.LEARN_SUBTITLE,
                actionText = "OPEN",
                onClick = {
                    // Phase 37's own path (the app's one ACTION_VIEW block, no
                    // in-app browser): open, and if nothing on the device can
                    // take it, copy the address so the tap is never a dead end.
                    com.codeci.ide.ui.services.OpenInBrowser.openOrCopy(
                        context,
                        com.codeci.ide.ui.setup.LearningLinks.LEARN_URL,
                        "CodeC course link",
                        com.codeci.ide.ui.setup.LearningLinks.LEARN_URL,
                        "Could not open your browser — the link was copied",
                    )
                }
            )
            SettingsLinkRow(
                // Same rule as the course row above: literal here, pinned equal
                // to LearningLinks.FAQ_TITLE.
                title = "Common questions",
                subtitle = "Answers about compiling, storage and the AI",
                actionText = "OPEN",
                onClick = {
                    com.codeci.ide.ui.services.OpenInBrowser.openOrCopy(
                        context,
                        com.codeci.ide.ui.setup.LearningLinks.FAQ_URL,
                        "CodeC FAQ link",
                        com.codeci.ide.ui.setup.LearningLinks.FAQ_URL,
                        "Could not open your browser — the link was copied",
                    )
                }
            )
            // Replay the first-run introduction on the next launch without
            // interrupting the current Settings session.
            SettingsAction(
                title = "Replay the CodeC introduction",
                actionText = "REPLAY",
                onClick = {
                    scope.launch { settingsManager.setFirstLaunchComplete(false) }
                    Toast.makeText(context, "CodeC's introduction will show on the next launch", Toast.LENGTH_SHORT).show()
                }
            )
            var versionTaps by remember { mutableStateOf(0) }

            StreakLine.forAbout(
                StreakFacts(
                    streak = currentStreak,
                    runs = totalRuns,
                    files = totalFilesCreated,
                    // A missed day is not shown as a failure; it only keeps the
                    // optional hub sentence quiet.
                    streakBroken = lastRunDate != null && lastRunDate != StatsManager.today(),
                )
            )?.let { progressLine ->
                // Phase 52.3 — one quiet, non-modal place for progress. The
                // line disappears before the first run rather than displaying a
                // guilt-inducing zero.
                SettingsItem(
                    title = stringResource(com.codeci.ide.R.string.about_progress),
                    subtitle = progressLine,
                )
            }

            SettingsItem(
                title = "App Version",
                // BuildConfig.VERSION_NAME carries the CI run number
                // ("1.3.16 (340xxxx)") — the device round's crash reports
                // kept coming from a stale build; this answers "which apk
                // is installed" at a glance.
                subtitle = com.codeci.ide.BuildConfig.VERSION_NAME + " (Beta)",
                onClick = {
                    if (com.codeci.ide.BuildConfig.DEBUG && !devModeUnlocked) {
                        versionTaps++
                        if (versionTaps >= 7) {
                            scope.launch { settingsManager.setDevModeUnlocked(true) }
                            Toast.makeText(context, "Developer options unlocked!", Toast.LENGTH_SHORT).show()
                        } else if (versionTaps >= 4) {
                            Toast.makeText(context, "You are ${7 - versionTaps} steps away from being a developer.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
            SettingsItem(title = "GitHub", subtitle = "https://github.com/pabi277/CodeC")
            // Phase 42.3 §4 — the About card answers WHO made this build and
            // WHAT build it is: three releases-tester-identity rows, plain
            // data (no strings of mine to lie about in a fork either — a
            // build changes this file, its versionName, and its tag).
            SettingsItem(
                title = "Build date",
                subtitle = com.codeci.ide.BuildConfig.BUILD_DATE + " (UTC)"
            )
            SettingsItem(
                title = "Authors",
                subtitle = "pabi277 + contributors · tester builds for personal use"
            )
            // Phase 25.2 — LGPL-2.1 obligation checklist: sora-editor is used
            // as a binary Gradle dependency only (no source copied, no fork);
            // the attribution + license pointer live here.
            // Phase 29 — language-textmate (same LGPL-2.1 rule) + the MIT
            // VS Code grammars/themes shipped as unmodified asset copies.
            // Phase 30.1 — the MIT friendly-snippets packs, also shipped as
            // unmodified asset copies (assets/licenses/FRIENDLY_SNIPPETS_MIT).
            // Phase 31.1 — editor-lsp is a sibling sora module under the
            // same LGPL-2.1; the consumption pattern is identical to 25.2
            // (binary Gradle dependency, no source vendored).
            // Phase 39.2 — github/gitignore pattern names (CC0-1.0); we take
            // the names only, not the template files — see
            // assets/licenses/GITHUB_GITIGNORE_CC0.txt.
            SettingsItem(
                title = "Open-source licenses",
                subtitle = "sora-editor + language-textmate + editor-lsp © Rosemoe — LGPL-2.1 · TextMate grammars & themes — MIT (microsoft/vscode, TypeScript-TmLanguage, LuaLS) · snippet packs — MIT (rafamadriz/friendly-snippets) · file icons — MIT (jesseweed/seti-ui) · QR encoding — Apache-2.0 (zxing/zxing core) · ignore pattern names — CC0-1.0 (github/gitignore) · github.com/Rosemoe/sora-editor"
            )
            // Phase 42.3 §5 — the permission table, surfaced: one short row
            // per declared permission with its one-line reason. The "not a
            // dialog storm" part: they are plain info rows, and the whole
            // table's source-of-truth is docs/guides/DATA_AND_PRIVACY.md, pinned
            // to the manifest by ManifestPermissionsTest. The honest order
            // puts the all-files approval first — it is the one permission
            // where "CodeC cannot read your files" would be false.
            SettingsItem(
                title = "Privacy & permissions — all-files access (optional)",
                subtitle = "With your approval CodeC can open any project folder; decline it and it still works one folder at a time — MANAGE_EXTERNAL_STORAGE"
            )
            SettingsItem(
                title = "Legacy storage read/write (≤ Android 12L)",
                subtitle = "READ_EXTERNAL_STORAGE + WRITE_EXTERNAL_STORAGE, both capped at API 32 — on Android 13 and up the all-files access above is the only storage switch that exists"
            )
            SettingsItem(
                title = "Camera (optional)",
                subtitle = "A photo capture goes straight into a scratch file you attach — CAMERA; hardware optional, camera-less devices install fine"
            )
            SettingsItem(
                title = "Internet",
                subtitle = "Only what you start: git clone/fetch/push, package downloads, the checksum-verified updater — no telemetry anywhere"
            )
            SettingsItem(
                title = "Network & Wi-Fi state",
                subtitle = "ACCESS_NETWORK_STATE + ACCESS_WIFI_STATE — reachability checks and the LAN-address hint"
            )
            SettingsItem(
                title = "Run notification + foreground service",
                subtitle = "POST_NOTIFICATIONS + FOREGROUND_SERVICE(+dataSync) — why a notification exists while a compile/run lives; works denied"
            )
            SettingsItem(
                title = "Install packages",
                subtitle = "REQUEST_INSTALL_PACKAGES — only the two install paths you start: the userland bootstrap and the verified update"
            )
            SettingsItem(
                title = "Wake lock",
                subtitle = "WAKE_LOCK — a running terminal/compile must not die with the screen off"
            )
            SettingsItem(
                title = "Vibration",
                subtitle = "VIBRATE — terminal bell and key haptics; works denied"
            )
            SettingsItem(
                title = "Termux bridge (optional)",
                subtitle = "com.termux.permission.RUN_COMMAND — declared by Termux, used only when the bridge is on"
            )
            SettingsItem(
                title = "The full table",
                subtitle = "docs/guides/DATA_AND_PRIVACY.md in the repository — every permission, its reason, and the code that uses it; no SMS/contacts/location/phone permissions exist in this app"
            )
            // Phase 42.1 — the honest updater: app releases only (a
            // userland-* bootstrap can never be offered), version compared
            // numerically ("up to date" when same, a named refusal when
            // older), the abi-matched asset with universal fallback, and a
            // SHA-256 from the release notes required before any install —
            // no checksum means the browser, never an exception.
            SettingsAction(
                title = stringResource(com.codeci.ide.R.string.check_for_updates),
                actionText = "CHECK",
                onClick = {
                    scope.launch {
                        val updater = com.codeci.ide.ui.services.ApkUpdateManager(context)
                        val installedText =
                            com.codeci.ide.ui.services.UpdatePolicy.Version.parse(
                                com.codeci.ide.BuildConfig.VERSION_NAME
                            )?.text ?: com.codeci.ide.BuildConfig.VERSION_NAME
                        Toast.makeText(context, context.getString(com.codeci.ide.R.string.checking_update), Toast.LENGTH_SHORT).show()
                        when (val check = updater.checkForUpdate()) {
                            is com.codeci.ide.ui.services.UpdateCheck.Failed -> {
                                Toast.makeText(context, context.getString(com.codeci.ide.R.string.update_check_failed), Toast.LENGTH_LONG).show()
                                updater.openReleasesPage()
                            }
                            is com.codeci.ide.ui.services.UpdateCheck.NoAppReleases -> {
                                Toast.makeText(context, context.getString(com.codeci.ide.R.string.update_none), Toast.LENGTH_LONG).show()
                                updater.openReleasesPage()
                            }
                            is com.codeci.ide.ui.services.UpdateCheck.UpToDate -> {
                                Toast.makeText(
                                    context,
                                    context.getString(com.codeci.ide.R.string.update_up_to_date, installedText),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            is com.codeci.ide.ui.services.UpdateCheck.OlderVersion -> {
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        com.codeci.ide.R.string.update_older_refused,
                                        check.candidate ?: check.reason,
                                        installedText
                                    ),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            is com.codeci.ide.ui.services.UpdateCheck.UpdateAvailable -> {
                                val candidateText =
                                    com.codeci.ide.ui.services.UpdatePolicy.Version.parse(check.release.tag)?.text
                                        ?: check.release.tag
                                if (check.expectedSha256 == null) {
                                    Toast.makeText(context, context.getString(com.codeci.ide.R.string.update_no_checksum), Toast.LENGTH_LONG).show()
                                    updater.openReleasesPage()
                                    return@launch
                                }
                                val sizeText =
                                    if (check.asset.sizeBytes > 0) "%.1f MB".format(check.asset.sizeBytes / 1048576.0)
                                    else "the APK"
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        com.codeci.ide.R.string.update_found,
                                        candidateText,
                                        sizeText
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (!updater.canRequestPackageInstalls()) {
                                    Toast.makeText(context, context.getString(com.codeci.ide.R.string.allow_unknown_sources), Toast.LENGTH_LONG).show()
                                    context.startActivity(updater.installPermissionIntent())
                                    return@launch
                                }
                                // Phase 102 — consent before any download: the
                                // dialog names the version, the checksum contract
                                // and the expected Play Protect notice.
                                pendingUpdate = check
                            }
                        }
                    }
                }
            )
            // Phase 102 — the verified-update consent dialog. INSTALL runs the
            // old automatic path (download → size+SHA-256 gate) PLUS the new
            // signature gate: the APK must be signed by the pinned release key
            // or the running install's own key, else the browser, never an
            // install. NOT NOW dismisses; nothing is downloaded until consent.
            pendingUpdate?.let { update ->
                val updateText =
                    com.codeci.ide.ui.services.UpdatePolicy.Version.parse(update.release.tag)?.text
                        ?: update.release.tag
                AlertDialog(
                    onDismissRequest = { pendingUpdate = null },
                    title = { Text(stringResource(com.codeci.ide.R.string.update_confirm_title, updateText)) },
                    text = {
                        Column {
                            Text(stringResource(com.codeci.ide.R.string.update_confirm_body, updateText))
                            Spacer(Modifier.height(CodecTokens.space(Space.S)))
                            Text(stringResource(com.codeci.ide.R.string.update_play_protect_notice))
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            pendingUpdate = null
                            scope.launch {
                                val updater = com.codeci.ide.ui.services.ApkUpdateManager(context)
                                when (val result = updater.downloadVerified(update)) {
                                    is com.codeci.ide.ui.services.DownloadResult.Ready ->
                                        when (updater.signatureVerdict(result.file)) {
                                            com.codeci.ide.ui.services.ApkSignaturePolicy.Verdict.Unverifiable -> {
                                                Toast.makeText(context, context.getString(com.codeci.ide.R.string.update_sig_unreadable), Toast.LENGTH_LONG).show()
                                                updater.openReleasesPage()
                                            }
                                            is com.codeci.ide.ui.services.ApkSignaturePolicy.Verdict.WrongKey -> {
                                                Toast.makeText(context, context.getString(com.codeci.ide.R.string.update_sig_bad), Toast.LENGTH_LONG).show()
                                                updater.openReleasesPage()
                                            }
                                            else -> updater.installApk(result.file)
                                        }
                                    is com.codeci.ide.ui.services.DownloadResult.BrowserOnly -> {
                                        Toast.makeText(context, context.getString(com.codeci.ide.R.string.update_no_checksum), Toast.LENGTH_LONG).show()
                                        updater.openReleasesPage()
                                    }
                                    is com.codeci.ide.ui.services.DownloadResult.Failed -> {
                                        Toast.makeText(
                                            context,
                                            context.getString(com.codeci.ide.R.string.update_download_failed, result.reason),
                                            Toast.LENGTH_LONG
                                        ).show()
                                        updater.openReleasesPage()
                                    }
                                }
                            }
                        }) { Text(stringResource(com.codeci.ide.R.string.update_install)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingUpdate = null }) {
                            Text(stringResource(com.codeci.ide.R.string.update_not_now))
                        }
                    }
                )
            }
            // Phase 38.2 audit — the bare "Licenses" row that used to sit
            // here duplicated the "Open-source licenses" row above it and
            // controlled nothing; deleted.

            }
            SettingsSection("Feedback & Support") {
            Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))

            // FEEDBACK & SUPPORT (Phase 41) — right after About so "what
            // build is this" and "who do I tell" sit together. The follow-up
            // round moved the content to its own screen (owner request:
            // "can it be a separate page?") reachable from Settings and from
            // the exit survey; this row is the door. The screen owns the
            // report builder's pure decisions (FeedbackDraft), the
            // WhatsApp-first channels with copy/email/GitHub fallbacks, the
            // owner's reply-to fields, the exit-prompt switch, and the
            // honest three-line disclosure. Nothing is ever sent by the app
            // itself.
            SettingsSectionHeader("Feedback & Support")
            SettingsAction(
                title = "Send feedback, rate, or report a bug",
                actionText = "OPEN",
                onClick = { onNavigateToFeedback(false) }
            )
            // Phase 49.2 — the exit prompt's SECOND DOOR (PART_49_2): the
            // same dialog the back press at a root tab shows, on demand.
            // Cause C is not fixable in code — a gesture-nav home swipe
            // sends no back event — so the honest promise is "the prompt
            // appears on every BACK press at the root" and this row is the
            // compensation: a tester who never sees it can still open it.
            // No new dialog, no new copy — the host shows the one dialog.
            SettingsAction(
                title = "Tell us before you go",
                actionText = "SHOW",
                onClick = { onShowExitPrompt() }
            )
            // Phase 42.3 §2 — the same [Send a report] the crash overlay
            // offers, reachable from Settings any time a crash record
            // exists: opens 41.2's screen with both attachments pre-ticked.
            // Nothing is ever sent by the app itself.
            var lastCrashPresent by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                lastCrashPresent = withContext(Dispatchers.IO) {
                    com.codeci.ide.ui.crash.CrashLog.newestRecord(context.filesDir) != null
                }
            }
            if (lastCrashPresent) {
                SettingsAction(
                    title = stringResource(com.codeci.ide.R.string.report_last_crash),
                    actionText = "OPEN",
                    onClick = { onNavigateToFeedback(true) }
                )
            }

            }
            SettingsSection("Developer Options") {
            if (com.codeci.ide.BuildConfig.DEBUG && devModeUnlocked) {
                Divider(modifier = Modifier.padding(vertical = CodecTokens.space(Space.S)))
                SettingsSectionHeader("Developer Options")

                SettingsSwitch(
                    title = "Show File Paths",
                    checked = showFilePaths,
                    onCheckedChange = { scope.launch { settingsManager.setShowFilePaths(it) } }
                )

                SettingsAction(
                    title = "Export App Logs",
                    actionText = "EXPORT",
                    onClick = {
                        val logs = com.codeci.ide.ui.utils.AppLogger.getLogsString()
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, logs)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, "Share Logs"))
                    }
                )

                SettingsAction(
                    title = "View App Logs",
                    actionText = "VIEW",
                    onClick = onNavigateToLogs
                )

                SettingsAction(
                    title = "Clear ALL Data",
                    actionText = "CLEAR",
                    onClick = {
                        val fileManager = com.codeci.ide.ui.utils.FileManager(context)
                        fileManager.listFiles().forEach { fileManager.deleteFile(it.name) }
                        Toast.makeText(context, "All files deleted", Toast.LENGTH_SHORT).show()
                    }
                )

                SettingsAction(
                    title = "Test Compiler Service",
                    actionText = "TEST",
                    onClick = {
                        scope.launch {
                            val compiler = com.codeci.ide.ui.services.CompilerService(context)
                            val res = compiler.compile(
                                "int main() { return 0; }",
                                com.codeci.ide.ui.services.CompilerSettings("c11", warnings = true, optimization = 0)
                            )
                            Toast.makeText(context, "Compile success: ${res.success}", Toast.LENGTH_SHORT).show()
                        }
                    }
                )

                SettingsAction(
                    title = "Simulate Module Download",
                    actionText = "SIMULATE",
                    onClick = {
                        scope.launch {
                            com.codeci.ide.ui.utils.AppLogger.i("Developer", "Started module download simulation")
                            Toast.makeText(context, "Module downloading...", Toast.LENGTH_SHORT).show()
                            kotlinx.coroutines.delay(2000)
                            com.codeci.ide.ui.utils.AppLogger.i("Developer", "Module download simulation complete")
                            Toast.makeText(context, "Module download complete!", Toast.LENGTH_SHORT).show()
                        }
                    }
                )

                SettingsAction(
                    title = "Force Crash",
                    actionText = "CRASH",
                    onClick = {
                        throw RuntimeException("Forced crash from Developer Options")
                    }
                )
            }
            }

            // Phase 62 — nothing matched: say so, rather than leaving bare separators.
            if (SettingsSearch.isEmptyResult(settingsQuery)) {
                SettingsNoMatch(settingsQuery)
            }

            Spacer(modifier = Modifier.height(CodecTokens.space(Space.HUGE)))
        }
        }
    }
}

/**
 * Phase 62 — one screen's view state, handed down instead of threaded through seventy-eight
 * call sites.
 *
 * This is the first CompositionLocal in the codebase, and deliberately the only one: one screen,
 * no other reader, and the alternative was a view-state parameter on twelve headers and
 * sixty-six control rows. `SettingsSearchWiringTest` pins the wiring end to end, and the default
 * below ("no query, nothing folded, folding does nothing") is only ever seen by a preview.
 */
private val LocalSettingsView = compositionLocalOf { SettingsViewState() }

/**
 * Phase 62 — one section, filtered or folded as a unit: its header, its rows, and whatever
 * bespoke block it owns (the theme previews, the terminal preview, the GitHub card). A query the
 * section does not answer hides all of it, so a filtered screen never leaves a preview floating
 * with no header above it.
 */
@Composable
fun SettingsSection(title: String, content: @Composable () -> Unit) {
    if (!SettingsSearch.sectionVisible(LocalSettingsView.current.query, title)) return
    content()
}

/**
 * Phase 62 — the screen's search bar (the owner's spec: a Settings search that finds a specific
 * configuration without scrolling 1,600 lines). The same shape as the app's other search bars: a
 * leading lens, and a cross that appears only once there is something to clear.
 */
@Composable
fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S)),
        placeholder = { Text(stringResource(com.codeci.ide.R.string.settings_search_hint)) },
        leadingIcon = {
            Icon(Icons.Default.Search, contentDescription = stringResource(com.codeci.ide.R.string.search))
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(com.codeci.ide.R.string.settings_search_clear)
                    )
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(CodecTokens.radius(Radius.M))
    )
}

/**
 * Phase 62 — the honest empty state. The one thing a search must never do is show nothing and
 * say nothing.
 */
@Composable
private fun SettingsNoMatch(query: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CodecTokens.space(Space.XXL), vertical = CodecTokens.space(Space.HUGE)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.Search,
            contentDescription = null,
            modifier = Modifier.size(CodecTokens.space(Space.HUGE)),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(CodecTokens.space(Space.M)))
        Text(
            text = stringResource(com.codeci.ide.R.string.settings_no_match, query),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** Phase 62 — one row's two questions, answered from the catalog and never from the call site. */
@Composable
private fun settingsRowVisible(title: String): Boolean {
    val view = LocalSettingsView.current
    return SettingsSearch.rowVisible(view.query, title, view.folded)
}

/**
 * Phase 62.2/74.1 — every visible Settings group can fold, including bespoke form groups. A
 * row-count badge appears only where the catalog has indexed rows; the fold affordance itself
 * remains available for the GitHub Account, Package Repository & Trust, and Terminal Extra-Keys
 * & Shortcuts groups too.
 */
@Composable
fun SettingsSectionHeader(title: String) {
    val view = LocalSettingsView.current
    val foldable = SettingsCatalog.isFoldableSection(title)
    val folded = foldable && !SettingsDisclosure.expanded(title, view.folded)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (foldable) Modifier.clickable { view.onToggleSection(title) } else Modifier)
            .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.L)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        // The count is what a folded header must not keep to itself; while the user is filtering
        // it says how many rows answered — the same number the policy counted.
        if ((folded || SettingsSearch.isActive(view.query)) &&
            SettingsSearch.sectionMatchCount(view.query, title) > 0
        ) {
            Text(
                text = SettingsSearch.sectionMatchCount(view.query, title).toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
        }
        if (foldable) {
            Icon(
                imageVector = if (folded) Icons.Default.KeyboardArrowRight else Icons.Default.ExpandMore,
                contentDescription = stringResource(
                    if (folded) com.codeci.ide.R.string.settings_section_expand
                    else com.codeci.ide.R.string.settings_section_collapse
                ),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun SettingsSwitch(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    if (!settingsRowVisible(title)) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.M)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun SettingsSlider(title: String, value: Float, valueRange: ClosedFloatingPointRange<Float>, steps: Int, onValueChange: (Float) -> Unit, valueLabel: String) {
    if (!settingsRowVisible(title)) return
    Column(modifier = Modifier.padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S))) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(text = valueLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDropdown(
    title: String,
    selectedOption: String,
    options: List<String>,
    onOptionSelected: (String) -> Unit,
    /** Phase 40.5 — optional colour swatch before the selected value (ARGB). */
    selectedSwatchArgb: Int? = null,
    /** Phase 40.5 — optional per-option colour swatch, keyed by option label. */
    optionSwatchArgb: ((String) -> Int?)? = null,
) {
    if (!settingsRowVisible(title)) return
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded },
            modifier = Modifier.weight(1f)
        ) {
            OutlinedTextField(
                value = selectedOption,
                onValueChange = {},
                readOnly = true,
                leadingIcon = selectedSwatchArgb?.let { argb ->
                    { SwatchDot(argb) }
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
            )

            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    val swatch = optionSwatchArgb?.invoke(option)
                    DropdownMenuItem(
                        text = {
                            if (swatch == null) {
                                Text(option)
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SwatchDot(swatch)
                                    Spacer(Modifier.width(CodecTokens.space(Space.M)))
                                    Text(option)
                                }
                            }
                        },
                        onClick = {
                            onOptionSelected(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

/** The colour dot the picker shows; the theme supplies the readable primary. */
@Composable
private fun SwatchDot(argb: Int) {
    Box(
        modifier = Modifier
            .size(CodecTokens.space(Space.L))
            .clip(CircleShape)
            .background(Color(argb))
    )
}

@Composable
fun SettingsItem(title: String, subtitle: String, onClick: (() -> Unit)? = null) {
    if (!settingsRowVisible(title)) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.M))
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Phase 97 — a Settings row that opens an address: a title, the one-line
 * promise, and the action word. [SettingsItem] carries no action and
 * [SettingsAction] carries no subtitle; the learning doors the owner asked for
 * (2026-10-08) need both, so this is the third shape - same paddings, same
 * two-line hierarchy, same visibility rule as its siblings.
 */
@Composable
fun SettingsLinkRow(title: String, subtitle: String, actionText: String, onClick: () -> Unit) {
    if (!settingsRowVisible(title)) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.M)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(CodecTokens.space(Space.S)))
        Text(
            text = actionText,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun SettingsAction(title: String, actionText: String, onClick: () -> Unit) {
    if (!settingsRowVisible(title)) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CodecTokens.space(Space.L), vertical = CodecTokens.space(Space.S)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = onClick) {
            Text(actionText)
        }
    }
}

private data class TccUiState(val abi: String?, val available: Boolean)

private fun loadTccUiState(context: Context): TccUiState {
    val abi = EmbeddedCompiler.abiDir()
    val available = if (abi != null) EmbeddedCompiler.ensureExtracted(context) else false
    return TccUiState(abi, available)
}

private fun buildTccStatusText(state: TccUiState): String = when {
    state.abi == null ->
        "No built-in compiler for this device's CPU (${DeviceDiagnostics.abiSummary()}). " +
            "CodeC will use the Clang module from Packages automatically — or, if the " +
            "built-in compiler cannot run on your device, a compatible terminal app's " +
            "compiler (the error message in the Output Panel explains how)."
    state.available ->
        "Ready ✓ — a full C compiler inside the APK (${state.abi}). Offline, instant, no " +
            "downloads needed for everyday C code."
    else ->
        "Present but could not start. Reinstall the app, or install clang from Packages."
}

@Composable
fun ThemePreview(editorTheme: EditorThemeType, fontSize: Float) {
    val colors = getEditorTheme(editorTheme)
    
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CodecTokens.radius(Radius.S)))
            .background(colors.background)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(CodecTokens.radius(Radius.S)))
            .padding(CodecTokens.space(Space.L))
    ) {
        val previewText = buildAnnotatedString {
            withStyle(SpanStyle(color = colors.keyword)) { append("int ") }
            withStyle(SpanStyle(color = colors.function)) { append("main") }
            withStyle(SpanStyle(color = colors.operator)) { append("() {\n") }
            
            append("    ")
            withStyle(SpanStyle(color = colors.comment)) { append("// Print a message\n") }
            
            append("    ")
            withStyle(SpanStyle(color = colors.function)) { append("printf") }
            withStyle(SpanStyle(color = colors.operator)) { append("(") }
            withStyle(SpanStyle(color = colors.string)) { append("\"Hello, %d!\\n\"") }
            withStyle(SpanStyle(color = colors.operator)) { append(", ") }
            withStyle(SpanStyle(color = colors.number)) { append("2026") }
            withStyle(SpanStyle(color = colors.operator)) { append(");\n") }
            
            append("    ")
            withStyle(SpanStyle(color = colors.keyword)) { append("return ") }
            withStyle(SpanStyle(color = colors.number)) { append("0") }
            withStyle(SpanStyle(color = colors.operator)) { append(";\n}") }
        }
        
        Text(
            text = previewText,
            fontFamily = CodecType.codeFamily,
            color = colors.text,
            fontSize = fontSize.sp
        )
    }
}

@Composable
fun TerminalThemePreview(terminalTheme: TerminalThemeType, fontFamily: String, fontSize: Float) {
    val colors = getTerminalTheme(terminalTheme)
    val font = when (fontFamily) {
        "JetBrains Mono" -> FontFamily(
            androidx.compose.ui.text.font.Font(com.codeci.ide.R.font.jetbrainsmono_medium)
        )
        "Courier" -> FontFamily.Monospace
        "Sans Serif" -> FontFamily.SansSerif
        "Serif" -> FontFamily.Serif
        else -> FontFamily.Monospace
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CodecTokens.radius(Radius.S)))
            .background(colors.background)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(CodecTokens.radius(Radius.S)))
            .padding(CodecTokens.space(Space.L))
    ) {
        val previewText = buildAnnotatedString {
            withStyle(SpanStyle(color = Color(0xFF50FA7B))) { append("codec@user") }
            withStyle(SpanStyle(color = colors.foreground)) { append(":") }
            withStyle(SpanStyle(color = Color(0xFF8BE9FD))) { append("~") }
            withStyle(SpanStyle(color = colors.foreground)) { append("$ cc -o hello hello.c\n") }
            withStyle(SpanStyle(color = Color(0xFF50FA7B))) { append("codec@user") }
            withStyle(SpanStyle(color = colors.foreground)) { append(":") }
            withStyle(SpanStyle(color = Color(0xFF8BE9FD))) { append("~") }
            withStyle(SpanStyle(color = colors.foreground)) { append("$ ./hello\n") }
            withStyle(SpanStyle(color = colors.foreground)) { append("Hello from CodeC terminal! ") }
            withStyle(SpanStyle(color = colors.cursor)) { append("█") }
        }

        Text(
            text = previewText,
            fontFamily = font,
            color = colors.foreground,
            fontSize = fontSize.sp
        )
    }
}
