package com.codeci.ide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 107.2 — the offer, the run and the reap are wired through the
 * policies, and the lifecycle laws hold in the source (house §6 pins).
 */
class GuiOrchestrationWiringTest {
    private val base = "app/src/main/java/com/codeci/ide/ui"
    private fun raw(path: String) = RepoFiles.mainSource("$base/$path").readText()
    private fun code(path: String) = RepoFiles.codeOnly(raw(path))

    private val editorVm get() = raw("viewmodels/EditorViewModel.kt")
    private val runVm get() = raw("viewmodels/GuiRunViewModel.kt")

    @Test
    fun `the editor detects the script before anything starts, in both run paths`() {
        val vm = editorVm
        // The definition plus one call per RUN ▶ path (project file, scratch file).
        val calls = Regex("offerGuiRun\\(").findAll(vm).count()
        assertEquals(3, calls)
        assertTrue(vm.contains("val detection = GuiScriptDetector.detect(text, displayName)"))
        assertTrue(vm.contains("if (!detection.isGui) return false"))
        // Both call sites sit in the Python branch of an Execute decision.
        val project = vm.substringAfter("is RunDecision.Execute -> {").substringBefore("is RunDecision.Execute -> {").isEmpty()
        val executeBranches = vm.split("is RunDecision.Execute -> {").drop(1)
        assertEquals(2, executeBranches.size)
        for (branch in executeBranches) {
            val head = branch.substringBefore("offerGuiRun(")
            assertTrue("every Execute branch gates the offer on Python and the suppression flag",
                head.contains("decision.profile.displayName == \"Python\" && !suppressGui"))
        }
        // The offer is a prompt: nothing starts until the user answers.
        assertTrue(vm.contains("_guiOffer.value = offer"))
        assertTrue(vm.contains("val guiOffer: StateFlow<GuiOffer?> = _guiOffer.asStateFlow()"))
    }

    @Test
    fun `the answers are remembered per file and the declined run replays headless`() {
        val vm = editorVm
        assertTrue(vm.contains("GuiOfferPolicy.remember(guiChoiceByPath, offer.path, useGui = true)"))
        assertTrue(vm.contains("GuiOfferPolicy.remember(guiChoiceByPath, offer.path, useGui = false)"))
        assertTrue(vm.contains("guiSuppressedOnce = true"))
        assertTrue(vm.contains("runFile(context, offer.target)"))
        assertTrue(vm.contains("fun cancelGuiOffer() {"))
        assertTrue(vm.contains("guiRunHandler?.invoke("))
        // A phone without the server or tkinter runs as before, with one sentence.
        assertTrue(vm.contains("if (readiness != GuiReadiness.READY) {"))
        assertTrue(vm.contains("R.string.gui_needs_xvnc else R.string.gui_needs_tkinter"))
        assertFalse("no silent GUI switch", vm.contains("_guiOffer.value = null\n        startGuiRun(offer)\n        return true\n    }\n\n    private fun startGuiRun"))
    }

    @Test
    fun `the editor screen asks with two buttons and routes the run to the activity`() {
        val s = raw("screens/EditorScreen.kt")
        assertTrue(s.contains("viewModel.setGuiRunHandler { request -> openGuiRunState.value(request) }"))
        assertTrue(s.contains("onGuiRun: (GuiRunRequest) -> Unit = {},"))
        assertTrue(s.contains("installPrompt != null || runChooserDefault != null || guiOffer != null"))
        assertTrue(s.contains("onDismissRequest = { viewModel.cancelGuiOffer() }"))
        assertTrue(s.contains("TextButton(onClick = { viewModel.confirmGuiRun() })"))
        assertTrue(s.contains("TextButton(onClick = { viewModel.declineGuiRun(context) })"))
        val strings = RepoFiles.mainSource("app/src/main/res/values/strings.xml").readText()
        for (key in listOf("gui_offer_title", "gui_offer_text", "gui_offer_yes", "gui_offer_no", "gui_needs_xvnc", "gui_needs_tkinter", "gui_title")) {
            assertTrue("strings.xml lacks $key", strings.contains("name=\"$key\""))
            assertTrue("$key is never shown", s.contains("R.string.$key") || raw("screens/GuiDisplayScreen.kt").contains("R.string.$key") ||
                raw("viewmodels/EditorViewModel.kt").contains("R.string.$key"))
        }
    }

