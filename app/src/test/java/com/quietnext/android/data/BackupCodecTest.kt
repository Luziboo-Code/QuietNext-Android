package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    private fun sampleArchive(): LibraryArchive {
        val now = 1000L
        val doc = DocumentEntity(
            id = "doc1",
            title = "测试文档",
            kind = DocKind.DOC,
            content = "# 标题\n\n正文",
            createdAt = now,
            updatedAt = now,
            favorite = true,
            rating = 4,
        )
        val folder = FolderEntity("folder1", "资料", null, 0, now, now, locked = true, lockVerifier = "QN1:a:b:c")
        val version = VersionEntity("v1", "doc1", "测试文档", "# 标题\n\n旧正文", "手动保存", now + 1)
        val event = CalendarEventEntity("e1", "会议", "备注", now + 1000, reminderAt = now + 2000, documentId = "doc1")
        val template = TemplateEntity("t1", "纪要", "# {{title}}")
        val comment = CommentEntity("c1", "doc1", "引用", "批注内容", now)
        val message = AiMessageEntity("m1", "doc1", "assistant", "回答", now)
        return LibraryArchive(
            bundle = LibraryBundle(
                version = 1,
                exportedAt = now,
                folders = listOf(folder),
                documents = listOf(doc),
                comments = listOf(comment),
                versions = listOf(version),
                events = listOf(event),
                templates = listOf(template),
                aiMessages = listOf(message),
            ),
            assets = mapOf("pic.png" to byteArrayOf(1, 2, 3, 4)),
        )
    }

    @Test
    fun archiveRoundTripsThroughZip() {
        val original = sampleArchive()
        val bytes = BackupCodec.encodeArchive(original)
        val decoded = BackupCodec.decodeArchive(bytes)
        assertEquals(original.bundle.documents, decoded.bundle.documents)
        assertEquals(original.bundle.folders, decoded.bundle.folders)
        assertEquals(original.bundle.versions, decoded.bundle.versions)
        assertEquals(original.bundle.events, decoded.bundle.events)
        assertEquals(original.bundle.templates, decoded.bundle.templates)
        assertTrue(decoded.assets["pic.png"]!!.contentEquals(byteArrayOf(1, 2, 3, 4)))
    }

    @Test
    fun mergeKeepBothCreatesConflictCopyWhenBothChanged() {
        val base = sampleArchive()
        val local = base.copy(
            bundle = base.bundle.copy(
                documents = listOf(base.bundle.documents.first().copy(title = "本地版本", updatedAt = 5000)),
            ),
        )
        val remote = base.copy(
            bundle = base.bundle.copy(
                documents = listOf(base.bundle.documents.first().copy(title = "云端版本", content = "remote", updatedAt = 4000)),
            ),
        )
        val merged = BackupCodec.merge(local, remote, "keepBoth", lastSyncAt = 3000, now = 9000)
        assertEquals(2, merged.bundle.documents.size)
        assertTrue(merged.bundle.documents.any { it.title.contains("冲突副本") })
        assertTrue(merged.bundle.documents.any { it.title == "本地版本" })
    }

    @Test
    fun mergeHonoursPolicy() {
        val base = sampleArchive()
        val local = base.copy(bundle = base.bundle.copy(documents = listOf(base.bundle.documents.first().copy(title = "L", updatedAt = 5000))))
        val remote = base.copy(bundle = base.bundle.copy(documents = listOf(base.bundle.documents.first().copy(title = "R", updatedAt = 4000))))
        assertEquals("L", BackupCodec.merge(local, remote, "localWins", 0).bundle.documents.single().title)
        assertEquals("R", BackupCodec.merge(local, remote, "remoteWins", 0).bundle.documents.single().title)
        assertEquals("L", BackupCodec.merge(local, remote, "newerWins", 0).bundle.documents.single().title)
        assertNotNull(BackupCodec.merge(local, remote, "keepBoth", 0).bundle.documents.firstOrNull())
    }
}
