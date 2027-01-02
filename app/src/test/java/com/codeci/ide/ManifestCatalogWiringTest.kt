package com.codeci.ide

import com.codeci.ide.ui.modules.PackageCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 106.1: the screen reads the manifest, and nothing writes cards by hand any more. */
class ManifestCatalogWiringTest {
    private val base = "app/src/main/java/com/codeci/ide/ui"
    private fun raw(path: String) = RepoFiles.mainSource("$base/$path").readText()
    private fun code(path: String) = RepoFiles.codeOnly(raw(path))

    @Test
    fun `no card is written in ModuleCatalog`() {
        val catalog = code("modules/ModuleCatalog.kt")
        assertEquals("the declaration is the only one", 1, Regex("\\bPackageItem\\(").findAll(catalog).count())
        val text = raw("modules/ModuleCatalog.kt")
        for (card in PackageCatalog.bundledDisplay) {
            assertFalse("${card.name} is written in the app", text.contains("\"${card.name}\""))
        }
    }

    @Test
    fun `the screen lists what the manifest supports`() {
        val screen = code("screens/ModulesScreen.kt")
        assertTrue(screen.contains("packages.cards.filter { item ->"))
        assertTrue(screen.contains("packagesViewModel.open()"))
        assertTrue(screen.contains("packagesViewModel.refresh()"))
        assertTrue(screen.contains("if (packages.stale)"))
        assertEquals(
            "only the skeleton may count the APK's own list", 1,
            Regex("PackageCatalog\\.ALL_PACKAGES").findAll(screen).count(),
        )
    }

    @Test
    fun `the list comes from the repository that pkg installs from`() {
        val vm = raw("viewmodels/PackagesViewModel.kt")
        // Phase 109: the channel is family repositories on an object store, so the
        // catalogue is the union of their manifests — still the same repository
        // `pkg` installs from, not a second source of truth.
        assertTrue(vm.contains("ShellEnvironment.PACKAGE_REPOSITORY_FAMILIES"))
        assertTrue(vm.contains("/repository.json"))
        assertTrue(vm.contains("ShellEnvironment.PACKAGE_REPOSITORY_BASE_URL"))
        assertTrue(vm.contains("UserlandManifest.archName()"))
        assertTrue("what was skipped is logged", vm.contains("known.manifest.skipped.forEach { AppLogger.w("))
    }

    @Test
    fun `the card text is packed into the app from the repository's own file`() {
        val gradle = RepoFiles.mainSource("app/build.gradle.kts").readText()
        assertTrue(gradle.contains("""resources.srcDir(rootProject.file("codec-packages/catalog"))"""))
        assertTrue(PackageCatalog.bundledDisplay.isNotEmpty())
        assertTrue(PackageCatalog.bundledManifest.packages.isNotEmpty())
        assertTrue(PackageCatalog.bundledManifest.skipped.isEmpty())
    }
}
