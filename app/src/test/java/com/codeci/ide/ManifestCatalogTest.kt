package com.codeci.ide

import com.codeci.ide.ui.editor.lsp.IntelliSenseCatalog
import com.codeci.ide.ui.modules.InstallSets
import com.codeci.ide.ui.modules.KnownManifest
import com.codeci.ide.ui.modules.ListSource
import com.codeci.ide.ui.modules.ManifestCatalog
import com.codeci.ide.ui.modules.PackageCatalog
import com.codeci.ide.ui.modules.PackageCategory
import com.codeci.ide.ui.modules.PackagesState
import com.codeci.ide.ui.modules.RepositoryManifest
import com.codeci.ide.ui.modules.RepositoryManifestParser
import com.codeci.ide.ui.modules.RepositoryManifestStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 106.1: a card exists if and only if everything it installs is published. */
class ManifestCatalogTest {

    private fun entry(name: String, arch: String = "aarch64", version: String = "1.0", extra: String = "") =
        """{"name":"$name","version":"$version","architecture":"$arch","description":"About $name.","depends":["libc++"]$extra}"""

    private fun manifest(vararg entries: String, display: String = ""): RepositoryManifest =
        requireNotNull(
            RepositoryManifestParser.parse(
                """{"schema":1,"package":"com.codeci.ide","packages":[${entries.joinToString(",")}]""" +
                    (if (display.isEmpty()) "" else ""","display":{"schema":1,"cards":[$display]}""") + "}"
            )
        )

    private fun ids(m: RepositoryManifest, arch: String? = "aarch64") =
        ManifestCatalog.cards(m, PackageCatalog.bundledDisplay, arch).filterNot { it.isBuiltIn }.map { it.id }

    @Test
    fun `only published packages get a card`() {
        assertEquals(listOf("git"), ids(manifest(entry("git"), entry("libgit2"))))
        assertEquals(listOf("git"), ids(manifest(entry("git"), entry("tree", extra = ""","published":false"""))))
    }

    @Test
    fun `taking a package out of the manifest takes its card away`() {
        val before = manifest(entry("git"), entry("tree"))
        val after = manifest(entry("git"))
        assertTrue("tree" in ids(before))
        assertFalse("tree" in ids(after))
    }

    @Test
    fun `an alternatives name is not a card of its own`() {
        // This guard used to name binutils, cmake, gdb, gh and vim as "offered
        // without being published". Phase 108 put the whole 140-root ladder in
        // front of the UI — every one of those five is a chunk root with its own
        // card now — so the invariant that survives is the one about the
        // *alternatives* name: lua54 ships bin/lua, which makes "lua" a command
        // and never a package. A card named after a command that no package
        // provides is what the original assertion was really protecting.
        val ids = PackageCatalog.ALL_PACKAGES.map { it.id }
        assertFalse("lua", "lua" in ids)
        assertTrue("lua54" in ids)
    }

    @Test
    fun `a set with one unpublished root is not offered at all`() {
        assertEquals(emptyList<String>(), ids(manifest(entry("nodejs"))))
        val node = ManifestCatalog.cards(
            manifest(entry("nodejs"), entry("npm", arch = "all")), PackageCatalog.bundledDisplay, "aarch64"
        ).first { it.id == "nodejs" }
        assertEquals("pkg install -y nodejs && pkg install -y npm", node.installCommand)
        assertEquals(listOf("node", "npm"), node.roots.map { it.binary })
    }

    @Test
    fun `packages for another processor are not offered`() {
        val m = manifest(entry("git", arch = "x86_64"), entry("autoconf", arch = "all"))
        assertEquals(listOf("autoconf"), ids(m))
        assertEquals(setOf("autoconf", "git"), ids(m, "x86_64").toSet())
    }

    @Test
    fun `subpackages are cards of their own and name their recipe`() {
        val cards = ManifestCatalog.cards(manifest(entry("curl"), entry("file")), PackageCatalog.bundledDisplay, "aarch64")
        assertEquals("libcurl", cards.first { it.id == "curl" }.partOf)
        assertEquals("libmagic", cards.first { it.id == "file" }.partOf)
    }

