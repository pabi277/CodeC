package com.codeci.ide

import com.codeci.ide.ui.modules.CardFace
import com.codeci.ide.ui.modules.CardTruth
import com.codeci.ide.ui.modules.InstallOutcome
import com.codeci.ide.ui.modules.InstallOutcomes
import com.codeci.ide.ui.modules.InstallRun
import com.codeci.ide.ui.modules.InstallSets
import com.codeci.ide.ui.modules.PackageCatalog
import com.codeci.ide.ui.modules.PackageDisk
import com.codeci.ide.ui.modules.PackageItem
import com.codeci.ide.ui.modules.PackagesState
import com.codeci.ide.ui.modules.PkgResult
import com.codeci.ide.ui.modules.ProbeLedger
import com.codeci.ide.ui.modules.ProbeRecord
import com.codeci.ide.ui.modules.RootFacts
import com.codeci.ide.ui.modules.RootSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 106.2: sets install in order, a ✓ is earned, and a retry touches only what is broken. */
class InstallSetTest {

    private fun card(id: String) = PackageCatalog.ALL_PACKAGES.first { it.id == id }
    private val node = card("nodejs")
    private val tsServer = PackageCatalog.ALL_PACKAGES.first { it.binary == "typescript-language-server" }

    private fun there(stamp: String, written: String = stamp) =
        RootFacts(present = true, executable = true, stamp = stamp, recorded = true, written = written)

    private fun ok(stamp: String?) = ProbeRecord(passed = true, stamp = stamp, atSec = 1)
    private fun bad(stamp: String?) = ProbeRecord(passed = false, stamp = stamp, atSec = 1)

    private val nodeKey = "nodejs/node"
    private val npmKey = "npm/npm"

    /** What the screen does every second and a half. */
    private fun PackagesState.look(facts: Map<String, RootFacts>, result: PkgResult?, now: Long) =
        observed(facts, now) { run ->
            InstallOutcomes.decide(
                InstallSets.pkgTargets(run), run.startedAtSec, InstallSets.landed(run, facts, result), result
            )
        }

    private fun stateWith(item: PackageItem, facts: Map<String, RootFacts> = emptyMap()) =
        PackagesState(loaded = true, cards = listOf(item), facts = facts)

    // ---- order and progress ----------------------------------------------------

    @Test
    fun `Node is nodejs and then npm`() {
        assertEquals(listOf("nodejs", "npm"), node.roots.map { it.name })
        val s = stateWith(node).starting(node, 100)
        assertEquals("pkg install -y nodejs && pkg install -y npm", InstallSets.fixCommand(s.runs.getValue("nodejs").roots, s.facts))
    }

    @Test
    fun `each root reports its own end and the check comes before the tick`() {
        var s = stateWith(node).starting(node, 100)
        assertEquals("nodejs", s.runs.getValue("nodejs").current?.name)

        s = s.look(emptyMap(), null, 110)
        assertEquals(0, s.runs.getValue("nodejs").index)

        val half = mapOf(nodeKey to there("n1"))
        s = s.look(half, PkgResult(120, "install", 0, listOf("nodejs")), 121)
        assertEquals("npm", s.runs.getValue("nodejs").current?.name)
        assertTrue(s.busy)
        assertTrue("nothing is checked half-way", s.checking.isEmpty())

        val full = half + (npmKey to there("p1"))
        s = s.look(full, PkgResult(130, "install", 0, listOf("npm")), 131)
        assertEquals(InstallOutcome.INSTALLED, s.runs.getValue("nodejs").outcome)
        assertEquals(setOf(nodeKey, npmKey), s.checking)
        assertNull("not announced before it was run", s.toAnnounce())
        assertEquals(CardFace.UNCHECKED, s.statusOf(node).face)

        s = s.checked(node.roots[0], ok("n1"))
        assertEquals("one probe is not both", CardFace.UNCHECKED, s.statusOf(node).face)
        assertNull(s.toAnnounce())
        s = s.checked(node.roots[1], ok("p1"))
        assertEquals(CardFace.VERIFIED, s.statusOf(node).face)
        assertEquals("nodejs", s.toAnnounce()?.itemId)
        assertNull("once", s.announced("nodejs").toAnnounce())
    }

    @Test
    fun `an install that finished while the user was in the Terminal is still understood`() {
        // pkg keeps one line: by the time the screen looks again it is npm's.
        var s = stateWith(node).starting(node, 100)
        val full = mapOf(nodeKey to there("n1"), npmKey to there("p1"))
        val last = PkgResult(130, "install", 0, listOf("npm"))
        s = s.look(full, last, 200).look(full, last, 202)
        assertEquals(InstallOutcome.INSTALLED, s.runs.getValue("nodejs").outcome)
    }

