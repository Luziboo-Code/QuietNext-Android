package com.quietnext.android.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.quietnext.android.AppContainer
import com.quietnext.android.QuietNextApp
import com.quietnext.android.core.QuietColors
import com.quietnext.android.data.DocKind
import com.quietnext.android.data.DocumentEntity
import com.quietnext.android.data.FolderEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun rememberContainer(): AppContainer {
    val context = LocalContext.current.applicationContext
    return remember { (context as QuietNextApp).container }
}

fun formatDate(millis: Long, withTime: Boolean = false): String {
    if (millis <= 0L) return ""
    val pattern = if (withTime) "yyyy-MM-dd HH:mm" else "yyyy-MM-dd"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
}

fun formatShortDate(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}

fun relativeTime(millis: Long): String {
    if (millis <= 0L) return ""
    val diff = System.currentTimeMillis() - millis
    if (diff < 60_000L) return "刚刚"
    if (diff < 3_600_000L) return "${diff / 60_000L} 分钟前"
    if (diff < 86_400_000L) return "${diff / 3_600_000L} 小时前"
    if (diff < 2 * 86_400_000L) return "昨天"
    if (diff < 7 * 86_400_000L) return "${diff / 86_400_000L} 天前"
    return formatDate(millis)
}

fun folderColor(colors: QuietColors, seed: String): Color {
    var hash = 0xcbf29ce484222325UL
    for (byte in seed.toByteArray(Charsets.UTF_8)) {
        hash = hash xor byte.toULong()
        hash *= 0x100000001b3UL
    }
    val index = (hash % colors.folderPalette.size.toULong()).toInt()
    return colors.folderPalette[index]
}

fun docKindLabel(kind: String, zh: Boolean = true): String = when (kind) {
    DocKind.TABLE -> if (zh) "多维表格" else "Table"
    DocKind.BOARD -> if (zh) "画板" else "Whiteboard"
    DocKind.MARKDOWN -> if (zh) "Markdown" else "Markdown"
    else -> if (zh) "文档" else "Document"
}

fun docDefaultIcon(kind: String): String = when (kind) {
    DocKind.TABLE -> "▦"
    DocKind.BOARD -> "✏️"
    DocKind.MARKDOWN -> "M"
    else -> "📄"
}

fun docIcon(doc: DocumentEntity): String = doc.icon.ifBlank { docDefaultIcon(doc.kind) }

fun coverBrush(colors: QuietColors, cover: String): Brush? {
    val pair: Pair<Color, Color>? = when (cover) {
        "blue" -> Color(0xFFDCEBFF) to Color(0xFFF4F8FF)
        "green" -> Color(0xFFDFF3DC) to Color(0xFFF5FBF4)
        "teal" -> Color(0xFFD8F2EE) to Color(0xFFF3FBFA)
        "yellow" -> Color(0xFFFFF0C2) to Color(0xFFFFFBF0)
        "orange" -> Color(0xFFFFE4CC) to Color(0xFFFFF8F2)
        "purple" -> Color(0xFFE8DEFF) to Color(0xFFF8F4FF)
        "indigo" -> Color(0xFFDDE0FF) to Color(0xFFF4F5FF)
        "red" -> Color(0xFFFFDAD8) to Color(0xFFFFF5F4)
        "pink" -> Color(0xFFFFE0EE) to Color(0xFFFFF4F9)
        "gray" -> Color(0xFFEAEBEC) to Color(0xFFF8F8F9)
        "sun" -> Color(0xFFFFE08A) to Color(0xFFFFF7DC)
        "mint" -> Color(0xFFBDEBD3) to Color(0xFFEAF9F1)
        else -> null
    }
    return pair?.let {
        if (colors.page.luminance() < 0.4f) {
            // Dark themes need a subdued tint so light title text stays readable.
            Brush.linearGradient(listOf(it.first.copy(alpha = 0.22f), it.second.copy(alpha = 0.08f)))
        } else {
            Brush.linearGradient(listOf(it.first, it.second))
        }
    }
}

fun coverNames(): List<String> = listOf("", "blue", "green", "teal", "yellow", "orange", "purple", "indigo", "red", "pink", "gray")

fun coverColorLabel(name: String): String = when (name) {
    "blue" -> "蓝色"
    "green" -> "绿色"
    "teal" -> "青色"
    "yellow" -> "黄色"
    "orange" -> "橙色"
    "purple" -> "紫色"
    "indigo" -> "靛蓝"
    "red" -> "红色"
    "pink" -> "粉色"
    "gray" -> "灰色"
    else -> "无封面"
}

fun coverSwatchColor(name: String, colors: QuietColors): Color = when (name) {
    "blue" -> Color(0xFF5083FB)
    "green" -> Color(0xFF35BD4B)
    "teal" -> Color(0xFF2DBEAB)
    "yellow" -> Color(0xFFFFC60A)
    "orange" -> Color(0xFFFF811A)
    "purple" -> Color(0xFF9B6BF5)
    "indigo" -> Color(0xFF5B65F5)
    "red" -> Color(0xFFD14345)
    "pink" -> Color(0xFFE255A0)
    "gray" -> Color(0xFF8F959E)
    else -> colors.tableHeader
}

fun folderHasChildren(folders: List<FolderEntity>, docs: List<DocumentEntity>, folderId: String): Boolean =
    folders.any { it.parentId == folderId } || docs.any { it.folderId == folderId && it.deletedAt == null }

fun folderPath(folders: List<FolderEntity>, folderId: String?): List<FolderEntity> {
    if (folderId == null) return emptyList()
    val byId = folders.associateBy { it.id }
    val result = mutableListOf<FolderEntity>()
    var current = byId[folderId]
    val seen = mutableSetOf<String>()
    while (current != null && seen.add(current.id)) {
        result.add(0, current)
        current = current.parentId?.let { byId[it] }
    }
    return result
}

fun openUrl(context: Context, url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isBlank()) return false
    val normalized = if (trimmed.startsWith("www.")) "https://$trimmed" else trimmed
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrElse { false }
}

fun openFileExternally(context: Context, file: java.io.File, mime: String): Boolean {
    return runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrElse {
        try {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(send, "打开方式").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

class CreateDocumentContract : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent {
        return Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.first
            putExtra(Intent.EXTRA_TITLE, input.second)
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

fun mimeForFileName(name: String): String {
    return when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "pdf" -> "application/pdf"
        "txt", "md" -> "text/plain"
        "html" -> "text/html"
        "json" -> "application/json"
        "zip" -> "application/zip"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "mp3" -> "audio/mpeg"
        "mp4" -> "video/mp4"
        else -> "application/octet-stream"
    }
}