    @Test
    fun `a new chunk brings its own card text`() {
        val display = """{"package":"zig","name":"Zig","summary":"A new language.","category":"languages","binary":"zig","probe":"version","run":"version"}"""
        val zig = ManifestCatalog.cards(manifest(entry("zig", version = "0.15"), display = display), PackageCatalog.bundledDisplay, "aarch64")
            .first { it.id == "zig" }
        assertEquals("Zig", zig.name)
        assertEquals("0.15", zig.version)
        assertEquals(PackageCategory.LANGUAGES, zig.category)
        assertEquals("\"\$PREFIX/bin/zig\" version", zig.roots.single().probe)
    }

    @Test
    fun `the manifest's text wins over the text inside the app`() {
        val display = """{"package":"git","name":"Git (new)","summary":"New words.","category":"cli","binary":"git","probe":"--version"}"""
        val git = ManifestCatalog.cards(manifest(entry("git"), display = display), PackageCatalog.bundledDisplay, "aarch64")
            .first { it.id == "git" }
        assertEquals("Git (new)", git.name)
    }

    @Test
    fun `missing words fall back to the package's own`() {
        val display = """{"package":"zig","binary":"zig","probe":"version"}"""
        val zig = ManifestCatalog.cards(manifest(entry("zig"), display = display), emptyList(), "aarch64").single()
        assertEquals("zig", zig.name)
        assertEquals("About zig.", zig.description)
        assertEquals(PackageCategory.UTILS, zig.category)
    }

    @Test
    fun `malformed entries are skipped and reported, never shown`() {
        val m = manifest(
            entry("git"),
            """{"version":"1"}""",
            """"just text"""",
            entry("Bad Name"),
            entry("tree; id"),
            display = """{"package":"git","binary":"git","probe":"--version; id"}, 7""",
        )
        assertEquals(listOf("git"), m.packages.map { it.name })
        assertEquals(6, m.skipped.size)
        assertEquals(listOf("git"), ids(m))
    }

    @Test
    fun `the manifest can never put a command of its own into the terminal`() {
        // repository.json is outside the repository signature.
        val hostile = listOf(
            """{"package":"git","binary":"git","probe":"-c id"}""",
            """{"package":"git","binary":"../../system/bin/sh","probe":"--version"}""",
            """{"package":"git","binary":"git","probe":"--version","run":"; rm -rf ~"}""",
            """{"package":"git","binary":"git","probe":"--version","set":[{"package":"x && id","binary":"x"}]}""",
        )
        for (card in hostile) {
            val m = manifest(entry("git"), display = card)
            assertTrue(card, m.display.isEmpty())
            val git = ManifestCatalog.cards(m, PackageCatalog.bundledDisplay, "aarch64").first { it.id == "git" }
            assertEquals("pkg install -y git", git.installCommand)
            assertEquals("git status", git.runCommand)
        }
    }