    @Test
    fun `another command's line does not hide an install that worked`() {
        val git = card("git")
        val s = stateWith(git).starting(git, 100)
        val other = PkgResult(150, "install", 0, listOf("tree"))
        assertEquals(InstallOutcome.INSTALLED, s.look(mapOf("git/git" to there("g1")), other, 200).runs.getValue("git").outcome)
        assertTrue(s.look(emptyMap(), other, 200).runs.getValue("git").active)
    }

    // ---- partial failure and retry ---------------------------------------------

    @Test
    fun `when npm fails the card names npm and a retry installs only npm`() {
        var s = stateWith(node).starting(node, 100)
        val half = mapOf(nodeKey to there("n1"))
        val failed = PkgResult(130, "install", 100, listOf("npm"))
        s = s.look(half, failed, 131).look(half, failed, 133)
        val run = s.runs.getValue("nodejs")
        assertEquals(InstallOutcome.FAILED, run.outcome)
        assertEquals("npm", run.stoppedAt?.name)
        assertEquals("what did arrive is checked", setOf(nodeKey), s.checking)
        val status = s.statusOf(node)
        assertEquals(CardFace.INCOMPLETE, status.face)
        assertEquals(listOf("npm"), status.about.map { it.name })

        val again = s.starting(node, 200)
        assertEquals("pkg install -y npm", InstallSets.fixCommand(again.runs.getValue("nodejs").roots, again.facts))
    }

    @Test
    fun `when nodejs fails npm was never started`() {
        val s = stateWith(node).starting(node, 100).look(emptyMap(), PkgResult(120, "install", 100, listOf("nodejs")), 121)
        assertEquals("nodejs", s.runs.getValue("nodejs").stoppedAt?.name)
        assertEquals(CardFace.AVAILABLE, s.statusOf(node).face)
        assertFalse(s.busy)
    }

    @Test
    fun `a stale result cannot end a new install`() {
        val s = stateWith(node).starting(node, 500)
        assertTrue(s.look(emptyMap(), PkgResult(499, "install", 100, listOf("nodejs")), 501).busy)
    }

    // ---- the tick ----------------------------------------------------------------

    @Test
    fun `breaking one root's program flips the card and names that root`() {
        val facts = mapOf(nodeKey to there("n1"), npmKey to there("p1"))
        var s = stateWith(node, facts).copy(records = mapOf(nodeKey to ok("n1"), npmKey to ok("p1")))
        assertEquals(CardFace.VERIFIED, s.statusOf(node).face)

        // The file changed: the old verdict is about a file that is no longer there.
        s = s.copy(facts = facts + (npmKey to there("p2")))
        assertEquals(CardFace.UNCHECKED, s.statusOf(node).face)
        // The refresh ran it, and it did not run.
        s = s.checked(node.roots[1], bad("p2"))
        val status = s.statusOf(node)
        assertEquals(CardFace.FAILED, status.face)
        assertEquals(listOf("npm"), status.about.map { it.name })

        val retry = s.starting(node, 300)
        assertEquals("pkg install -y --reinstall npm", InstallSets.fixCommand(retry.runs.getValue("nodejs").roots, retry.facts))
        assertFalse("a repair is not a first install", retry.runs.getValue("nodejs").fresh)
    }

    @Test
    fun `a program that cannot be executed needs no check to be called broken`() {
        val facts = mapOf(nodeKey to there("n1"), npmKey to RootFacts(present = true, stamp = "p1", recorded = true))
        assertEquals(CardFace.FAILED, CardTruth.of(node.roots, facts, mapOf(nodeKey to ok("n1"))).face)
    }

    @Test
    fun `a repair waits for pkg, because the file was there all along`() {
        val facts = mapOf(nodeKey to there("n1"), npmKey to there("p1"))
        val s = stateWith(node, facts).copy(records = mapOf(nodeKey to ok("n1"), npmKey to bad("p1"))).starting(node, 300)
        assertTrue(s.look(facts, null, 301).busy)
        assertTrue(s.look(facts, PkgResult(290, "install", 0, listOf("npm")), 301).busy)
        val done = s.look(facts, PkgResult(310, "install", 0, listOf("npm")), 311)
        assertFalse(done.busy)
        assertEquals("same version, same stamp: it is run again all the same", setOf(npmKey), done.checking)
    }

