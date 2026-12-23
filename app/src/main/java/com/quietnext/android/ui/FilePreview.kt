package com.quietnext.android.ui

import com.quietnext.android.R

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.quietnext.android.core.QTextButton
import com.quietnext.android.core.useQuietColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class PreviewResult(val bitmap: Bitmap? = null, val error: String? = null, val pageCount: Int = 0)

@Composable
fun FilePreviewDialog(
    file: File?,
    displayName: String,
    mime: String,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = useQuietColors()
    val isImage = mime.startsWith("image/") || displayName.substringAfterLast('.', "").lowercase() in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")
    val isPdf = mime == "application/pdf" || displayName.substringAfterLast('.', "").equals("pdf", ignoreCase = true)
    var pdfPreview by remember(file, isPdf) {
        mutableStateOf<PreviewResult?>(if (isPdf) PreviewResult() else null)
    }
    LaunchedEffect(file, isPdf) {
        val targetFile = file
        if (isPdf && targetFile != null && targetFile.isFile) {
            pdfPreview = withContext(Dispatchers.IO) {
                runCatching {
                    val descriptor = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    PdfRenderer(descriptor).use { renderer ->
                        val count = renderer.pageCount
                        if (count <= 0) return@runCatching PreviewResult(error = "PDF 没有页面", pageCount = 0)
                        renderer.openPage(0).use { page ->
                            val targetWidth = 900
                            val targetHeight = (targetWidth * page.height / page.width.toFloat()).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            PreviewResult(bitmap = bitmap, pageCount = count)
                        }
                    }
                }.getOrElse { PreviewResult(error = it.message ?: "无法渲染 PDF") }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.card,
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismiss) { Text("关闭", color = colors.primary) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 520.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.tableHeader),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            file == null || !file.isFile -> Text("无法读取文件", color = colors.secondaryText)
                            isImage -> AsyncImage(
                                model = file,
                                contentDescription = displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                            isPdf -> {
                                val preview = pdfPreview
                                if (preview == null || (preview.bitmap == null && preview.error == null)) {
                                    Text("正在渲染 PDF 首页…", color = colors.secondaryText)
                                } else if (preview.bitmap != null) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Image(
                                            bitmap = preview.bitmap.asImageBitmap(),
                                            contentDescription = "PDF 首页预览",
                                            contentScale = ContentScale.FillWidth,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        if (preview.pageCount > 1) {
                                            Spacer(Modifier.height(6.dp))
                                            Text("共 ${preview.pageCount} 页 · 显示第 1 页", style = MaterialTheme.typography.bodySmall, color = colors.secondaryText)
                                        }
                                    }
                                } else {
                                    Text(preview.error ?: "无法渲染 PDF", color = colors.secondaryText)
                                }
                            }
                            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                QIcon(R.drawable.ic_qn_expand, contentDescription = null, tint = colors.tertiaryText)
                                Spacer(Modifier.height(8.dp))
                                Text("这类文件请使用其他应用打开预览。", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryText)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    QTextButton(
                        text = "用其他应用打开",
                        onClick = onOpenExternal,
                        icon = R.drawable.ic_qn_expand,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