    @Test
    fun `the activity owns the run and the display screen reads it`() {
        val main = RepoFiles.mainSource("app/src/main/java/com/codeci/ide/MainActivity.kt").readText()
        assertTrue(main.contains("val guiRunViewModel: GuiRunViewModel = viewModel(viewModelStoreOwner = activity)"))
        assertTrue(main.contains("onGuiRun = { request ->"))
        assertTrue(main.contains("guiRunViewModel.start(request)"))
        assertTrue(main.contains("navController.navigate(Screen.Gui.createRoute(request.title))"))
        assertTrue(main.contains("route = Screen.Gui.route"))
        assertTrue(main.contains("port = (guiRun as? GuiRunState.Running)?.port ?: 0"))
        assertTrue(main.contains("onStop = { guiRunViewModel.stop() }"))
        assertTrue(main.contains("onClose = {\n                        guiRunViewModel.stop()\n                        navController.popBackStack()\n                    }"))
    }

    @Test
    fun `the server is launched directly, loopback-bound, and reaped in a finally`() {
        val vm = runVm
        // Direct ProcessBuilder: the handle is the server itself, so destroy() reaches it.
        assertTrue(vm.contains("ProcessBuilder(listOf(xvncFile.absolutePath) + plan.serverArgs)"))
        assertFalse("no shell wrapper around the display server", vm.contains("\"-c\""))
        assertTrue(vm.contains("GuiLaunchPolicy.plan(display, metrics.widthPixels, metrics.heightPixels, prepared.env)"))
        assertTrue(vm.contains("GuiDisplayNumber.firstFree(taken)"))
        assertTrue(vm.contains("GuiServerWait.awaitPort("))
        assertTrue(vm.contains("isReady = GuiServerWait::portIsOpen"))
        assertTrue(vm.contains("} finally {\n                reap(app)"))
        assertTrue(vm.contains("RunForegroundService.stopCallback = { stop() }"))
        assertTrue(vm.contains("RunForegroundService.start(app,"))
        assertTrue(vm.contains("RunForegroundService.stop(app)"))
        assertTrue(vm.contains("getMethod(\"destroyForcibly\")"))
        // The script sees DISPLAY through the plan's environment, nothing else.
        assertTrue(vm.contains("environment = plan.clientEnv"))
        // The server's heartbeat ends the script when the display dies.
        assertTrue(vm.contains("val exit = exitOf(server)"))
        assertTrue(vm.contains("end(request.title, app.getString(com.codeci.ide.R.string.gui_run_display_ended, exit))"))
        assertTrue(vm.contains("override fun onCleared() {\n        stop()"))
    }

    @Test
    fun `the server arguments are the policy's, once`() {
        val policy = raw("gui/GuiLaunchPolicy.kt")
        val args = policy.substringAfter("fun serverArgs(").substringBefore("fun clientEnv(")
        assertTrue(args.contains("\"-localhost\""))
        assertTrue(args.contains("\"-nolisten\", \"tcp\""))
        assertTrue(args.contains("\"-securitytypes\", \"None\""))
        assertTrue(args.contains("\"-rfbport\""))
        // The runner writes no flags of its own.
        assertFalse(runVm.contains("-localhost"))
    }

    @Test
    fun `a GUI run raises the same foreground service as every long run`() {
        val services = RepoFiles.mainKotlinSources().filter { it.readText().contains(": Service()") }
        assertEquals("no second service type for the GUI run", listOf("RunForegroundService.kt", "TerminalForegroundService.kt"),
            services.map { it.name }.sorted())
    }
}
