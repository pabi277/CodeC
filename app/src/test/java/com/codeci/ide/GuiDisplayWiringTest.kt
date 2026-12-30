package com.codeci.ide

import com.codeci.ide.ui.gui.RfbWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 107.1 / 107.3 — the display surface is wiring over the policies, not
 * a second implementation of them (source pins, house §6).
 *
 * - touch coordinates reach the client only through [com.codeci.ide.ui.gui.PointerMapping];
 * - the fit comes from [com.codeci.ide.ui.gui.DisplayScale], recomputed per view size;
 * - the keyboard's text goes through the IME policy and the keysym table;
 * - the only endpoint the app ever opens is loopback;
 * - Back is the router's.
 */
class GuiDisplayWiringTest {
    private val base = "app/src/main/java/com/codeci/ide/ui"
    private fun raw(path: String) = RepoFiles.mainSource("$base/$path").readText()
    private fun code(path: String) = RepoFiles.codeOnly(raw(path))

    private val screen get() = code("screens/GuiDisplayScreen.kt")

    @Test
    fun `touch reaches the client only through the pointer policy`() {
        val s = screen
        assertTrue(s.contains("val fit: DisplayFit = remember(viewSize, fbWidth, fbHeight, sharpScale) {"))
        assertTrue(s.contains("DisplayScale.fit("))
        assertTrue(s.contains("PointerMapping.toFramebuffer(fit, down.position.x, down.position.y)"))
        assertTrue(Regex("PointerMapping\\.clampToFramebuffer\\(fit,").findAll(s).count() >= 2)
        // Every pointer write takes a policy point, never a raw view coordinate.
        assertFalse(Regex("viewModel\\.pointer\\([^)]*\\.(position)").containsMatchIn(s))
        assertTrue(Regex("viewModel\\.pointer\\(").findAll(s).count() >= 4)
        // The first-pointer rule is in the gesture.
        assertTrue(s.contains("if (!tracker.begin(down.id.value)) {"))
        // A rotation recomputes the fit and asks for every pixel again.
        assertTrue(s.contains("LaunchedEffect(viewSize) {"))
        assertTrue(s.contains("viewModel.requestFullUpdate()"))
    }

    @Test
    fun `back is the router's and leaving ends the run`() {
        val s = screen
        assertEquals(1, Regex("\\bBackHandler\\s*\\(").findAll(s).count())
        assertTrue(s.contains("BackHandler(enabled = imeDp <= 0f)"))
        assertTrue(s.contains("BackRouter.decide(BackState(canPopRoute = true, keyboardVisible = false))"))
        assertTrue(s.contains("BackAction.PopRoute -> onClose()"))
    }

    @Test
    fun `the keyboard button is the policy's toggle`() {
        val s = screen
        assertTrue(s.contains("keyboard = GuiKeyboardPolicy.onToggle(keyboard)"))
        assertTrue(s.contains("if (keyboard.shown) keyView?.showIme() else keyView?.hideIme()"))
        // Committed keys are keysyms, never raw text.
        assertTrue(s.contains("actions.forEach { viewModel.key(it.keysym, it.down) }"))
    }

    @Test
    fun `the IME view forwards through the policy and never types a composing word`() {
        val v = code("gui/GuiKeyView.kt")
        assertTrue(v.contains("GuiImePolicy.onCommitText(text)"))
        assertTrue(v.contains("GuiImePolicy.onKeyEvent(event.keyCode, event.unicodeChar)"))
        assertTrue(v.contains("GuiImePolicy.onDeleteSurroundingText(beforeLength)"))
        val composing = v.substringAfter("override fun setComposingText").substringBefore("override fun finishComposingText")
        assertFalse("a composing update must not send keys", composing.contains("onKeys("))
        assertTrue(v.contains("InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD"))
    }

    @Test
    fun `the viewer opens loopback only`() {
        val vm = code("viewmodels/GuiDisplayViewModel.kt")
        assertTrue(vm.contains("val endpoint = RfbEndpoint(RfbBindPolicy.LOOPBACK_HOST, port)"))
        assertTrue(vm.contains("client?.requestUpdate(incremental = false)"))
        // Nowhere in the app is an endpoint built from any other host.
        val sources = RepoFiles.mainKotlinSources()
        val offenders = sources.filter { file ->
            val text = file.readText()
            Regex("RfbEndpoint\\(").findAll(text).any { match ->
                val tail = text.substring(match.range.last() + 1, minOf(text.length, match.range.last() + 80))
                !tail.contains("RfbBindPolicy.LOOPBACK_HOST") && !tail.contains("endpointForDisplay") &&
                    !file.name.endsWith("RfbEndpoint.kt")
            }
        }
        assertTrue("non-loopback endpoint: ${offenders.map { it.name }}", offenders.isEmpty())
    }

    @Test
    fun `the display route carries a title, never the port`() {
        val nav = raw("navigation/Screen.kt")
        assertTrue(nav.contains("object Gui : Screen(\"gui?name={name}\", \"GUI\""))
        val route = nav.substringAfter("object Gui : Screen(").substringBefore(")")
        assertFalse(route.contains("port"))
    }

    @Test
    fun `the client decodes only what it asked the server for`() {
        val client = code("gui/RfbClient.kt")
        assertTrue(client.contains("write(RfbWire.setPixelFormat())"))
        assertTrue(client.contains("write(RfbWire.setEncodings())"))
        assertTrue(client.contains("if (header.encoding != RfbWire.ENCODING_RAW) {"))
        assertEquals("no other pixel format is ever decoded", 1,
            Regex("RfbWire\\.CLIENT_PIXEL_FORMAT").findAll(client).count())
        assertTrue(client.contains("fb.setRawRect(header, scratch, 0, RfbWire.CLIENT_PIXEL_FORMAT)"))
    }
}