    @Test
    fun `REINSTALL on a good card puts the whole set back`() {
        val facts = mapOf(nodeKey to there("n1"), npmKey to there("p1"))
        val s = stateWith(node, facts).copy(records = mapOf(nodeKey to ok("n1"), npmKey to ok("p1"))).starting(node, 300)
        assertEquals(
            "pkg install -y --reinstall nodejs && pkg install -y --reinstall npm",
            InstallSets.fixCommand(s.runs.getValue("nodejs").roots, s.facts),
        )
    }

    @Test
    fun `a probe result is a function of the root and the run result`() {
        val facts = there("n1")
        assertTrue(ProbeRecord.of(facts, 0, timedOut = false, atSec = 5).passed)
        assertFalse(ProbeRecord.of(facts, 1, timedOut = false, atSec = 5).passed)
        assertFalse(ProbeRecord.of(facts, 0, timedOut = true, atSec = 5).passed)
        assertFalse(ProbeRecord.of(facts, null, timedOut = false, atSec = 5).passed)
    }

    @Test
    fun `every card has one probe per root, aimed at CodeC's own program`() {
        for (item in PackageCatalog.ALL_PACKAGES) for (root in item.roots) {
            assertTrue("${item.id}: ${root.probe}", root.probe.startsWith("\"\$PREFIX/bin/${root.binary}\" ") || root.probe.startsWith("\"\$TCC_BIN\" "))
        }
        assertEquals(RootSource.BUILT_IN, card("tcc").roots.single().source)
    }

    // ---- language servers --------------------------------------------------------

    @Test
    fun `a tool is finished when its program is new, and its installer is not judged`() {
        val key = tsServer.roots.last().key
        var s = stateWith(tsServer).starting(tsServer, 100)
        assertEquals(2, s.runs.getValue(tsServer.id).roots.size)
        val npm = mapOf(npmKey to there("p1"))
        s = s.look(npm, PkgResult(110, "install", 0, listOf("npm")), 111)
        assertEquals(1, s.runs.getValue(tsServer.id).index)
        val both = npm + (key to RootFacts(true, true, "t1", written = "w1"))
        s = s.look(both, PkgResult(110, "install", 0, listOf("npm")), 140)
        assertEquals(setOf(key), s.checking)
        s = s.checked(tsServer.roots.last(), ok("t1"))
        assertEquals(CardFace.VERIFIED, s.statusOf(tsServer).face)
        // npm gone or broken: the server that runs still runs.
        assertEquals(CardFace.VERIFIED, s.copy(facts = both - npmKey).statusOf(tsServer).face)

        // Reinstalled: npm keeps the packed date, so only `written` moves.
        val again = s.copy(facts = both).starting(tsServer, 200)
        assertEquals("npm install -g --force typescript typescript-language-server", InstallSets.fixCommand(again.runs.getValue(tsServer.id).roots, both))
        assertTrue(again.look(both, null, 210).busy)
        assertFalse(again.look(npm + (key to RootFacts(true, true, "t1", written = "w2")), null, 210).busy)
    }

    @Test
    fun `a retry on CSS clears the broken package first and checks its two neighbours`() {
        val servers = listOf("html", "css", "json").map { card("intellisense-$it-vscode") }
        val (html, css, json) = servers.map { it.roots.last() }
        fun disk(written: String) = mapOf(npmKey to there("p1")) +
            listOf(html, css, json).associate { it.key to RootFacts(true, true, "s$written", written = written) }

        // The phone as it is: the old package, HTML runs, the other two do not.
        val old = disk("1")
        val before = PackagesState(
            loaded = true, cards = servers + node, facts = old,
            records = mapOf(html.key to ok("s1"), css.key to bad("s1"), json.key to bad("s1"), npmKey to ok("p1")),
        )
        assertEquals(CardFace.FAILED, before.statusOf(servers[1]).face)
        var s = before.starting(servers[1], 100)
        assertEquals(
            "npm cache add vscode-langservers-extracted && " +
                "npm uninstall -g @zed-industries/vscode-langservers-extracted && " +
                "npm install -g --force vscode-langservers-extracted",
            InstallSets.fixCommand(s.runs.getValue(servers[1].id).roots, s.facts),
        )

        // Between the two npm steps the programs are gone: not the end of the install.
        s = s.look(mapOf(npmKey to there("p1")), null, 110)
        assertTrue(s.busy)
        s = s.look(disk("2"), null, 130)
        assertFalse(s.busy)
        assertEquals("all three programs were replaced; npm was not", setOf(html.key, css.key, json.key), s.checking)
        for (root in listOf(html, css, json)) s = s.checked(root, ok("s2"))
        for (card in servers) assertEquals(card.id, CardFace.VERIFIED, s.statusOf(card).face)
    }

