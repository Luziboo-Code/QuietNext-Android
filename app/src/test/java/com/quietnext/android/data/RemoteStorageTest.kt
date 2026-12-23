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

    @Test
    fun syncObjectKeyUsesConfiguredPrefixAndDefault() {
        assertEquals("quietnext/quietnext-backup.zip", syncObjectKey(" /quietnext/ "))
        assertEquals("QuietNext/quietnext-backup.zip", syncObjectKey("   "))
    }

    @Test
    fun s3TargetUsesPathStyleForCustomEndpoint() {
        val target = s3Target("http://10.0.2.2:18080/", "qn-test", "QuietNext")
        assertEquals("http://10.0.2.2:18080/qn-test/QuietNext/quietnext-backup.zip", target.url)
        assertEquals("10.0.2.2:18080", target.host)
        assertEquals("/qn-test/QuietNext/quietnext-backup.zip", target.canonicalUri)
    }

    @Test
    fun s3TargetUsesVirtualHostForAwsEndpoints() {
        val target = s3Target("https://s3.us-east-1.amazonaws.com", "my-bucket", "QuietNext")
        assertEquals("https://my-bucket.s3.us-east-1.amazonaws.com/QuietNext/quietnext-backup.zip", target.url)
        assertEquals("my-bucket.s3.us-east-1.amazonaws.com", target.host)
        assertEquals("/QuietNext/quietnext-backup.zip", target.canonicalUri)
    }

    @Test
    fun s3TargetUsesVirtualHostForAwsChinaEndpoints() {
        val target = s3Target("https://s3.cn-north-1.amazonaws.com.cn", "my-bucket", "quietnext")
        assertEquals("https://my-bucket.s3.cn-north-1.amazonaws.com.cn/quietnext/quietnext-backup.zip", target.url)
        assertEquals("my-bucket.s3.cn-north-1.amazonaws.com.cn", target.host)
    }
}
