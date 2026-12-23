package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class WindowsHashTest {
    @Test
    fun matchesDesktopHasherForEmptyAndSmallInputs() {
        assertEquals("15130871412783076140", WindowsHash.ofBytes(ByteArray(0)))
        assertEquals("5378393838603134665", WindowsHash.ofBytes("abc".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun matchesDesktopHasherAcrossChunkBoundaries() {
        val data = ByteArray(70_000) { i -> (i % 251).toByte() }
        assertEquals("6136995682739964890", WindowsHash.ofBytes(data))
        val file = File.createTempFile("qn-hash-", ".bin")
        try {
            file.writeBytes(data)
            assertEquals("6136995682739964890", WindowsHash.ofFile(file))
            file.inputStream().use { assertEquals("6136995682739964890", WindowsHash.ofInputStream(it)) }
        } finally {
            file.delete()
        }
    }
}
