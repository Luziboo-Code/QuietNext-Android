package com.quietnext.android.data

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.FileOutputStream

enum class ExportFormat(
    val extension: String,
    val mime: String,
    val labelZh: String,
    val labelEn: String,
) {
    MARKDOWN("md", "text/markdown", "Markdown (.md)", "Markdown (.md)"),
    HTML("html", "text/html", "网页 (.html)", "HTML (.html)"),
    TEXT("txt", "text/plain", "纯文本 (.txt)", "Plain text (.txt)"),
    PDF("pdf", "application/pdf", "PDF (.pdf)", "PDF (.pdf)"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Word (.docx)", "Word (.docx)"),
    TABLE_CSV("csv", "text/csv", "CSV 表格 (.csv)", "CSV table (.csv)"),
    EXCALIDRAW("excalidraw", "application/json", "Excalidraw 画板 (.excalidraw)", "Excalidraw board (.excalidraw)"),
}

class ExportManager(private val context: Context) {
    fun formatsFor(doc: DocumentEntity): List<ExportFormat> = when (doc.kind) {
        DocKind.TABLE -> listOf(ExportFormat.TABLE_CSV)
        DocKind.BOARD -> listOf(ExportFormat.EXCALIDRAW)
        else -> listOf(ExportFormat.MARKDOWN, ExportFormat.HTML, ExportFormat.TEXT, ExportFormat.PDF, ExportFormat.DOCX)
    }

    fun exportBytes(doc: DocumentEntity, format: ExportFormat): ByteArray {
        if (doc.encrypted) throw IllegalStateException("文档已加密，请先输入密码解密后再导出")
        return when (format) {
            ExportFormat.MARKDOWN -> doc.content.toByteArray(Charsets.UTF_8)
            ExportFormat.HTML -> MarkdownParser.exportHtml(doc.content, doc.title).toByteArray(Charsets.UTF_8)
            ExportFormat.TEXT -> MarkdownParser.plainText(doc.content).toByteArray(Charsets.UTF_8)
            ExportFormat.PDF -> PdfExporter.export(doc.title, doc.content)
            ExportFormat.DOCX -> DocxExporter.export(doc)
            ExportFormat.TABLE_CSV -> {
                val model = TableCodec.decode(doc.content)
                TableCodec.toCsv(model).toByteArray(Charsets.UTF_8)
            }
            ExportFormat.EXCALIDRAW -> {
                val model = BoardCodec.decode(doc.content)
                BoardCodec.toExcalidraw(model).toByteArray(Charsets.UTF_8)
            }
        }
    }

    fun suggestedFileName(doc: DocumentEntity, format: ExportFormat): String {
        val base = doc.title.trim().ifBlank { "未命名文档" }
            .replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_")
            .take(80)
        return "$base.${format.extension}"
    }

    fun writeToUri(uri: Uri, bytes: ByteArray) {
        context.contentResolver.openOutputStream(uri, "w")?.use { it.write(bytes) }
            ?: throw IllegalStateException("无法写入所选位置")
    }

    fun printDocument(doc: DocumentEntity): Boolean {
        if (doc.encrypted) throw IllegalStateException("文档已加密，请先解密后再打印")
        if (doc.kind != DocKind.DOC && doc.kind != DocKind.MARKDOWN) return false
        val printManager = context.getSystemService(PrintManager::class.java) ?: return false
        val bytes = PdfExporter.export(doc.title, doc.content)
        val jobName = doc.title.ifBlank { "QuietNext 文档" }
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?,
            ) {
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?,
            ) {
                runCatching {
                    FileOutputStream(destination?.fileDescriptor).use { it.write(bytes) }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                }.onFailure { callback?.onWriteFailed(it.message) }
            }
        }
        printManager.print(jobName, adapter, null)
        return true
    }
}
