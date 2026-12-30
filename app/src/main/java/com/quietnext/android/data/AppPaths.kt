package com.quietnext.android.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

class AppPaths(private val context: Context) {
    val root: File = File(context.filesDir, "QuietNext").apply { mkdirs() }
    val assets: File = File(root, "assets").apply { mkdirs() }
    val epubs: File = File(root, "epubs").apply { mkdirs() }
    val backups: File = File(root, "backups").apply { mkdirs() }
    val skills: File = File(root, "skills").apply { mkdirs() }
    val themes: File = File(root, "themes").apply { mkdirs() }
    val previews: File = File(context.cacheDir, "previews").apply { mkdirs() }

    fun fileForAsset(relativeName: String): File? {
        if (relativeName.isBlank()) return null
        val file = File(assets, relativeName)
        return runCatching {
            val canonicalRoot = assets.canonicalPath + File.separator
            if (file.canonicalPath.startsWith(canonicalRoot) && file.isFile) file else null
        }.getOrNull()
    }

    fun copyUriToAssets(uri: Uri): AssetInfo? {
        val resolver = context.contentResolver
        val display = queryDisplayName(uri) ?: "attachment"
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val extension = extensionFor(display, mime)
        val storedName = UUID.randomUUID().toString().replace("-", "") + "." + extension
        val destination = File(assets, storedName)
        return runCatching {
            resolver.openInputStream(uri)?.use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            AssetInfo(
                relativeName = storedName,
                originalName = display,
                mimeType = mime,
                size = destination.length(),
            )
        }.getOrNull()
    }

    fun saveSkill(uri: Uri): String? {
        val display = queryDisplayName(uri) ?: "skill.md"
        val safe = display.replace(Regex("[^A-Za-z0-9._\\-\\u4e00-\\u9fff]"), "_")
        val destination = File(skills, safe)
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            destination.name
        }.getOrNull()
    }

    fun uriForFile(file: File): Uri = FileProvider.getUriForFile(
        context,
        context.packageName + ".files",
        file,
    )

    fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    fun querySize(uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun extensionFor(name: String, mime: String): String {
        val fromName = name.substringAfterLast('.', "").lowercase()
        if (fromName.matches(Regex("[a-z0-9]{1,8}"))) return fromName
        return when {
            mime.startsWith("image/") -> mime.substringAfter("/").substringBefore("+").ifBlank { "img" }
            mime.contains("pdf") -> "pdf"
            mime.startsWith("text/") -> "txt"
            mime.contains("word") -> "docx"
            mime.contains("excel") -> "xlsx"
            mime.contains("zip") -> "zip"
            else -> "bin"
        }
    }
}
