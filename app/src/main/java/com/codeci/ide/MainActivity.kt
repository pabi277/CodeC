package com.codeci.ide

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.core.content.IntentCompat
import com.codeci.ide.ui.navigation.BackAction
import com.codeci.ide.ui.navigation.BackRouter
import com.codeci.ide.ui.navigation.BackState
import com.codeci.ide.ui.navigation.Screen
import com.codeci.ide.ui.projects.EditorLaunchState
import com.codeci.ide.ui.projects.IncomingImportBridge
import com.codeci.ide.ui.projects.ProjectManager
import com.codeci.ide.ui.projects.GameArenaSample
import com.codeci.ide.ui.projects.ProjectPathUtils
import com.codeci.ide.ui.projects.StorageAccessAndroid
import com.codeci.ide.ui.screens.EditorScreen
import com.codeci.ide.ui.screens.FIRST_RUN_LOGO_DURATION_MS
import com.codeci.ide.ui.screens.FirstRunIntroScreen
import com.codeci.ide.ui.screens.FeedbackScreen
import com.codeci.ide.ui.screens.FileManagerScreen
import com.codeci.ide.ui.screens.GuiDisplayScreen
import com.codeci.ide.ui.screens.LogsScreen
import com.codeci.ide.ui.screens.ModulesScreen
import com.codeci.ide.ui.screens.SettingsScreen
import com.codeci.ide.ui.screens.TemplatesScreen
import com.codeci.ide.ui.screens.TerminalScreen
import com.codeci.ide.ui.screens.WebPreviewScreen
import com.codeci.ide.ui.editor.EditorChromeState
import com.codeci.ide.ui.editor.EditorJump
import com.codeci.ide.ui.editor.NavBarPolicy
import com.codeci.ide.ui.editor.lsp.LspManager
import com.codeci.ide.ui.editor.lsp.StdioLspProviderFactory
import com.codeci.ide.ui.editor.lsp.SystemBinaryProbe
import com.codeci.ide.ui.editor.sora.ActiveLspManager
import com.codeci.ide.ui.settings.SettingsManager
import com.codeci.ide.ui.services.LiveRunStamps
import com.codeci.ide.ui.services.OpenInBrowser
import com.codeci.ide.ui.services.TempGc
import com.codeci.ide.ui.support.ExitFeedbackDialog
import com.codeci.ide.ui.support.ExitSurvey
import com.codeci.ide.ui.stats.StatsManager
import com.codeci.ide.ui.terminal.CodecApiBridge
import com.codeci.ide.ui.terminal.CodecApiProtocol
import com.codeci.ide.ui.terminal.ShellEnvironment
import com.codeci.ide.ui.theme.AppThemeMode
import com.codeci.ide.ui.theme.MyApplicationTheme
import com.codeci.ide.ui.theme.AccentPalette
import com.codeci.ide.ui.theme.ThemeManager
import com.codeci.ide.ui.theme.CodecMotion
import com.codeci.ide.ui.theme.IdentityInput
import com.codeci.ide.ui.theme.IdentityPolicy
import com.codeci.ide.ui.theme.rememberMotionSpecs
import com.codeci.ide.ui.utils.AppLogger
import com.codeci.ide.ui.utils.FileNameUtils
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.codeci.ide.ui.viewmodels.GuiRunState
import com.codeci.ide.ui.viewmodels.GuiRunViewModel
import com.codeci.ide.ui.viewmodels.TerminalViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var storagePermissionLauncher: ActivityResultLauncher<Array<String>>? = null
    private var notificationPermissionLauncher: ActivityResultLauncher<String>? = null
    private var cameraPermissionLauncher: ActivityResultLauncher<String>? = null
    private var cameraCaptureLauncher: ActivityResultLauncher<Uri>? = null

    /** CodeCApi notify request parked while the Android 13+ dialog is up. */
    private var pendingNotificationRequest: CodecApiProtocol.Request? = null
    private var pendingNotificationApiDir: File? = null

    /** CodeCApi camera.capture request parked while permission + photo run. */
    private var pendingCameraRequest: CodecApiProtocol.Request? = null
    private var pendingCameraApiDir: File? = null
    private var pendingCameraTarget: File? = null

    /**
     * Phase 25.2 device-round instrumentation: the sandbox has no JVM/device,
     * so a field crash is invisible to the agent, and the owner's device is
     * NOT rooted (Android 11+ hides Android/data from file managers). Append
     * every uncaught exception to filesDir/crash-log.txt — read back and
     * shown IN-APP by `CrashReportOverlay` on the next launch — then let the
     * system handler run (dialog etc). Plain java.io — no CodeC internals.
     */
    private fun installCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val file = java.io.File(filesDir, "crash-log.txt")
                file.appendText(
                    buildString {
                        append("\n==== ")
                        append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                            .format(java.util.Date()))
                        append("  thread=")
                        append(thread.name)
                        append(" ====\n")
                        // 2026-09-06 (Phase 29 device round): HEADER-FIRST,
                        // FRAME-CAPPED records. The diagnosis is the exception
                        // line + the FIRST frames (origin + app/sora code); the
                        // trailing Compose/ViewRootImpl/Looper frames are
                        // identical in every crash and previously pushed the
                        // header out of CrashReportOverlay's display window —
                        // three reports arrived tail-only and undiagnosable.
                        appendThrowable(this, throwable, frameCap = 80)
                        var cause = throwable.cause
                        var depth = 0
                        while (cause != null && depth < 5) {
                            append("Caused by: ")
                            appendThrowable(this, cause, frameCap = 8)
                            cause = cause.cause
                            depth++
                        }
                    }
                )
                // Bound the file: keep the newest records only.
                if (file.length() > 60_000) {
                    val text = file.readText()
                    val cut = text.indexOf("\n==== ", text.length - 45_000)
                    if (cut >= 0) file.writeText(text.substring(cut + 1))
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Exception line first (the diagnosis), then the first [frameCap] frames. */
    private fun appendThrowable(sb: StringBuilder, t: Throwable, frameCap: Int) {
        sb.append(t.toString()).append('\n')
        val frames = t.stackTrace
        for (i in 0 until minOf(frames.size, frameCap)) {
            sb.append("\tat ").append(frames[i]).append('\n')
        }
        if (frames.size > frameCap) {
            sb.append("\t… ").append(frames.size - frameCap)
                .append(" more frames (Compose/ViewRootImpl tail omitted)\n")
        }
        for (suppressed in t.suppressed.take(3)) {
            sb.append("Suppressed: ").append(suppressed.toString()).append('\n')
            suppressed.stackTrace.take(4).forEach { sb.append("\tat ").append(it).append('\n') }
        }
    }

    /**
     * Phase 42.3 — the crash-loop ledger state for THIS launch, decided
     * synchronously as the first work of the process (before ANY init
     * whose crash should count as a startup crash). Two counters in a
     * SharedPreferences — no daemon, no service, no DataStore coroutine.
     */
    private var startupPlan: com.codeci.ide.ui.crash.StartupLedger.Plan =
        com.codeci.ide.ui.crash.StartupLedger.Plan.NORMAL
    private var startupLedger: com.codeci.ide.ui.crash.StartupLedger? = null
    /** Monotonic process/activity start used only for the first-paint log. */
    private val launchStartedAtMs = SystemClock.elapsedRealtime()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Phase 51.1 — the cold start is CodeC, not black. Installed before
        // anything else (the documented usage: before setContentView; the
        // library immediately swaps the window to the style's
        // `postSplashScreenTheme`, i.e. Theme.MyApplication), and dismissed by
        // the PURE LaunchReadiness policy, never by a timer:
        //   * `safeMode` and a crashed previous start release it at once — a
        //     logo must never cover the crash door (MainActivity's overlay);
        //   * otherwise it leaves as soon as the theme decision and the first
        //     route are known, which is what keeps the one-frame
        //     `return` branches below (first-launch flag still reading) from
        //     flashing an empty UI.
        // Nothing else in this method moves: the ordering below is Phase 44's
        // (TerminalViewModel is built for the whole activity, the GC and the
        // setup-recovery threads are fire-and-forget) and the splash covers
        // the window, never the work.
        val launchGate = com.codeci.ide.ui.crash.LaunchGate(
            com.codeci.ide.ui.crash.LaunchFacts(
                safeMode = com.codeci.ide.ui.crash.SafeMode.active,
                // The crash fact needs the ledger, read a few lines below.
                crashOverlay = false,
            )
        )
        installSplashScreen().setKeepOnScreenCondition { launchGate.keepSplash() }
        super.onCreate(savedInstanceState)
        runCatching {
            val prefs = getSharedPreferences("codec-startup", MODE_PRIVATE)
            val store = object : com.codeci.ide.ui.crash.StartupLedger.Store {
                override fun readStarting(): Boolean = prefs.getBoolean("starting", false)
                override fun readCount(): Int = prefs.getInt("count", 0)
                override fun write(starting: Boolean, count: Int) {
                    // commit (not apply): the marker must be durable BEFORE
                    // any later code can crash this start, or the crash
                    // would never be counted.
                    prefs.edit().putBoolean("starting", starting).putInt("count", count).commit()
                }
            }
            val ledger = com.codeci.ide.ui.crash.StartupLedger(store)
            startupLedger = ledger
            startupPlan = ledger.noteLaunch()
            // Phase 51.1 — a start that follows a crash may open the
            // CrashReportOverlay (Phase 41.2); the splash releases the window
            // at once so a logo can never sit on top of that door.
            launchGate.overlayShown(
                startupPlan != com.codeci.ide.ui.crash.StartupLedger.Plan.NORMAL
            )
        }
        installCrashLog()
        enableEdgeToEdge()
        // Phase 39.1 — bound CodeC/temp/runs on every cold start. Never
        // touches a stamp that is currently running (LiveRunStamps) and
        // never walks outside runs/. Failures are counted, never thrown.
        try {
            val gcThread = Thread {
                try {
                    val tempRoot = java.io.File(filesDir, "CodeC/temp")
                    TempGc.sweep(tempRoot, busy = LiveRunStamps.snapshot())
                } catch (_: Throwable) {
                    // GC must never crash the app.
                }
            }
            gcThread.isDaemon = true
            gcThread.name = "codec-temp-gc"
            gcThread.start()
        } catch (_: Throwable) {
            // ignore
        }

        // Phase 44.2 — repair a userland install that a process kill
        // interrupted, and sweep its orphans. `UserlandInstaller.swapPrefix`
        // needs two renames (`usr` → `usr.old-<ts>`, staging → `usr`); a kill
        // between them used to leave NO `usr` at all plus an orphan nobody ever
        // cleaned, and the next launch answered "offline — using built-in cc"
        // (which reads like success) while `pkg` was gone. Same daemon-thread
        // shape as the TempGc sweep above: never delays the first frame, never
        // throws, and the installer waits for it (SetupRecoveryGate) so the two
        // never write the same directories at once.
        try {
            val setupThread = Thread {
                try {
                    val report = com.codeci.ide.ui.terminal.SetupRecovery.recover(
                        filesDir = filesDir,
                        prefixDir = ShellEnvironment.prefixDir(filesDir),
                        ledger = com.codeci.ide.ui.terminal.SetupLedgerPrefs.ledger(this),
                        log = { msg -> AppLogger.i("SetupRecovery", msg) }
                    )
                    // One honest line when CodeC had to put a previous userland
                    // back; the live setup bar covers everything else.
                    if (report.restored != null) {
                        com.codeci.ide.ui.terminal.SetupNoticeBridge.post(report.message)
                    }
                } catch (_: Throwable) {
                    // A repair must never be the reason the app does not start.
                    com.codeci.ide.ui.terminal.SetupRecoveryGate.finished()
                }
            }
            setupThread.isDaemon = true
            setupThread.name = "codec-setup-recovery"
            setupThread.start()
        } catch (_: Throwable) {
            com.codeci.ide.ui.terminal.SetupRecoveryGate.finished()
        }


        // Phase 29.1 — preload the TextMate grammar sets (VS Code grammars)
        // on a background thread while the user is still navigating to the
        // editor, so the first file open finds them already parsed. Purely a
        // latency optimization: any language not yet warm loads itself on
        // first open (SoraEditorHost's language effect).
        lifecycleScope.launch(Dispatchers.Default) {
            com.codeci.ide.ui.editor.sora.TextMateSupport.warmUp(applicationContext)
            // Phase 30.1 — parse the vendored snippet packs (MIT
            // friendly-snippets) in the same background hop: a few ms per
            // language, and the first completion after opening a file is then
            // a cache hit. Purely a latency optimization — SnippetLibrary
            // loads any language on demand, and the engine falls back to its
            // own tables if an asset ever fails to read.
            com.codeci.ide.ui.editor.snippets.SnippetLibrary.warmUp(applicationContext)
        }

        storagePermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->
            val anyGranted = permissions.values.any { it }
            if (anyGranted) {
                val home = ShellEnvironment.homeDir(filesDir)
                ShellEnvironment.setupStorageDirectory(home)
                Toast.makeText(this, getString(R.string.storage_setup_complete), Toast.LENGTH_SHORT).show()
            }
        }

        // CodeC targets SDK 28 on purpose (W^X exec-of-app-data), so on
        // Android 13+ POST_NOTIFICATIONS must be requested at runtime; the
        // bridge parks the CodeCApi request and emits it here.
        notificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            completeNotificationPermission(granted)
        }

        // Phase 18 — camera.capture (runtime CAMERA). The bridge parks the
        // CodeCApi request; the permission launcher answers the dialog, and
        // the TakePicture contract drives the actual photo (via FileProvider).
        cameraPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            completeCameraPermission(granted)
        }
        cameraCaptureLauncher = registerForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { success ->
            completeCameraCapture(success)
        }

        handleStoragePermissionIntent(intent)
        // Only a real start: when Android recreates the activity, or it is opened
        // from Recents, this is the OLD intent and would import the ZIP again.
        val fromRecents = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) handleIncomingIntent(intent)

        setContent {
            val context = LocalContext.current
            val themeManager = remember { ThemeManager(context) }
            val settingsManager = remember { SettingsManager(context) }
            // Phase 42.3 — safe mode: the persisted visual inputs are the
            // ones a startup crash could come from (a garbage accent string
            // reaching AccentPalette's parser), so while the session flag
            // is set they resolve to their DEFAULTS. Session-only: nothing
            // is written back or deleted (SafeMode.resolve is the pinned law).
            val safeModeActive = com.codeci.ide.ui.crash.SafeMode.active
            val appTheme by (
                if (safeModeActive) kotlinx.coroutines.flow.flowOf(AppThemeMode.SYSTEM)
                else themeManager.appThemeFlow
                ).collectAsState(initial = AppThemeMode.SYSTEM)
            val accentColor by (
                if (safeModeActive) kotlinx.coroutines.flow.flowOf(AccentPalette.DEFAULT_STORAGE_HEX)
                else settingsManager.accentColorFlow
                ).collectAsState(initial = AccentPalette.DEFAULT_STORAGE_HEX)
            // Phase 50.2 — the brand decision inputs: the raw stored accent
            // (null-aware, so "never chose" is sayable) plus the wallpaper
            // preference. Safe mode resolves both to their defaults, exactly
            // like the accent above.
            val storedAccent by (
                if (safeModeActive) kotlinx.coroutines.flow.flowOf(null)
                else settingsManager.storedAccentFlow
                ).collectAsState(initial = null)
            val matchWallpaper by (
                if (safeModeActive) kotlinx.coroutines.flow.flowOf(false)
                else settingsManager.matchWallpaperFlow
                ).collectAsState(initial = false)

            val isDarkTheme = ThemeManager.effectiveDark(appTheme, isSystemInDarkTheme())
            val brandMode = IdentityPolicy.decide(
                IdentityInput(
                    storedAccentHex = storedAccent,
                    dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                    darkTheme = isDarkTheme
                ),
                prefersWallpaper = matchWallpaper
            )

            MyApplicationTheme(darkTheme = isDarkTheme, accentHex = accentColor, brandMode = brandMode) {
                // Phase 51.1 — the theme decision is made: this composition
                // resolved it from the stored inputs (or their safe-mode
                // defaults) and is about to draw. One of the two facts the
                // splash waits for.
                androidx.compose.runtime.SideEffect { launchGate.themeResolved() }
                MainApp(
                    launchGate = launchGate,
                    onStartupFinished = {
                        // Phase 42.3 — the main screen was drawn: this start
                        // succeeded, so the loop counter and the marker clear.
                        startupLedger?.noteStartupFinished()
                    },
                    onFirstFrame = { route ->
                        // Phase 52.2 — one honest device-readable first-paint
                        // sample. Continuous frame instrumentation belongs in
                        // :bench, not in the shipping APK.
                        AppLogger.i(
                            "Launch",
                            "firstFrameMs=${(SystemClock.elapsedRealtime() - launchStartedAtMs).coerceAtLeast(0L)} route=$route"
                        )
                    },
                    firstRunLaunchStartedAtMs = launchStartedAtMs,
                )
                // Phase 25.2 device-round instrumentation: if the previous
                // run crashed, surface the report in-app (no root / file
                // manager needed) before anything else.
                // Phase 42.3 — when TWO consecutive starts died, the same
                // overlay gains the loop sentence, the safe-mode door, and
                // a one-tap hand-off to the feedback screen.
                com.codeci.ide.ui.crash.CrashReportOverlay(
                    loopDetected = startupPlan ==
                        com.codeci.ide.ui.crash.StartupLedger.Plan.LOOP_SUSPECTED,
                    onStartWithoutSettings = {
                        com.codeci.ide.ui.crash.SafeMode.activateForSession()
                        // The accepted reduced start IS the repair: count
                        // a crash AFTER it from zero like any other.
                        startupLedger?.noteStartupFinished()
                        recreate()
                    },
                    onSendReport = {
                        com.codeci.ide.ui.crash.CrashHandOffBridge.requestCrashReport()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (ShellEnvironment.hasStoragePermission(this)) {
            val home = ShellEnvironment.homeDir(filesDir)
            ShellEnvironment.setupStorageDirectory(home)
        }
        recoverParkedNotificationPermission()
        // Phase 31.1 — install the LSP completion manager so
        // `CodeCLanguage.requireAutoComplete` can fan out to language
        // servers (clangd, pylsp, tsserver). The activity owns the
        // lifecycle (L2): on `onPause` we shut every active provider
        // down so a backgrounded app stops holding server processes.
        // Master-completion-OFF is read from DataStore on install so a
        // Settings change while the app is backgrounded is honoured the
        // next time the editor surfaces, and a flow collector keeps
        // the running manager in sync with the Settings switch (the
        // 31.1 README L3 — "completion master OFF = no LSP process").
        val settings = SettingsManager(this)
        // Phase 31.5 — wire the hand-rolled LSP stdio client
        // (LspStdioClient) via StdioLspProviderFactory. The factory
        // builds a per-language LspStdioClient on the first
        // completion request; the manager owns the lifecycle. The
        // `projectRoot` is the application private dir (no compile
        // flags on the first run — a real project path would come
        // from the editor's "current file" once the analyzer sends
        // it through LspRequestContext, see CodeCAnalyzer).
        val projects = File(filesDir, "CodeC/projects")
        val manager = LspManager(
            probe = SystemBinaryProbe(filesDir),
            providerFactory = StdioLspProviderFactory(
                projectRoot = if (projects.isDirectory) projects.absolutePath else filesDir.absolutePath,
                filesDir = filesDir,
            ),
        )
        ActiveLspManager.install(manager)
        lifecycleScope.launch {
            settings.completionMasterFlow.collect { master ->
                manager.setMasterEnabled(master)
            }
        }
    }

    override fun onPause() {
        // Phase 31.1 — L2: a backgrounded app does not need its LSP
        // providers; killing them now means the next onResume starts
        // fresh, and the 200 ms startup cost is paid at the right
        // moment (the user is going to the editor next, not the
        // background). The Settings collector is bound to this
        // activity's lifecycleScope, so it stops here too.
        ActiveLspManager.clear()
        super.onPause()
    }

    /**
     * Android 13+ can answer `POST_NOTIFICATIONS` through the system-owned
     * dialog it shows on first channel creation for targetSdk ≤ 32 apps —
     * in that path no `ActivityResult` reaches the launcher, so the parked
     * CodeCApi request would never be completed. Re-check after the dialog
     * is gone (onResume) and finish the request with the actual state. A
     * short delay avoids racing a launcher dialog that is still opening; if
     * the launcher already answered, the request is no longer parked.
     */
    private fun recoverParkedNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (pendingNotificationRequest == null) return
        lifecycleScope.launch {
            delay(400)
            if (pendingNotificationRequest != null) {
                completeNotificationPermission(
                    NotificationManagerCompat.from(this@MainActivity).areNotificationsEnabled()
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleStoragePermissionIntent(intent)
        handleIncomingIntent(intent)
    }

    /**
     * Phase 93 — asks for **the route this phone actually has**, in one place.
     *
     * The old version asked for `READ_/WRITE_EXTERNAL_STORAGE` unconditionally
     * after the all-files check, and on Android 13+ that request can never be
     * granted (both are capped at API 32 in the manifest now): the dialog either
     * never appeared or its result was "denied", so the app behaved as if the
     * user had refused. Now:
     *
     *  - API 30+ → the All-files Settings switch, opened for this package.
     *  - API 24–29 → the one runtime dialog that means storage on those phones.
     *
     * Nothing is asked twice, and a phone that already holds the grant opens
     * neither.
     */
    fun requestStoragePermissions() {
        val facts = StorageAccessAndroid.read(this)
        if (facts.granted) return
        if (facts.allFilesApplies) {
            StorageAccessAndroid.openAllFilesSettings(this)
            return
        }
        storagePermissionLauncher?.launch(
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        )
    }

    private fun handleStoragePermissionIntent(intent: Intent?) {
        if (intent?.action == ACTION_REQUEST_STORAGE_PERMISSION) {
            requestStoragePermissions()
        }
    }

    /** Phase 24.7 — "Open with CodeC": import a shared file/ZIP and open it. */
    private fun handleIncomingIntent(intent: Intent?) {
        val action = intent?.action ?: return
        val uri = when (action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
                intent, Intent.EXTRA_STREAM, Uri::class.java
            )
            else -> null
        } ?: return
        val resolvedUri: Uri = uri
        val mime = intent.type ?: contentResolver.getType(resolvedUri) ?: resolvedUri.toString()
        val isZip = mime.equals("application/zip", ignoreCase = true) ||
            mime.contains("zip", ignoreCase = true) ||
            resolvedUri.toString().substringBefore('?').endsWith(".zip", ignoreCase = true)
        val imported = if (isZip) IncomingImportBridge.importZip(this, resolvedUri)
        else IncomingImportBridge.importFile(this, resolvedUri, mime)
        if (imported != null) {
            IncomingImportBridge.offer(imported)
            val name = imported.fileName.ifBlank { imported.projectName.orEmpty() }
            Toast.makeText(this, "Imported $name", Toast.LENGTH_SHORT).show()
        } else {
            val message = if (isZip) R.string.import_zip_failed else R.string.import_file_failed
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Shows the Android 13+ POST_NOTIFICATIONS runtime dialog for a parked
     * CodeCApi `notify.send` request. On devices below 13 the bridge never
     * emits a permission request (the permission is not runtime on older
     * API levels).
     */
    fun requestNotificationPermission(request: CodecApiProtocol.Request) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        pendingNotificationRequest = request
        pendingNotificationApiDir =
            ShellEnvironment.codecApiDir(ShellEnvironment.prefixDir(filesDir))
        notificationPermissionLauncher?.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun completeNotificationPermission(granted: Boolean) {
        val request = pendingNotificationRequest ?: return
        val apiDir = pendingNotificationApiDir
        pendingNotificationRequest = null
        pendingNotificationApiDir = null
        if (apiDir == null) return
        // Tell the terminal (still waiting on the response file) the real
        // outcome; the CLI prints the result and exits.
        lifecycleScope.launch {
            CodecApiBridge.resumeAfterPermission(this@MainActivity, request, apiDir, granted)
        }
    }

    /**
     * Phase 18: drives the parked `camera.capture` request. When CAMERA is
     * already held, the bridge already wrote the interim `CAPTURING:` marker
     * and this starts the photo capture directly; otherwise the runtime
     * dialog is shown first.
     */
    fun requestCameraPermission(request: CodecApiProtocol.Request) {
        pendingCameraRequest = request
        pendingCameraApiDir =
            ShellEnvironment.codecApiDir(ShellEnvironment.prefixDir(filesDir))
        pendingCameraTarget = null
        if (cameraPermissionGranted()) {
            startCameraCapture()
        } else {
            cameraPermissionLauncher?.launch(Manifest.permission.CAMERA)
        }
    }

    private fun cameraPermissionGranted(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun completeCameraPermission(granted: Boolean) {
        val request = pendingCameraRequest ?: return
        val apiDir = pendingCameraApiDir ?: return
        if (!granted) {
            // Denied: write the actionable error and un-park (the CLI exits).
            pendingCameraRequest = null
            pendingCameraApiDir = null
            lifecycleScope.launch(Dispatchers.IO) {
                CodecApiBridge.resumeAfterPermission(this@MainActivity, request, apiDir, granted = false)
            }
            return
        }
        // Granted: replace NEED_PERMISSION with the CAPTURING marker (the CLI
        // keeps polling), then start the photo capture on the main thread.
        lifecycleScope.launch(Dispatchers.IO) {
            CodecApiBridge.resumeAfterPermission(this@MainActivity, request, apiDir, granted = true)
            withContext(Dispatchers.Main) { startCameraCapture() }
        }
    }

    /**
     * Validates the requested output file name and launches the system
     * camera via the TakePicture contract. The photo lands in
     * `$PREFIX/tmp/codec-api/camera/<name>` (FileProvider `files-path`), so
     * the CLI can read it back from the same prefix; the response file only
     * receives `OK:<path>` / `ERR:` once the capture returns.
     */
    private fun startCameraCapture() {
        val request = pendingCameraRequest ?: return
        val apiDir = pendingCameraApiDir ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val name = CodecApiBridge.cameraTargetName(request, apiDir)
            withContext(Dispatchers.Main) {
                if (name == null) {
                    val req = pendingCameraRequest
                    val dir = pendingCameraApiDir
                    pendingCameraRequest = null
                    pendingCameraApiDir = null
                    if (req != null && dir != null) {
                        lifecycleScope.launch(Dispatchers.IO) {
                            CodecApiBridge.completeCameraCapture(req, dir, success = false, output = null)
                        }
                    }
                    return@withContext
                }
                val cameraDir = File(apiDir, CodecApiBridge.CAMERA_DIR_NAME)
                cameraDir.mkdirs()
                val target = File(cameraDir, name)
                // A stale photo must never look like a fresh capture.
                target.delete()
                pendingCameraTarget = target
                val uri = FileProvider.getUriForFile(
                    this@MainActivity, "$packageName.fileprovider", target
                )
                cameraCaptureLauncher?.launch(uri)
            }
        }
    }

    private fun completeCameraCapture(success: Boolean) {
        val request = pendingCameraRequest ?: return
        val apiDir = pendingCameraApiDir
        val target = pendingCameraTarget
        pendingCameraRequest = null
        pendingCameraApiDir = null
        pendingCameraTarget = null
        if (apiDir == null) return
        lifecycleScope.launch(Dispatchers.IO) {
            CodecApiBridge.completeCameraCapture(
                request, apiDir, success = success && target != null, output = if (success) target else null
            )
        }
    }

    companion object {
        const val ACTION_REQUEST_STORAGE_PERMISSION = "com.codeci.ide.action.REQUEST_STORAGE_PERMISSION"
    }
}

@Composable
fun MainApp(
    onStartupFinished: () -> Unit = {},
    /** Phase 51.1 — the splash gate, told when the first route is known. */
    launchGate: com.codeci.ide.ui.crash.LaunchGate? = null,
    /** Phase 52.2 — one first-paint sample, kept out of the shipping UI state. */
    onFirstFrame: (route: String) -> Unit = {},
    /** Monotonic Activity start, used only to make the first-run mark total 1 s. */
    firstRunLaunchStartedAtMs: Long? = null,
) {
    val navController = rememberNavController()
    val activity = requireNotNull(LocalActivity.current) as ComponentActivity
    val terminalViewModel: TerminalViewModel = viewModel(viewModelStoreOwner = activity)
    // Phase 107.2 — the GUI run outlives the editor route: activity-scoped,
    // like the terminal's, so the display screen reads the same run.
    val guiRunViewModel: GuiRunViewModel = viewModel(viewModelStoreOwner = activity)
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    // Phase 42.3 — "the main screen has been drawn": report the successful
    // start to the crash-loop ledger exactly once per process (first
    // composition of the shell). Spec: PART_42_3 §2.
    LaunchedEffect("codec-startup-finished") { onStartupFinished() }

    // Phase 42.3 — the crash overlay's [Send a report]: open Phase 41's
    // feedback screen with both attachments pre-ticked (crash=1).
    val crashReportRequested by com.codeci.ide.ui.crash.CrashHandOffBridge
        .reportCrashRequested.collectAsState()
    LaunchedEffect(crashReportRequested) {
        if (crashReportRequested) {
            com.codeci.ide.ui.crash.CrashHandOffBridge.clear()
            navController.navigate(Screen.Feedback.createRoute(reportCrash = true)) {
                launchSingleTop = true
            }
        }
    }
    // Phase 56 (owner, 2026-09-22: *“I don't think removing the full down ber is
    // a good choice i think only removing the project option is ok.”*) — the bar
    // keeps four options: Editor · Terminal · Packages · Settings. **Projects
    // left the bar**, not the app: its screen, its route and its hub are
    // untouched, and the side panel's Navigation card opens it (Phase 55).
    // No filler tab replaces it, and Terminal no longer sits dead-center — that
    // is arithmetic, not a redesign. The Home dashboard is long gone; the app
    // opens straight into the editor where the user left off.
    val screens = listOf(
        Screen.Editor,
        Screen.Terminal,
        Screen.Modules,
        Screen.Settings
    )
    /**
     * Phase 56 — the routes the BACK ROUTER treats as rooms. Until this phase
     * the bar and the router read the same list; they answer two different
     * questions, and Projects is the proof: it is no longer a tab, but it is
     * still a ROOM — a phone that starts there (a deep link, or the first-launch
     * hub before Phase 58) must get the exit prompt, not a silent exit, exactly
     * like the other four.
     */
    val rootRoutes = screens.map { it.route } + Screen.FileManager.route
    // The existing first-launch preference is kept as the migration-safe gate:
    // true means the user has completed the introduction; false means a fresh
    // install (or an explicit replay request) still needs the short intro and
    // privacy acknowledgement. A Settings reset is read only on the NEXT launch.
    val settingsManager = remember { SettingsManager(activity) }
    var firstLaunchComplete by remember { mutableStateOf<Boolean?>(null) }
    // Phase 97 — the setup flow's gate, read beside the intro's own gate. An
    // install upgrading from an earlier build has first_launch_complete = true,
    // so it never sees the flow; a fresh install sees it once, after the
    // privacy agreement.
    var setupFlowCompleteStored by remember { mutableStateOf(true) }
    LaunchedEffect(settingsManager) {
        firstLaunchComplete = settingsManager.firstLaunchCompleteFlow.first()
        setupFlowCompleteStored = settingsManager.setupFlowCompleteFlow.first()
    }
    // Only this first-run gate participates in routing. Package/userland work
    // never holds the first frame or the splash open.
    val routeKnown = firstLaunchComplete != null
    androidx.compose.runtime.SideEffect {
        if (routeKnown) launchGate?.startRouteKnown()
    }

    var firstOpenSample by remember { mutableStateOf(false) }
    var firstRunPreparing by remember { mutableStateOf(false) }
    var firstRunAccepted by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(false)
    }
    var firstFrameReported by remember { mutableStateOf(false) }

    // Phase 97 — the setup flow's own state. `setupFinished` means the user
    // reached *Start coding* (or *Skip setup*), not that the disk work is done:
    // the effect below still has to create the project before the shell shows.
    var setupFinished by remember { mutableStateOf(false) }
    // The build failed and the user chose to leave: complete the gates and land
    // on the hub, with no project forced on them and no sample seeded.
    var setupAbandoned by remember { mutableStateOf(false) }
    var setupChoice by remember { mutableStateOf(com.codeci.ide.ui.setup.SetupFlowPolicy.defaultChoice()) }
    var setupPicks by remember { mutableStateOf(com.codeci.ide.ui.setup.SetupPicks()) }
    var firstOpenRoute by remember { mutableStateOf<Pair<String, String>?>(null) }
    // The flow's own theme writer: the S4 control re-themes the app the moment
    // it is tapped, so the change is shown rather than described (Phase 97's
    // "never draw what the app can show"). Reading the same DataStore the
    // shell's ThemeManager reads keeps one source of truth.
    val setupThemeManager = remember { com.codeci.ide.ui.theme.ThemeManager(activity) }
    val setupScope = rememberCoroutineScope()

    // Preserve the crash-recovery escape hatch: safe mode does not seed sample
    // files or keep the user behind first-run UI after a crash loop.
    LaunchedEffect(firstLaunchComplete) {
        if (firstLaunchComplete != false || !com.codeci.ide.ui.crash.SafeMode.active) {
            return@LaunchedEffect
        }
        settingsManager.setFirstLaunchComplete(true)
        firstLaunchComplete = true
        firstRunAccepted = false
    }

    // Phase 97 — the first-run setup flow, or the truth that replaces it.
    //
    // On explicit acknowledgement the app shows the seven-beat setup flow (the
    // owner's brief, 2026-10-08): pick the first project, name it, tune the
    // editor, watch the files land. *Skip setup* is the app as every build
    // before this phase left it — the CodeC Arcade sample, seeded and opened.
    //
    // The disk work stays the same shape it had before: run it on IO, save the
    // launch path BEFORE completing the preference, then reveal the shell. A
    // failure still exits the gate into the normal fallback or the returning
    // user's saved resume route.
    LaunchedEffect(firstRunAccepted, firstLaunchComplete, setupFinished) {
        if (!firstRunAccepted || firstLaunchComplete != false || com.codeci.ide.ui.crash.SafeMode.active) {
            return@LaunchedEffect
        }
        // A fresh install that has not finished the flow keeps the flow on
        // screen; only an upgrade (its gate already stored) skips straight on.
        if (!setupFinished && !setupFlowCompleteStored) return@LaunchedEffect
        firstRunPreparing = true
        if (setupAbandoned) {
            // Nothing was built and the user asked for the hub. Complete the
            // gates so the flow never reappears, and launch nothing.
            withContext(Dispatchers.IO) { settingsManager.setSetupFlowComplete(true) }
            settingsManager.setFirstLaunchComplete(true)
            firstLaunchComplete = true
            firstRunPreparing = false
            firstRunAccepted = false
            setupFinished = false
            setupAbandoned = false
            return@LaunchedEffect
        }
        val choice = if (setupFinished) setupChoice else com.codeci.ide.ui.setup.SetupFlowPolicy.skipChoice()
        val plan = com.codeci.ide.ui.setup.SetupFlowPolicy.planFor(choice)
        val readArenaAsset: (String) -> String = { assetPath ->
            activity.assets.open("${GameArenaSample.ASSET_DIRECTORY}/$assetPath")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        }
        val createdProject = withContext(Dispatchers.IO) {
            runCatching {
                com.codeci.ide.ui.setup.SetupSeeding.apply(activity, choice, readArenaAsset)
            }.getOrNull()
        }
        if (createdProject != null) {
            EditorLaunchState.save(activity, createdProject, plan.entryFile)
            firstOpenRoute = createdProject to plan.entryFile
            firstOpenSample = true
        } else if (plan.projectName == GameArenaSample.NAME) {
            // The skip path's own verifiable promise, unchanged from before.
            val sampleIsLaunchable = withContext(Dispatchers.IO) {
                java.io.File(ProjectManager(activity).projectsRoot(), GameArenaSample.NAME + "/" + GameArenaSample.ENTRY_FILE).isFile
            }
            if (sampleIsLaunchable) {
                EditorLaunchState.save(activity, GameArenaSample.NAME, GameArenaSample.ENTRY_FILE)
                firstOpenRoute = GameArenaSample.NAME to GameArenaSample.ENTRY_FILE
                firstOpenSample = true
            }
        }
        if (setupFinished) {
            // The answers, written once, into the keys Settings already owns.
            withContext(Dispatchers.IO) {
                settingsManager.setFontSize(setupPicks.textSize.fontSp)
                settingsManager.setTerminalFontSize(setupPicks.textSize.fontSp)
                settingsManager.setLineNumbers(setupPicks.lineNumbers)
                settingsManager.setWordWrap(setupPicks.wordWrap)
                settingsManager.setCompletionGhost(setupPicks.hints)
                settingsManager.setSetupFlowComplete(true)
            }
        } else {
            withContext(Dispatchers.IO) { settingsManager.setSetupFlowComplete(true) }
        }
        settingsManager.setFirstLaunchComplete(true)
        firstLaunchComplete = true
        firstRunPreparing = false
        firstRunAccepted = false
        setupFinished = false
    }

    if (firstLaunchComplete == null) {
        // Resolve the stored gate before painting either the intro or the shell:
        // returning users never flash onboarding and fresh installs never flash
        // the Projects hub underneath their first-run experience.
        return
    }
    if (firstLaunchComplete == false && !com.codeci.ide.ui.crash.SafeMode.active) {
        // Measure from Activity creation only once the first-run route is
        // actually known, so time spent resolving DataStore is not replayed.
        val firstRunLogoRemainingMs = remember(firstRunLaunchStartedAtMs, firstLaunchComplete) {
            val startedAt = firstRunLaunchStartedAtMs ?: SystemClock.elapsedRealtime()
            (FIRST_RUN_LOGO_DURATION_MS - (SystemClock.elapsedRealtime() - startedAt))
                .coerceIn(0L, FIRST_RUN_LOGO_DURATION_MS)
        }
        androidx.compose.runtime.SideEffect {
            if (!firstFrameReported && routeKnown) {
                firstFrameReported = true
                onFirstFrame("first-run-intro")
            }
        }
        if (!firstRunAccepted) {
            FirstRunIntroScreen(
                preparing = firstRunPreparing,
                onStart = { if (!firstRunPreparing) firstRunAccepted = true },
                logoRemainingMs = firstRunLogoRemainingMs,
            )
            return
        }
        // Phase 97 — the seven beats the owner asked for. Shown once, right
        // after the agreement, and only on a fresh install: the stored gate
        // takes an upgraded app straight past it, and the intro's own replay
        // row in Settings does not resurrect it (no reset switch).
        if (!setupFinished && !setupFlowCompleteStored) {
            com.codeci.ide.ui.setup.SetupFlowScreen(
                initialChoice = setupChoice,
                existingProjectNames = remember(setupFlowCompleteStored) {
                    runCatching {
                        ProjectManager(activity).listProjects().map { it.name }
                    }.getOrDefault(emptyList())
                },
                onSkip = {
                    setupChoice = com.codeci.ide.ui.setup.SetupFlowPolicy.skipChoice()
                    setupFinished = true
                },
                onThemePicked = { theme ->
                    setupScope.launch {
                        setupThemeManager.setAppTheme(
                            when (theme) {
                                com.codeci.ide.ui.setup.SetupTheme.DARK ->
                                    com.codeci.ide.ui.theme.AppThemeMode.DARK
                                com.codeci.ide.ui.setup.SetupTheme.LIGHT ->
                                    com.codeci.ide.ui.theme.AppThemeMode.LIGHT
                                com.codeci.ide.ui.setup.SetupTheme.AUTO ->
                                    com.codeci.ide.ui.theme.AppThemeMode.SYSTEM
                            },
                        )
                        setupThemeManager.setEditorTheme(
                            when (theme) {
                                com.codeci.ide.ui.setup.SetupTheme.LIGHT ->
                                    com.codeci.ide.ui.theme.EditorThemeType.GITHUB_DARK
                                else -> com.codeci.ide.ui.theme.EditorThemeType.VS_CODE_DARK_PLUS
                            },
                        )
                    }
                },
                onOpenLink = { url -> OpenInBrowser.open(activity, url) },
                onBuild = { choice, onFileWritten ->
                    val assets = activity.assets
                    com.codeci.ide.ui.setup.SetupSeeding.apply(activity, choice, { assetPath ->
                        assets.open("${GameArenaSample.ASSET_DIRECTORY}/$assetPath")
                            .bufferedReader(Charsets.UTF_8)
                            .use { it.readText() }
                    }, onFileWritten)
                },
                onFinish = { choice, picks ->
                    setupChoice = choice
                    setupPicks = picks
                    setupFinished = true
                },
                onAbandon = {
                    setupAbandoned = true
                    setupFinished = true
                },
            )
            return
        }
        return
    }
    // "Open where I left off": the saved file remains the source of truth for
    // what is resumable. Phase 52 adds a visible door around that decision — it
    // does not invent a second file picker or a second launch state.
    val launchState = remember {
        if (com.codeci.ide.ui.crash.SafeMode.active) null else EditorLaunchState.load(activity)
    }
    // Phase 44.1 — setup wins before resume. This is deliberately the same
    // disk-backed gate as the existing Terminal divert, so a visible resume
    // card can never hide an install the user needs to watch.
    // Phase 58.2 — this fact no longer DIVERTS (nothing navigates on it). It
    // survives because it still means something to the resume decision: run one
    // of a phone whose userland has never been installed owes no resume card
    // (`ResumePolicy.setupNeedsWatching` → NONE). The disk read that backs it is
    // Phase 44.1's, unchanged.
    val setupLaunchDivert = remember {
        val prefix = ShellEnvironment.prefixDir(activity.filesDir)
        val phase = runCatching {
            com.codeci.ide.ui.terminal.SetupLedgerPrefs.ledger(activity).read().phase
        }.getOrDefault(com.codeci.ide.ui.terminal.SetupPhase.IDLE)
        com.codeci.ide.ui.terminal.SetupGatePolicy.startOnTerminal(
            usable = com.codeci.ide.ui.terminal.SetupGatePolicy.userlandUsable(prefix, phase),
            abiSupported = com.codeci.ide.ui.terminal.UserlandManifest.archName() != null
        )
    }
    val resumeFacts = remember(launchState, setupLaunchDivert) {
        com.codeci.ide.ui.projects.ResumeFacts(
            lastProject = launchState?.projectName,
            lastFile = launchState?.fileName,
            stillExists = launchState != null,
            minutesSinceLastOpen = EditorLaunchState.minutesSinceLastOpen(activity),
            welcomePending = firstLaunchComplete == false,
            // Only inspect file metadata here; the overlay reads the report
            // body on its existing IO coroutine after the first frame.
            crashedLastTime = com.codeci.ide.ui.crash.CrashLog
                .hasRecord(activity.filesDir),
            setupNeedsWatching = setupLaunchDivert,
            safeMode = com.codeci.ide.ui.crash.SafeMode.active,
        )
    }
    val resumeOffer = remember(resumeFacts) {
        com.codeci.ide.ui.projects.ResumePolicy.offerFor(resumeFacts)
    }
    // Keep the start route decided once, as Phase 44's setup wiring requires;
    // the resume offer is derived from the same one-shot launch facts.
    val startDestination = remember(launchState, firstOpenSample, firstOpenRoute) {
        when {
            // A fresh user who accepted the intro lands in the editor on the
            // project they chose in the setup flow (Phase 97), or on the
            // ready-to-run CodeC Arcade sample when they skipped. This branch
            // stays above the resume offer so first-run state cannot send them
            // to the hub first.
            firstOpenSample -> firstOpenRoute?.let { (project, file) ->
                Screen.Editor.createRoute(file, project)
            } ?: Screen.Editor.createRoute(GameArenaSample.ENTRY_FILE, GameArenaSample.NAME)
            resumeOffer == com.codeci.ide.ui.projects.ResumeOffer.CONTINUE_IN_PLACE ->
                launchState?.let { Screen.Editor.createRoute(it.fileName, it.projectName) }
                    ?: Screen.FileManager.route
            else -> Screen.FileManager.route
        }
    }
    // The offer is activity-session state, not a preference. Both Continue and
    // decline consume it, so navigating away and back never turns continuity
    // into a nag.
    var resumeHandled by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(false)
    }
    androidx.compose.runtime.SideEffect {
        if (!firstFrameReported && routeKnown) {
            firstFrameReported = true
            onFirstFrame(startDestination)
        }
    }
    // The first-run divert to the Terminal stays retired: setup is not
    // something a new user is marched through before they can see the editor.
    // The Terminal tab is where it always was, its intro card names the missing
    // userland and starts the install, and a running session/download survives
    // while the user moves elsewhere. The sample is the offline CodeC Arcade
    // project created only after the user completes the intro.

    // Phase 24.7 — an "Open with CodeC" file/ZIP arrives outside navigation
    // (onNewIntent); the bridge carries it in and the editor opens the import.
    val incomingImport by IncomingImportBridge.state.collectAsState()
    LaunchedEffect(incomingImport) {
        incomingImport?.let { import ->
            // The NavHost sets its graph while it is laid out, after this effect
            // was launched; navigating before that throws.
            navController.currentBackStackEntryFlow.first()
            navController.navigate(
                Screen.Editor.createRoute(import.fileName, import.projectName)
            ) {
                launchSingleTop = true
                // An instruction to open THIS project: a restored editor entry
                // would bring back the previous one.
                restoreState = false
            }
            // Last: it changes this effect's key, which cancels it.
            IncomingImportBridge.clear()
        }
    }

    // Phase 32.1 — the 5-tab bar hides while the EDITOR is the destination
    // and a keyboard is on screen (the system IME, or CodeC Keys). Other tabs
    // keep the pre-32 behaviour (the bar hides only while the soft keyboard
    // is up). A swipe-up on the hidden bar's handle reveals it again — sticky
    // until the user leaves the editor. The decision is pure (NavBarPolicy);
    // the editor reports its keyboard via EditorChromeState.
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val inEditor = currentDestination?.route
        ?.startsWith(Screen.Editor.route.substringBefore("?")) == true
    val editorKeysVisible by EditorChromeState.keysVisible.collectAsState()
    // Phase 60 — the tab menu's *Hide tabs* parks the bar too (the owner's
    // answer, 2026-09-26: one menu row, both strips), and the editor owns that
    // flag. The reveal handle below clears it, so the bar's own idiom — tap to
    // bring it back — also brings the tab row back: one flag, one toggle.
    val editorTabsHidden by EditorChromeState.tabsHidden.collectAsState()
    var navRevealed by remember { mutableStateOf(false) }
    LaunchedEffect(inEditor) {
        if (!inEditor) navRevealed = false
    }
    val hideNav = NavBarPolicy.hideNavBar(
        inEditor = inEditor,
        imeVisible = isImeVisible,
        keysVisible = editorKeysVisible,
        revealed = navRevealed,
        // Phase 60 — the tab menu's manual door to the same hiding.
        hiddenByUser = editorTabsHidden,
    )

    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            AppLogger.i("Navigation", "Navigated to ${destination.route}")
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose {
            navController.removeOnDestinationChangedListener(listener)
        }
    }

    // Phase 41 follow-up (owner, after device round 1) — the exit survey:
    // a back press that would CLOSE the app (nothing left to pop) shows the
    // rate/experience/review dialog instead, and "tap again to exit" is the
    // dialog's own back handling. Off-able from the Feedback screen
    // (testing-phase default ON); when off, back closes directly.
    // (settingsManager is the one MainApp already holds for first-launch.)
    val exitPromptEnabled by settingsManager.feedbackExitPromptEnabledFlow.collectAsState(initial = true)
    var exitPromptVisible by remember { mutableStateOf(false) }

    if (exitPromptVisible) {
        ExitFeedbackDialog(
            onShareExperience = { rating ->
                exitPromptVisible = false
                navController.navigate(Screen.Feedback.createRoute(rating)) {
                    launchSingleTop = true
                }
            },
            onReview = {
                OpenInBrowser.openOrCopy(
                    context = activity,
                    url = ExitSurvey.REPO_URL,
                    clipboardLabel = "CodeC repository",
                    copyInstead = ExitSurvey.REPO_URL,
                    failureMessage = "No browser — the repo link is copied"
                )
            },
            onExit = { activity.finish() },
            onDismiss = { exitPromptVisible = false }
        )
    }

    // Registered BEFORE the Scaffold/NavHost so anything composed inside
    // them (NavHost's own pop handling, dialogs, sheets) wins while it can
    // consume the back press; this handler only decides what back does AT
    // THE ROOT — and since Phase 49 it decides from STATE, not from
    // popBackStack()'s return value (PART_49_2: the prompt is decided from
    // "am I at a root with nothing open", so a tab-tapped stack
    // (`popUpTo(start) { saveState }` pushes a second entry) and a
    // per-install start destination can no longer hide it — the two causes
    // behind *"in most phone no option like not now or exit"*).
    // While the prompt is up the handler stays OFF: the dialog's own back
    // IS the second press (ExitFeedbackDialog's onDismissRequest = exit) —
    // exactly one exit path, kept from Phase 41.
    // Phase 42.3 — the exit survey is a BRIDGE/SNACKS surface outside the
    // safe-mode boundary; the router's root branch carries the rule (safe mode →
    // ExitApp), so it survives the refactor as policy, not as a when-branch.
    val rootBackAction = BackRouter.decide(
        BackState(
            canPopRoute = navController.previousBackStackEntry != null,
            atRootDestination = BackRouter.isRoot(
                currentDestination?.route,
                rootRoutes
            ),
            exitPromptEnabled = exitPromptEnabled,
            exitPromptVisible = exitPromptVisible,
            safeMode = com.codeci.ide.ui.crash.SafeMode.active
        )
    )
    BackHandler(enabled = !exitPromptVisible && rootBackAction != BackAction.None) {
        // PART_49_2's evidence gate, on every device: the numbers that
        // settle causes A, B and D without guessing (the 49.1 device round
        // reads these from View App Logs).
        AppLogger.i(
            "Back",
            "root press route=${currentDestination?.route} " +
                "promptEnabled=$exitPromptEnabled promptVisible=$exitPromptVisible " +
                "-> $rootBackAction"
        )
        when (rootBackAction) {
            BackAction.PopRoute -> navController.popBackStack()
            BackAction.ShowExitPrompt -> exitPromptVisible = true
            BackAction.ExitApp -> activity.finish()
            else -> Unit
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            when {
                // Phase 32.1 — the bar is visible (or was revealed by the
                // handle) exactly as before: flat tabs (four since Phase 56 —
                // the owner kept the bar and removed only the Projects option).
                !hideNav -> FlatBottomBar(
                    screens = screens,
                    currentDestination = currentDestination,
                    onNavigate = { screen ->
                        navController.navigate(
                            when (screen) {
                                is Screen.Editor -> Screen.Editor.createRoute(null)
                                is Screen.Terminal -> Screen.Terminal.createRoute(null)
                                // Phase 47.1 — the hub route now carries the
                                // optional `openSheet` arg; a tab tap is the
                                // plain route, never a literal pattern.
                                is Screen.FileManager -> Screen.FileManager.createRoute()
                                else -> screen.route
                            }
                        ) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            // Phase 44 device round 1 (owner: *"terminal not
                            // opening editor opening"*): `restoreState = true`
                            // restores the WHOLE saved sub-stack for that
                            // destination, so a user who had opened a file after
                            // using the terminal came back to the EDITOR when
                            // they tapped Terminal. A tab tap means "show me
                            // this tab", so the Terminal tab never restores;
                            // every other tab keeps the pre-44 behaviour
                            // (Phase 49 is the systematic nav pass).
                            restoreState = screen !is Screen.Terminal
                        }
                        // A tab tap is a deliberate navigation: the reveal is
                        // over (leaving the editor also resets it below).
                        navRevealed = false
                    }
                )
                // Phase 32.1 — hidden because CodeC Keys is up (no IME in the
                // way): show the thin reveal handle instead of the bar.
                // Phase 60 — the same handle also answers the tab menu's *Hide
                // tabs*: revealing writes the editor's flag back, so the row it
                // folded away returns with the bar.
                inEditor && !isImeVisible -> EditorNavRevealHandle(
                    onReveal = {
                        navRevealed = true
                        EditorChromeState.setTabsHidden(false)
                    }
                )
                // Hidden because the soft keyboard is up (any tab): nothing,
                // the pre-32 behaviour.
                else -> Unit
            }
        }
    ) { innerPadding ->
        // Phase 42.3 — the safe-mode banner rides above the NavHost inside
        // the scaffold padding: dismissible, one slim line, and it can
        // never hide the export row behind a modal.
        var safeModeBannerVisible by remember {
            mutableStateOf(com.codeci.ide.ui.crash.SafeMode.active)
        }
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            if (safeModeBannerVisible) {
                com.codeci.ide.ui.crash.SafeModeBanner(
                    onDismiss = { safeModeBannerVisible = false }
                )
            }
            // Phase 58.2 — **the setup strip is retired** (owner: *"Userland
            // installs silently; one warning when a run needs a download before
            // userland is ready"*). This is a reversal of Phase 44.1's visible
            // setup, recorded rather than quietly dropped: 44 made the download
            // visible because a user could not tell it was happening, and 54-58's
            // owner row now says the app should look like the reference instead —
            // no strip over the editor, no percentage, nothing to dismiss.
            //
            // What replaces it, in this phase: the install still runs (the
            // Terminal's own intro starts it and keeps it running in the
            // background while the user edits), and the ONE sentence a run owes a
            // user whose userland is not ready yet is the editor's own pill —
            // *"Finish installing the Linux tools first — open Terminal."* —
            // raised only when the file they asked to run actually needs that
            // download (`NoticePolicy.userlandWarning`, `EditorViewModel`'s run
            // gate, shown by the editor's one pill).
            //
            // `SetupNoticeBridge` and the progress/facts collectors stay: they are
            // the terminal's own truth (its intro card quotes them), and the
            // installer still posts its boot-repair note there.
            // Phase 50.4 — transition (1): every forward navigate shares
            // the one 150 ms fade; pops are always instant, because Phase
            // 49 decides back. The platform's remove-animations switch
            // resolves both to nothing through the same gate.
            val motion = rememberMotionSpecs()
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.weight(1f),
                enterTransition = { motion.orNone(CodecMotion.tabEnter) },
                exitTransition = { motion.orNone(CodecMotion.tabExit) },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) {
            composable(
                route = Screen.Editor.route,
                arguments = listOf(
                    navArgument("projectName") { nullable = true },
                    navArgument("fileName") { nullable = true },
                    navArgument("single") { nullable = true },
                    navArgument("panel") { nullable = true }
                )
            ) { backStackEntry ->
                val projectName = backStackEntry.arguments?.getString("projectName")
                val fileName = backStackEntry.arguments?.getString("fileName")
                // Phase 46.2 — `single=1` is the SINGLE_FILE peek flag; absent
                // on every pre-46 route shape, so launch state, "Open with
                // CodeC", templates and renames all stay PROJECT mode.
                val singleFile = backStackEntry.arguments?.getString("single") == "1"
                // Phase 73.7 — `panel=repository` is the hub ⋮'s "Source
                // Control" hand-off: the editor enters with the Repository
                // slot selected and the drawer open.
                val panelArg = backStackEntry.arguments?.getString("panel")
                EditorScreen(
                    projectName = projectName,
                    fileName = fileName,
                    singleFile = singleFile,
                    panel = panelArg,
                    onNavigateBack = { navController.popBackStack() },
                    onFileRenamed = { newName ->
                        navController.navigate(
                            Screen.Editor.createRoute(newName, projectName, singleFile)
                        ) {
                            popUpTo(Screen.Editor.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onProjectSelected = { project -> terminalViewModel.setProjectCwd(project.root) },
                    onOpenInTerminal = { cmd ->
                        navController.navigate(Screen.Terminal.createRoute(cmd)) {
                            launchSingleTop = true
                            // Phase 44 device round 1: this hand-off carries a
                            // command that only the terminal can run, so it must
                            // arrive there — never on a restored sub-stack.
                            restoreState = false
                        }
                    },
                    // Phase 105.2 — the text goes through the terminal's own
                    // ViewModel, not the route: a route argument is run again
                    // whenever its screen is rebuilt.
                    onSendToTerminal = { input ->
                        terminalViewModel.sendFromEditor(input)
                        navController.navigate(Screen.Terminal.createRoute(null)) {
                            launchSingleTop = true
                            restoreState = false
                        }
                    },
                    onOpenPreview = { previewProject, name ->
                        // The project comes from the editor's current context
                        // (or the drawer entry), never from the route argument:
                        // after an in-editor folder switch the route arg can
                        // point at a different project and the preview would
                        // report "File not found".
                        navController.navigate(Screen.Preview.createRoute(name, previewProject)) {
                            launchSingleTop = true
                        }
                    },
                    onOpenPreviewUrl = { previewProject, url ->
                        navController.navigate(Screen.Preview.createRoute(projectName = previewProject, url = url)) {
                            launchSingleTop = true
                        }
                    },
                    // Phase 16 — the editor drawer's footer jumps to Settings.
                    onOpenSettings = {
                        navController.navigate(Screen.Settings.route) {
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    // Phase 47.1 — the drawer's `+ New project…`: the Projects
                    // screen with the hub's `+` sheet open.
                    //
                    // Phase 66.1 follow-up (owner, 2026-09-27: *"when i go to
                    // projects and press back it's showing options of close the
                    // app but i want previous editor page"*): Projects is a PAGE
                    // over the editor, not a tab — it left the bar in Phase 56.
                    // Until now both Projects doors popped the editor
                    // (`popUpTo(start) { saveState }`), so on a launch that
                    // started on the hub (the resume card, any absence over
                    // five minutes) the hub had nothing under it and Back met
                    // the exit prompt. Pushing it like the Settings door below
                    // keeps the editor underneath: the router's row 8 pops back
                    // to it, and the exit prompt is one more Back away, exactly
                    // as the owner asked.
                    onOpenProjects = {
                        navController.navigate(Screen.FileManager.createRoute(openAddSheet = true)) {
                            launchSingleTop = true
                            // 47.1 device round (owner: the ✕ row "just close
                            // and open editor"). This row is an INSTRUCTION —
                            // "show me the Projects tab with the create sheet
                            // up" — not a tab restore. Restoring saved
                            // state here brought back a sub-stack whose top
                            // was an EDITOR entry (the Phase 44 round-1
                            // lesson), or a plain hub entry whose original
                            // arguments carry no openSheet. A fresh Projects
                            // instance consumes openSheet=1 and opens the
                            // sheet.
                            restoreState = false
                        }
                    },
                    // Phase 45.2 round 3 — the tour's next beat is a row inside
                    // the editor's ☰ drawer and the project picker closes that
                    // drawer, so the editor reopens it after a pick. A pure
                    // question asked of the plan, and false whenever the tour is
                    // not mid-flight: no tour, no change for anybody.

                    // Phase 55 — the side panel's Navigation card. Packages is
                    // still a bottom-bar tab and goes the way a TAP goes (save
                    // state, single top). Projects is not (Phase 56): since the
                    // 66.1 follow-up above it is a page pushed over the editor,
                    // like the card's Settings cell — Back returns to the editor
                    // the user left. `restoreState` still brings back a hub the
                    // user had parked (filter, search) when one was saved.
                    onOpenProjectsHub = {
                        navController.navigate(Screen.FileManager.createRoute()) {
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenPackages = {
                        navController.navigate(Screen.Modules.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    // Phase 107.2 — "Run with GUI": the activity-scoped runner
                    // starts the display server and the script; the display
                    // screen shows the run. Back from it ends the run.
                    onGuiRun = { request ->
                        guiRunViewModel.start(request)
                        navController.navigate(Screen.Gui.createRoute(request.title)) {
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(
                route = Screen.Terminal.route,
                arguments = listOf(
                    navArgument("cmd") { nullable = true },
                    navArgument("nonce") { nullable = true }
                )
            ) { backStackEntry ->
                val cmd = backStackEntry.arguments?.getString("cmd")
                    ?.takeIf { it.isNotBlank() && it != "{cmd}" }
                TerminalScreen(
                    initialCommand = cmd,
                    commandNonce = backStackEntry.arguments?.getString("nonce"),
                    // Phase 105.1 — a tapped `file:line`: the location waits in
                    // EditorJump and the editor the user already has comes
                    // forward to take it.
                    onOpenSource = { target ->
                        EditorJump.request(target)
                        navController.showEditor()
                    }
                )
            }
            composable(
                route = Screen.FileManager.route,
                arguments = listOf(
                    navArgument("openSheet") { nullable = true }
                )
            ) {
                val context = LocalContext.current
                FileManagerScreen(
                    // Phase 47.1 — the editor drawer's `+ New project…` lands
                    // here with the hub's `+` sheet already up.
                    openAddSheet = it.arguments?.getString("openSheet") == "1",
                    onFileSelected = { selectedFile ->
                        navController.navigate(Screen.Editor.createRoute(selectedFile))
                    },
                    onProjectSelected = { project -> terminalViewModel.setProjectCwd(project.root) },
                    onProjectFileSelected = { projectName, path ->
                        navController.navigate(Screen.Editor.createRoute(path, projectName)) {
                            launchSingleTop = true
                            // 46.2 device round (owner: "2 projects are
                            // different so don't open together"). Tapping a
                            // file is an INSTRUCTION to open THAT file;
                            // restoring saved state here brought back a
                            // saved editor entry with its OLD arguments and
                            // its OLD ViewModel — another project's tabs.
                            // Fresh entry, fresh VM, the tapped file opens.
                            restoreState = false
                        }
                    },
                    onProjectFilePeek = { projectName, path ->
                        // Phase 46.2 — a file tap is a SINGLE_FILE peek: the
                        // same editor destination, one flag of difference.
                        // restoreState = false for the same reason as the
                        // whole-project open above: a peek restores nothing.
                        navController.navigate(Screen.Editor.createRoute(path, projectName, single = true)) {
                            launchSingleTop = true
                            restoreState = false
                        }
                    },
                    onProjectGitPanel = { projectName, path ->
                        // Phase 73.7 — the hub ⋮'s "Source Control": the
                        // same whole-project open as onProjectFileSelected
                        // (fresh entry, fresh VM), plus the panel hand-off
                        // that selects the Repository slot on entry.
                        navController.navigate(
                            Screen.Editor.createRoute(path, projectName, panel = "repository")
                        ) {
                            launchSingleTop = true
                            restoreState = false
                        }
                    },
                    onProjectPreviewFile = { projectName, path ->
                        navController.navigate(Screen.Preview.createRoute(path, projectName)) {
                            launchSingleTop = true
                        }
                    },
                    onRunProjectFile = { projectName, path ->
                        val projectRoot = com.codeci.ide.ui.projects.ProjectManager(context)
                            .project(projectName)?.root
                        val command = if (projectRoot != null) {
                            com.codeci.ide.ui.terminal.TerminalHandoff
                                .projectFileRunCommand(projectRoot, path)
                        } else {
                            "echo 'CodeC: project $projectName was removed'"
                        }
                        navController.navigate(Screen.Terminal.createRoute(command)) {
                            launchSingleTop = true
                        }
                    },
                    onPreviewFile = { name ->
                        navController.navigate(Screen.Preview.createRoute(name)) {
                            launchSingleTop = true
                        }
                    },
                    // Phase 15 — the hub's Settings jump (the clone dialog's
                    // token hint used it until 73.8 gave the dialog its own
                    // inline Git Credentials editor).
                    onOpenSettings = {
                        navController.navigate(Screen.Settings.route) {
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    // Phase 52.1 — a long-absence return is a card in the hub,
                    // not a second launch destination. Both actions consume the
                    // activity-session offer; no preference is written.
                    resumeFacts = resumeFacts,
                    showResumeOffer = resumeOffer == com.codeci.ide.ui.projects.ResumeOffer.OFFER_CARD &&
                        !resumeHandled,
                    onResumeContinue = {
                        resumeHandled = true
                        launchState?.let { state ->
                            navController.navigate(Screen.Editor.createRoute(state.fileName, state.projectName)) {
                                launchSingleTop = true
                                restoreState = false
                            }
                        }
                    },
                    onResumeDecline = { resumeHandled = true }
                )
            }
            composable(
                route = Screen.Preview.route,
                arguments = listOf(
                    navArgument("projectName") { nullable = true },
                    navArgument("fileName") { nullable = true },
                    navArgument("url") { nullable = true }
                )
            ) { backStackEntry ->
                val previewProjectName = backStackEntry.arguments?.getString("projectName")
                val previewFileName = backStackEntry.arguments?.getString("fileName")
                val previewUrl = backStackEntry.arguments?.getString("url")
                WebPreviewScreen(
                    projectName = previewProjectName,
                    fileName = previewFileName,
                    customUrl = previewUrl,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            // Phase 107.1 — the GUI display. The port arrives when the run
            // reaches Running; until then the surface says it is connecting.
            composable(
                route = Screen.Gui.route,
                arguments = listOf(navArgument("name") { nullable = true })
            ) { backStackEntry ->
                val guiName = backStackEntry.arguments?.getString("name")
                val guiRun by guiRunViewModel.state.collectAsState()
                val guiLog by guiRunViewModel.log.collectAsState()
                GuiDisplayScreen(
                    title = guiName,
                    port = (guiRun as? GuiRunState.Running)?.port ?: 0,
                    runState = guiRun,
                    log = guiLog,
                    onStop = { guiRunViewModel.stop() },
                    onClose = {
                        guiRunViewModel.stop()
                        navController.popBackStack()
                    },
                )
            }
            composable(Screen.Templates.route) {
                val context = LocalContext.current
                TemplatesScreen(
                    onUseTemplate = { fileName, code ->
                        val safe = FileNameUtils.sanitizeFileName(fileName)
                        if (safe != null) {
                            val manager = ProjectManager(context)
                            val project = manager.project("default")
                                ?: manager.createProject("default").getOrNull()
                            val target = project?.let { ProjectPathUtils.resolveInside(it.root, safe) }
                            if (target != null) {
                                runCatching {
                                    target.parentFile?.mkdirs()
                                    target.writeText(code)
                                }.onSuccess {
                                    CoroutineScope(Dispatchers.IO).launch {
                                        StatsManager(context).incrementFilesCreated()
                                    }
                                    navController.navigate(Screen.Editor.createRoute(safe, project.name)) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        // 46.2 device round — an instruction
                                        // ("open THIS template file"), so it
                                        // restores nothing: restoring saved
                                        // state could bring back a saved
                                        // editor entry with old arguments and
                                        // another project's session.
                                        restoreState = false
                                    }
                                }
                            }
                        }
                    }
                )
            }
            composable(Screen.Modules.route) {
                ModulesScreen(
                    onNavigateToTerminal = {
                        navController.navigate(Screen.Terminal.createRoute(null)) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            // Phase 44 device round 1: the Packages tab's
                            // "VIEW SETUP" must arrive at the terminal. With
                            // restoreState the previously saved sub-stack came
                            // back on top of it — an editor the user had opened
                            // earlier — which is what the owner reported.
                            restoreState = false
                        }
                    }
                )
            }
            composable(Screen.Settings.route) {
                SettingsScreen(
                    onNavigateToLogs = {
                        navController.navigate(Screen.Logs.route) {
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onNavigateToFeedback = { reportCrash ->
                        navController.navigate(Screen.Feedback.createRoute(reportCrash = reportCrash)) {
                            launchSingleTop = true
                        }
                    },
                    // Phase 49.2 — the exit prompt's second door (PART_49_2):
                    // the same dialog, on demand, for the devices whose home
                    // swipe never sends a back event. Not NOW state, no new
                    // dialog: the host's one exitPromptVisible flips.
                    onShowExitPrompt = { exitPromptVisible = true }
                )
            }
            composable(Screen.Logs.route) {
                LogsScreen(onNavigateBack = { navController.popBackStack() })
            }
            // Phase 41 follow-up — feedback's own screen (Settings → OPEN,
            // or the exit survey's SHARE EXPERIENCE with a rating).
            // Phase 42.3 — `crash=1` arrives from the crash overlay's
            // [Send a report]: both attachments pre-ticked.
            composable(
                route = Screen.Feedback.route,
                arguments = listOf(
                    navArgument("rating") { defaultValue = 0 },
                    navArgument("crash") { defaultValue = 0 }
                )
            ) { backStackEntry ->
                val rating = backStackEntry.arguments?.getInt("rating") ?: 0
                val crash = backStackEntry.arguments?.getInt("crash") ?: 0
                FeedbackScreen(
                    onNavigateBack = { navController.popBackStack() },
                    exitRating = rating,
                    initialReportCrash = crash == 1
                )
            }
            }
        }
    }
}

/**
 * Phase 105.1 — brings the user's own editor forward with its tabs, instead of
 * pushing a second one. The editor is usually still under the terminal; when it
 * is not, this is the Editor tab's own tap, and a page restored on top of it (a
 * preview) is closed, because the tapped line is in the editor.
 */
private fun NavController.showEditor() {
    if (popBackStack(Screen.Editor.route, inclusive = false)) return
    navigate(Screen.Editor.createRoute(null)) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    if (currentDestination?.route != Screen.Editor.route) {
        popBackStack(Screen.Editor.route, inclusive = false)
    }
}

/**
 * 2026-08-31 bottom bar: flat tabs with icon-over-label, the active tab in
 * primary color, muted grey otherwise — no M3 selection pill.
 *
 * Phase 56 left FOUR of them (Editor · Terminal · Packages · Settings): the
 * owner's own row was *“only removing the project option is ok”*, so the bar
 * stays and only Projects left it — the side panel's Navigation card opens that
 * screen now. Nothing else in this composable changed: the same one-lambda tab
 * tap. Installation never disables navigation.
 */
@Composable
private fun FlatBottomBar(
    screens: List<Screen>,
    currentDestination: NavDestination?,
    onNavigate: (Screen) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Keep the bar above the system navigation bar.
                .navigationBarsPadding()
        ) {
            screens.forEach { screen ->
                val selected = currentDestination?.hierarchy?.any {
                    it.route?.startsWith(screen.route.substringBefore("?")) == true
                } == true
                val activeColor = MaterialTheme.colorScheme.primary
                // Phase 40.5 — 0.65 measured 3.53:1 on the LIGHT nav bar; 0.8 is 6.86:1
                // dark and 5.23:1 light, so the labels stay readable in both themes.
                val idleColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                val tabColor = if (selected) activeColor else idleColor
                val onTabTap: () -> Unit = { onNavigate(screen) }
                val tabModifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onTabTap)
                    .padding(vertical = 7.dp)
                Column(
                    modifier = tabModifier,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box {
                        Icon(
                            screen.icon,
                            contentDescription = screen.title,
                            modifier = Modifier.size(24.dp),
                            tint = tabColor
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = screen.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = tabColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Phase 32.1 — the thin handle shown where the 5-tab bar would sit while the
 * bar is hidden in the editor. Tapping it, or swiping it up, reveals the bar
 * again (sticky until the user leaves the editor). The drag threshold lives
 * in the pure [NavBarPolicy], so the gesture's "did they mean it" test is
 * host-tested; this composable only converts px → dp and renders the handle.
 */
@Composable
private fun EditorNavRevealHandle(onReveal: () -> Unit) {
    val density = LocalDensity.current
    var dragDy by remember { mutableStateOf(0f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragDy = 0f },
                    onDragEnd = {
                        val totalDragDp = dragDy / density.density
                        if (NavBarPolicy.revealOnSwipe(totalDragDp)) onReveal()
                        dragDy = 0f
                    },
                    onVerticalDrag = { change, dragAmount ->
                        dragDy += dragAmount
                        change.consume()
                    }
                )
            }
            .clickable(onClick = onReveal),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 4.dp)
                    .background(
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        RoundedCornerShape(2.dp)
                    )
            )
            Spacer(Modifier.height(4.dp))
            Text(
                // Phase 60 — one word, one resource: the tab row's own reveal
                // strip says the same thing, and the two must never drift.
                text = stringResource(R.string.tab_show),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