    @Test
    fun `a manual refresh frees a tool install that failed in silence`() {
        val tool = tsServer.roots.last()
        val run = InstallRun(tsServer.id, listOf(tool), startedAtSec = 100)
        assertFalse(InstallSets.endedByRefresh(run, null, 130))
        assertTrue(InstallSets.endedByRefresh(run, null, 200))
        val pkgRun = InstallRun("git", card("git").roots, startedAtSec = 100)
        assertFalse("pkg reports its own end", InstallSets.endedByRefresh(pkgRun, null, 900))
        assertTrue(InstallSets.endedByRefresh(pkgRun, PkgResult(200, "install", 0, listOf("tree")), 900))
    }

    // ---- removing ----------------------------------------------------------------

    @Test
    fun `uninstall names the real packages, last one first`() {
        assertEquals("pkg uninstall -y npm && pkg uninstall -y nodejs", InstallSets.removeCommand(node.roots))
        assertEquals("pkg uninstall -y lua54", InstallSets.removeCommand(card("lua54").roots))
        assertEquals("npm uninstall -g typescript typescript-language-server", InstallSets.removeCommand(tsServer.roots))
        assertEquals(
            "whichever of the two packages the phone has",
            "npm uninstall -g vscode-langservers-extracted @zed-industries/vscode-langservers-extracted",
            InstallSets.removeCommand(card("intellisense-css-vscode").roots),
        )
        for (id in listOf("bash", "coreutils", "curl", "tcc")) assertNull(id, InstallSets.removeCommand(card(id).roots))
    }

    @Test
    fun `the card follows an uninstall`() {
        val facts = mapOf(nodeKey to there("n1"), npmKey to there("p1"))
        var s = stateWith(node, facts).removing(node, 100)
        s = s.look(facts, null, 102)
        assertTrue(s.busy)
        s = s.look(emptyMap(), null, 110)
        assertFalse(s.busy)
        assertEquals(CardFace.AVAILABLE, s.statusOf(node).face)
    }

    // ---- the disk ------------------------------------------------------------------

    @Test
    fun `installed means installed in that package's own stanza`() {
        val status = """
            Package: nodejs
            Status: deinstall ok config-files

            Package: npm
            Status: install ok unpacked

            Package: git
            Status: install ok installed
            Version: 2.55.0
        """.trimIndent()
        assertEquals(setOf("git"), PackageDisk.installedPackages(status))
        assertEquals(emptySet<String>(), PackageDisk.installedPackages(""))
    }

    @Test
    fun `facts and verdicts survive on disk`() {
        val prefix = File(System.getProperty("java.io.tmpdir"), "codec-truth-${System.nanoTime()}")
        try {
            val bin = File(prefix, "bin").apply { mkdirs() }
            assertFalse(PackageDisk.facts(prefix, node.roots[0], emptySet()).present)
            val program = File(bin, "node").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
            val facts = PackageDisk.facts(prefix, node.roots[0], setOf("nodejs")) { "ino:1" }
            assertTrue(facts.present && facts.executable && facts.recorded)
            assertEquals("ino:1", facts.written)
            program.setExecutable(false)
            assertTrue(PackageDisk.facts(prefix, node.roots[0], setOf("nodejs")).let { it.present && !it.executable })

            val records = mapOf(nodeKey to ok(facts.stamp), npmKey to bad(null))
            ProbeLedger.write(prefix, records)
            assertEquals(records, ProbeLedger.read(prefix))
        } finally {
            prefix.deleteRecursively()
        }
        assertEquals(1, ProbeLedger.decode("garbage\n5 ok 1:2 git/git\n5 maybe 1:2 x/x\n").size)
    }

    @Test
    fun `a refresh leaves alone what is being installed`() {
        val git = card("git")
        val facts = mapOf(nodeKey to there("n1"), npmKey to there("p1"), "git/git" to there("g1"))
        val s = PackagesState(loaded = true, cards = listOf(node, git), facts = facts)
        assertEquals(listOf("nodejs", "npm", "git"), s.rootsToCheck().map { it.name })
        assertEquals(listOf("git"), s.starting(node, 100).rootsToCheck().map { it.name })
    }
}