    @Test
    fun `what is not a manifest is not used`() {
        for (text in listOf("", "<html>Sign in</html>", "{}", """{"packages":[]}""", """{"packages":[{"name":"git","""")) {
            assertNull(text, RepositoryManifestParser.parse(text))
        }
    }

    @Test
    fun `IntelliSense cards need what installs them`() {
        val without = PackageCatalog.cardsOf(manifest(entry("git")), "aarch64")
        assertFalse(without.any { it.id.startsWith("intellisense-") })
        val with = PackageCatalog.cardsOf(manifest(entry("npm", arch = "all")), "aarch64").filter { it.id.startsWith("intellisense-") }
        assertTrue(with.isNotEmpty())
        assertTrue(with.all { "npm install" in it.installCommand })
    }

    @Test
    fun `every card's command is the command of its set`() {
        assertEquals(8, IntelliSenseCatalog.cards.size)
        for (card in PackageCatalog.ALL_PACKAGES.filterNot { it.isBuiltIn }) {
            assertEquals(card.id, card.installCommand, InstallSets.installCommand(card.roots))
        }
    }

    // ---- the saved list --------------------------------------------------------

    @Test
    fun `a reply that is only opening brackets is refused, not a crash`() {
        for (open in listOf("[", "{\"a\":")) {
            assertNull(RepositoryManifestParser.parse(open.repeat(100_000)))
            assertNull(RepositoryManifestParser.parse("{\"packages\":" + open.repeat(100_000)))
        }
    }

    private fun withStore(
        download: () -> List<Pair<String, String>>,
        body: (RepositoryManifestStore, File) -> Unit,
    ) {
        val dir = File(System.getProperty("java.io.tmpdir"), "codec-manifest-${System.nanoTime()}")
        try {
            val saved = File(dir, "repository.json")
            body(RepositoryManifestStore(saved, { PackageCatalog.bundledManifest }, download), saved)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun cacheOf(saved: File, family: String) = File(saved.parentFile, "repository.family-$family.json")

    @Test
    fun `offline shows the last known list and says that it is old`() {
        var answer: String? = """{"packages":[${entry("git")}]}"""
        withStore({ listOfNotNull(answer?.let { "core" to it }) }) { store, _ ->
            assertEquals(ListSource.BUNDLED, store.lastKnown().source)
            assertEquals(ListSource.LIVE, store.refresh()?.source)
            answer = null
            assertNull(store.refresh())
            val known = store.lastKnown()
            assertEquals(ListSource.SAVED, known.source)
            assertNotNull(known.savedAtMs)
            assertEquals(listOf("git"), known.manifest.packages.map { it.name })
        }
    }

    @Test
    fun `a bad answer never replaces a good list`() {
        var answer = """{"packages":[${entry("git")}]}"""
        withStore({ listOf("core" to answer) }) { store, saved ->
            store.refresh()
            val good = cacheOf(saved, "core").readText()
            answer = "<html>Sign in to this network</html>"
            assertNull(store.refresh())
            assertEquals(good, cacheOf(saved, "core").readText())
        }
    }

    @Test
    fun `the split channel's families are joined into one list`() {
        // The channel is eight repositories, so a refresh asks each family for its
        // own manifest. The screen shows one list: git from core, openssh from net.
        var answers = listOf(
            "core" to """{"packages":[${entry("git")}]}""",
            "net" to """{"packages":[${entry("openssh")}]}""",
        )
        withStore({ answers }) { store, saved ->
            val live = store.refresh()
            assertEquals(ListSource.LIVE, live?.source)
            assertEquals(listOf("git", "openssh"), live?.manifest?.packages?.map { it.name }?.sorted())
            assertTrue(cacheOf(saved, "core").isFile)
            assertTrue(cacheOf(saved, "net").isFile)

            // A family that stops answering must not keep its old packages on the
            // screen: what it last said is dropped with it.
            answers = listOf("core" to """{"packages":[${entry("git")}]}""")
            store.refresh()
            assertEquals(listOf("git"), store.lastKnown().manifest.packages.map { it.name })
            assertFalse(cacheOf(saved, "net").isFile)
        }
    }

    @Test
    fun `one package in two families is listed once`() {
        val merged = RepositoryManifestParser.merge(
            listOf(
                RepositoryManifestParser.parse("""{"packages":[${entry("git")}]}""")!!,
                RepositoryManifestParser.parse("""{"packages":[${entry("git")},${entry("openssh")}]}""")!!,
            )
        )
        assertEquals(listOf("git", "openssh"), merged?.packages?.map { it.name })
        assertNull(RepositoryManifestParser.merge(emptyList()))
    }

    @Test
    fun `a list that is not live is labelled, except while it is being fetched`() {
        val known = KnownManifest(PackageCatalog.bundledManifest, ListSource.SAVED, 5L)
        val state = PackagesState(loaded = true).withManifest(known, emptyList())
        assertTrue(state.stale)
        assertFalse(state.copy(refreshing = true).stale)
        assertFalse(state.copy(source = ListSource.LIVE).stale)
        assertTrue(state.copy(source = ListSource.LIVE).unreachable().stale)
    }
}
