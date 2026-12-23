package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoTest {
    @Test
    fun encryptsAndDecryptsRoundTrip() {
        val payload = Crypto.encrypt("本地优先的笔记", "s3cret!")
        assertTrue(Crypto.isEncrypted(payload))
        assertFalse(payload.contains("本地优先"))
        assertEquals("本地优先的笔记", Crypto.decrypt(payload, "s3cret!"))
    }

    @Test(expected = Exception::class)
    fun wrongPasswordFails() {
        val payload = Crypto.encrypt("secret body", "correct")
        Crypto.decrypt(payload, "wrong")
    }
}
