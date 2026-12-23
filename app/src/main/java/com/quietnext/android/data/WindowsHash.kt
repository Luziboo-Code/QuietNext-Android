package com.quietnext.android.data

import java.io.File
import java.io.InputStream

/**
 * Matches the desktop app's file signature hash: Rust `DefaultHasher`
 * (SipHash-1-3 with zero keys) fed each 64 KiB chunk as length-prefixed data.
 */
object WindowsHash {
    private const val CHUNK_SIZE = 64 * 1024

    fun ofBytes(bytes: ByteArray): String {
        val hasher = Sip13()
        var offset = 0
        while (offset < bytes.size) {
            val count = minOf(CHUNK_SIZE, bytes.size - offset)
            hasher.writeLength(count.toLong())
            hasher.write(bytes, offset, count)
            offset += count
        }
        return java.lang.Long.toUnsignedString(hasher.finish())
    }

    fun ofFile(file: File): String {
        val hasher = Sip13()
        val buffer = ByteArray(CHUNK_SIZE)
        file.inputStream().use { input ->
            feed(hasher, input, buffer)
        }
        return java.lang.Long.toUnsignedString(hasher.finish())
    }

    fun ofInputStream(input: InputStream): String {
        val hasher = Sip13()
        feed(hasher, input, ByteArray(CHUNK_SIZE))
        return java.lang.Long.toUnsignedString(hasher.finish())
    }

    private fun feed(hasher: Sip13, input: InputStream, buffer: ByteArray) {
        while (true) {
            val count = input.read(buffer)
            if (count <= 0) break
            hasher.writeLength(count.toLong())
            hasher.write(buffer, 0, count)
        }
    }

    private class Sip13 {
        private var v0 = 0x736f6d6570736575L
        private var v1 = 0x646f72616e646f6dL
        private var v2 = 0x6c7967656e657261L
        private var v3 = 0x7465646279746573L
        private val tail = ByteArray(8)
        private var tailCount = 0
        private var totalLength = 0L

        fun writeLength(count: Long) {
            val bytes = ByteArray(8)
            for (i in 0 until 8) bytes[i] = (count ushr (8 * i)).toByte()
            write(bytes, 0, 8)
        }

        fun write(data: ByteArray, offset: Int, length: Int) {
            totalLength += length
            var i = offset
            val end = offset + length
            if (tailCount > 0) {
                while (tailCount < 8 && i < end) {
                    tail[tailCount++] = data[i++]
                }
                if (tailCount == 8) {
                    processBlock(tail, 0)
                    tailCount = 0
                }
            }
            while (i + 8 <= end) {
                processBlock(data, i)
                i += 8
            }
            while (i < end) {
                tail[tailCount++] = data[i++]
            }
        }

        private fun processBlock(source: ByteArray, offset: Int) {
            var m = 0L
            for (i in 0 until 8) {
                m = m or ((source[offset + i].toLong() and 0xFFL) shl (8 * i))
            }
            v3 = v3 xor m
            round()
            v0 = v0 xor m
        }

        fun finish(): Long {
            var block = (totalLength and 0xFFL) shl 56
            for (i in 0 until tailCount) {
                block = block or ((tail[i].toLong() and 0xFFL) shl (8 * i))
            }
            v3 = v3 xor block
            round()
            v0 = v0 xor block
            v2 = v2 xor 0xFFL
            repeat(3) { round() }
            return v0 xor v1 xor v2 xor v3
        }

        private fun round() {
            v0 += v1
            v1 = rotateLeft(v1, 13) xor v0
            v0 = rotateLeft(v0, 32)
            v2 += v3
            v3 = rotateLeft(v3, 16) xor v2
            v0 += v3
            v3 = rotateLeft(v3, 21) xor v0
            v2 += v1
            v1 = rotateLeft(v1, 17) xor v2
            v2 = rotateLeft(v2, 32)
        }

        private fun rotateLeft(value: Long, bits: Int): Long =
            (value shl bits) or (value ushr (64 - bits))
    }
}
