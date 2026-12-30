package com.quietnext.android.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class EpubBackupTest {
    @Test
    fun backupArchiveCarriesEpubBytesAndProgressMetadata() {
        val doc = DocumentEntity(
            id = "book-1",
            title = "图解算法",
            kind = DocKind.EPUB,
            sourceFormat = "epub",
            epubChapter = 3,
            epubStart = 5,
        )
        val archive = LibraryArchive(
            bundle = LibraryBundle(documents = listOf(doc)),
            assets = mapOf("a.png" to byteArrayOf(1, 2)),
            epubs = mapOf("book-1.epub" to byteArrayOf(9, 8, 7)),
        )
        val decoded = BackupCodec.decodeArchive(BackupCodec.encodeArchive(archive))
        assertEquals(1, decoded.bundle.documents.size)
        assertEquals("EPUB", decoded.bundle.documents[0].kind)
        assertEquals(3L, decoded.bundle.documents[0].epubChapter)
        assertEquals(5L, decoded.bundle.documents[0].epubStart)
        assertArrayEquals(byteArrayOf(9, 8, 7), decoded.epubs["book-1.epub"])
        assertArrayEquals(byteArrayOf(1, 2), decoded.assets["a.png"])
    }
}
