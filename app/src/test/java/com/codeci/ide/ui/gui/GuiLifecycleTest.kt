package com.codeci.ide.ui.gui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 107.2 — the run's shape as data: loopback-only server arguments, the
 * DISPLAY environment, a free display number, the port wait, and what RUN ▶
 * needs before it may offer GUI mode.
 */
class GuiLifecycleTest {

    @Test
    fun `the server listens on loopback only, with no password and no X over TCP`() {
        val args = GuiLaunchPolicy.serverArgs(displayNumber = 1, width = 720, height = 1333)
        assertEquals(":1", args.first())
        assertTrue(args.contains("-localhost"))
        assertEquals(listOf("-nolisten", "tcp"), args.dropWhile { it != "-nolisten" }.take(2))
        assertEquals(listOf("-securitytypes", "None"), args.dropWhile { it != "-securitytypes" }.take(2))
        assertEquals(listOf("-rfbport", "5901"), args.dropWhile { it != "-rfbport" }.take(2))
        assertEquals(listOf("-geometry", "720x1333"), args.dropWhile { it != "-geometry" }.take(2))
        assertEquals(listOf("-depth", "24"), args.dropWhile { it != "-depth" }.take(2))
        assertTrue(args.contains("-ac"))
        // Nothing in the line names an interface, a password or a public port.
        assertFalse(args.any { it.contains("-interface") || it.contains("-password") || it.contains("0.0.0.0") })
    }

    @Test
    fun `the script runs with DISPLAY set and the shell environment intact`() {
        val env = GuiLaunchPolicy.clientEnv(mapOf("PATH" to "/bin", "HOME" to "/home"), displayNumber = 3)
        assertEquals(":3", env["DISPLAY"])
        assertEquals("/bin", env["PATH"])
        assertEquals("/home", env["HOME"])
    }

    @Test
    fun `the framebuffer is the phone's screen divided by the touch scale`() {
        // 1080x2000 px screen → 720x1333: a 96-dpi Tk widget lands 1.5x larger.
        assertEquals(720 to 1333, GuiLaunchPolicy.geometryFor(1080, 2000))
        // A 1440x2560 framebuffer would be too tall: the 1600 ceiling scales it to 900x1600.
        assertEquals(900 to 1600, GuiLaunchPolicy.geometryFor(2160, 3840))
        // Tiny views never go below the floor; huge ones never above the ceiling.
        val tiny = GuiLaunchPolicy.geometryFor(100, 100)
        assertTrue(tiny.first >= GuiLaunchPolicy.MIN_EDGE && tiny.second >= GuiLaunchPolicy.MIN_EDGE)
        val huge = GuiLaunchPolicy.geometryFor(4000, 8000)
        assertTrue(huge.first <= GuiLaunchPolicy.MAX_WIDTH && huge.second <= GuiLaunchPolicy.MAX_HEIGHT)
        assertEquals(720 to 1280, GuiLaunchPolicy.geometryFor(0, 0))
    }

    @Test
    fun `a plan ties the port to the display number`() {
        val plan = GuiLaunchPolicy.plan(2, 1080, 2000, mapOf("PATH" to "/bin"))
        assertEquals(2, plan.displayNumber)
        assertEquals(5902, plan.rfbPort)
        assertEquals(720, plan.width)
        assertEquals(1333, plan.height)
        assertEquals(":2", plan.serverArgs.first())
        assertEquals(":2", plan.clientEnv["DISPLAY"])
        assertEquals("/bin", plan.clientEnv["PATH"])
    }

    @Test
    fun `the display number is the first free one, sockets and locks alike`() {
        assertEquals(1, GuiDisplayNumber.firstFree(emptyList()))
        assertEquals(2, GuiDisplayNumber.firstFree(listOf("X1", ".X0-lock", "X7")))
        assertEquals(3, GuiDisplayNumber.firstFree(listOf(".X1-lock", "X2", "other.txt", ".X11-unix")))
        // Every number taken: start over rather than fail.
        assertEquals(1, GuiDisplayNumber.firstFree((1..99).map { "X$it" }))
        assertEquals(42, GuiDisplayNumber.number(".X42-lock"))
        assertEquals(7, GuiDisplayNumber.number("X7"))
        assertEquals(null, GuiDisplayNumber.number("X"))
        assertEquals(null, GuiDisplayNumber.number("X11-unix"))
    }

