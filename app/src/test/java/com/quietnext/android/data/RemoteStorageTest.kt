package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteStorageTest {
    @Test
    fun keepsExplicitHttpEndpointWithPort() {
        val uri = normalizeS3Endpoint(" http://127.0.0.1:9000/ ")
        assertEquals("http", uri.scheme)
        assertEquals("127.0.0.1", uri.host)
        assertEquals(9000, uri.port)
    }

    @Test
    fun defaultsBareHostToHttps() {
        val uri = normalizeS3Endpoint("s3.example.com:9443")
        assertEquals("https", uri.scheme)
        assertEquals("s3.example.com", uri.host)
        assertEquals(9443, uri.port)
    }

    @Test
    fun acceptsUppercaseScheme() {
        val uri = normalizeS3Endpoint("HTTP://s3.example.com")
        assertEquals("http", uri.scheme.lowercase())
        assertEquals("s3.example.com", uri.host)
    }
}
