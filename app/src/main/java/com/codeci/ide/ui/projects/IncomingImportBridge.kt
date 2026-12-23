package com.codeci.ide.ui.projects

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.codeci.ide.ui.editor.EditorFileReader
import com.codeci.ide.ui.utils.AppLogger
import com.codeci.ide.ui.utils.FileNameUtils
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Phase 24.7 — a shared file/ZIP arriving through the "Open with CodeC"
 * intent filters lands as an editable single file (or a project) and then the
 * editor navigates to it. MainActivity copies the content; MainApp observes
 * [state] and takes the user to the editor.
 *
 * Data holder only: no Compose, no Android lifecycle — host-testable.
 */
object IncomingImportBridge {

    private val _state = MutableStateFlow<IncomingImport?>(null)
    val state = _state.asStateFlow()

    data class IncomingImport(
        val projectName: String?,
        val fileName: String,
        val mimeType: String?,
    )

    fun offer(import: IncomingImport) {
        _state.value = import
    }

    fun consume(): IncomingImport? = _state.value

    fun clear() {
        _state.value = null
    }

    /**
     * Copies the shared content into a fresh project under `CodeC/projects` and
     * returns the resulting [IncomingImport], or null when it cannot be read.
     */
    fun importFile(context: Context, uri: Uri, mimeType: String?): IncomingImport? = guarded(uri) {
        val resolver = context.contentResolver
        importFileFrom(
            projectsRoot = projectsRoot(context),
            displayName = displayName(resolver, uri) ?: "imported_file",
            mimeType = mimeType,
        ) { resolver.openInputStream(uri) }
    }

    /**
     * Extracts a shared ZIP into a fresh project under `CodeC/projects` and
     * returns the first text file so the editor opens the import directly, or
     * null when the archive is empty, damaged or cannot be read.
     */
    fun importZip(context: Context, uri: Uri): IncomingImport? = guarded(uri) {
        val resolver = context.contentResolver
        importZipFrom(
            projectsRoot = projectsRoot(context),
            displayName = displayName(resolver, uri) ?: "imported.zip",
        ) { resolver.openInputStream(uri) }
    }

    /** [importFile] without Android. Throws on a bad source; leaves no project behind. */
    internal fun importFileFrom(
        projectsRoot: File,
        displayName: String,
        mimeType: String?,
        open: () -> InputStream?,
    ): IncomingImport? {
        val safeName = FileNameUtils.sanitizeFileName(displayName) ?: "imported_file"
        return intoFreshProject(projectsRoot, safeName, open) { source, projectRoot ->
            if (!projectRoot.mkdirs()) error("Could not create imported project")
            File(projectRoot, safeName).outputStream().use { source.copyTo(it) }
            IncomingImport(projectName = projectRoot.name, fileName = safeName, mimeType = mimeType)
        }
    }

    /** [importZip] without Android. Throws on a bad archive; leaves no project behind. */
    internal fun importZipFrom(
        projectsRoot: File,
        displayName: String,
        open: () -> InputStream?,
    ): IncomingImport? =
        intoFreshProject(projectsRoot, displayName, open) { source, projectRoot ->
            ProjectTransfer.importZip(source, projectRoot)
            IncomingImport(
                projectName = projectRoot.name,
                fileName = findFirstTextFile(projectRoot),
                mimeType = "application/zip",
            )
        }

    /**
     * Opens the source before any folder is made, and removes the new folder when
     * the import fails: a bad file must not leave an empty project in the hub.
     */
    private fun intoFreshProject(
        projectsRoot: File,
        displayName: String,
        open: () -> InputStream?,
        import: (InputStream, File) -> IncomingImport,
    ): IncomingImport? {
        val input = open() ?: return null
        return input.use { source ->
            projectsRoot.mkdirs()
            val base = ProjectPathUtils.sanitizeProjectName(
                displayName.substringBeforeLast('.', "imported").trim().ifBlank { "imported" }
            ) ?: "imported"
            val taken = projectsRoot.listFiles()?.filter { it.isDirectory }?.map { it.name }?.toSet().orEmpty()
            // A name no other project has, so deleting it on failure is safe.
            val projectRoot = File(projectsRoot, ProjectsHub.uniqueProjectName(base, taken))
            try {
                import(source, projectRoot)
            } catch (e: Exception) {
                projectRoot.deleteRecursively()
                throw e
            }
        }
    }

    /**
     * The shared content belongs to another app, so anything can be wrong with it:
     * an empty or damaged ZIP, a revoked permission, a provider that throws. None
     * of that may close CodeC (issue #121: "ZIP contains no entries").
     */
    private fun guarded(uri: Uri, import: () -> IncomingImport?): IncomingImport? = try {
        import()
    } catch (e: Exception) {
        AppLogger.e("IncomingImport", "import failed: ${uri.scheme}://${uri.authority}", e)
        null
    }

    private fun projectsRoot(context: Context): File = File(context.filesDir, "CodeC/projects")

    private fun displayName(resolver: ContentResolver, uri: Uri): String? =
        queryDisplayName(resolver, uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')?.let { Uri.decode(it) }

    private fun findFirstTextFile(root: File): String {
        val textExt = setOf(
            "c", "h", "cpp", "hpp", "py", "js", "ts", "css", "html", "htm",
            "json", "md", "txt", "sh", "go", "rs", "rb", "php", "lua", "java", "kt", "xml"
        )
        val candidates = root.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in textExt }
            .sortedBy { it.path }
            .toList()
        // One the editor can really show; else the first, so its refusal is explained.
        val first = candidates.firstOrNull { EditorFileReader.readTextOrNull(it) != null }
            ?: candidates.firstOrNull()
        return first?.toRelativeString(root) ?: ""
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
        return resolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }
}