    @Test
    fun `the port wait polls until the server answers or the timeout passes`() {
        var now = 0L
        var ready = false
        val sleeps = mutableListOf<Long>()
        val clock = { now }
        // The server comes up on the third probe.
        var probes = 0
        val probe: (Int) -> Boolean = { port ->
            probes++
            assertEquals(5901, port)
            probes >= 3
        }
        val ok = GuiServerWait.awaitPort(5901, timeoutMs = 5_000, isReady = probe,
            sleep = { ms -> sleeps += ms; now += ms * 1_000_000 }, clock = clock)
        assertTrue(ok)
        assertEquals(3, probes)
        assertEquals(2, sleeps.size)
        assertEquals(listOf(100L, 100L), sleeps)

        // Never ready: exactly timeoutMs of polling, then false.
        now = 0
        val slow = GuiServerWait.awaitPort(1, timeoutMs = 1_000, isReady = { false },
            sleep = { ms -> now += ms * 1_000_000 }, clock = clock)
        assertFalse(slow)
        assertEquals(1_000_000_000L, now)
    }

    @Test
    fun `a throwing probe is not a failure of the wait`() {
        var calls = 0
        val ok = GuiServerWait.awaitPort(1, timeoutMs = 10, isReady = {
            calls++
            if (calls == 1) throw IllegalStateException("not yet") else true
        }, sleep = {}, clock = { 0L })
        assertTrue(ok)
        assertEquals(2, calls)
    }

    @Test
    fun `GUI mode needs both the server and tkinter`() {
        assertEquals(GuiReadiness.READY, GuiAvailability.check(xvncInstalled = true, tkInstalled = true))
        assertEquals(GuiReadiness.NEEDS_XVNC, GuiAvailability.check(xvncInstalled = false, tkInstalled = true))
        assertEquals(GuiReadiness.NEEDS_XVNC, GuiAvailability.check(xvncInstalled = false, tkInstalled = false))
        assertEquals(GuiReadiness.NEEDS_TKINTER, GuiAvailability.check(xvncInstalled = true, tkInstalled = false))
    }

    @Test
    fun `the offer is asked once per file and the answer is remembered`() {
        var remembered: Map<String, Boolean> = emptyMap()
        assertTrue(GuiOfferPolicy.shouldAsk(remembered, "p/main.py"))
        remembered = GuiOfferPolicy.remember(remembered, "p/main.py", useGui = true)
        assertFalse(GuiOfferPolicy.shouldAsk(remembered, "p/main.py"))
        assertEquals(true, remembered["p/main.py"])
        // Another file is a fresh question; a changed answer replaces the old one.
        assertTrue(GuiOfferPolicy.shouldAsk(remembered, "p/other.py"))
        remembered = GuiOfferPolicy.remember(remembered, "p/main.py", useGui = false)
        assertEquals(false, remembered["p/main.py"])
    }

    @Test
    fun `the endpoint refuses anything but loopback before a socket opens`() {
        assertEquals(RfbEndpoint("127.0.0.1", 5901), RfbBindPolicy.endpointForDisplay(1))
        assertEquals(5901, RfbBindPolicy.rfbPortForDisplay(1))
        assertTrue(RfbBindPolicy.isLoopback("localhost"))
        assertTrue(RfbBindPolicy.isLoopback("::1"))
        assertFalse(RfbBindPolicy.isLoopback("192.168.1.2"))
        assertFalse(RfbBindPolicy.isLoopback("0.0.0.0"))
        assertFalse(RfbBindPolicy.isLoopback("codec.example"))
        for (bad in listOf("192.168.1.2", "0.0.0.0", "example.com")) {
            try {
                RfbEndpoint(bad, 5901)
                throw AssertionError("$bad was accepted")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.contains("loopback only"))
            }
        }
        try {
            RfbEndpoint("127.0.0.1", 0)
            throw AssertionError("port 0 was accepted")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("port"))
        }
    }
}
