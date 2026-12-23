package com.quietnext.android.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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
    fun s3TargetUsesPathStyleForCustomEndpoint() {
        val target = s3TargetForKey("http://10.0.2.2:18080/", "qn-test", "QuietNext/quietnext-backup.zip")
        assertEquals("http://10.0.2.2:18080/qn-test/QuietNext/quietnext-backup.zip", target.url)
        assertEquals("10.0.2.2:18080", target.host)
        assertEquals("/qn-test/QuietNext/quietnext-backup.zip", target.canonicalUri)
    }

    @Test
    fun s3TargetUsesVirtualHostForAwsEndpoints() {
        val target = s3TargetForKey("https://s3.us-east-1.amazonaws.com", "my-bucket", "QuietNext/quietnext-backup.zip")
        assertEquals("https://my-bucket.s3.us-east-1.amazonaws.com/QuietNext/quietnext-backup.zip", target.url)
        assertEquals("my-bucket.s3.us-east-1.amazonaws.com", target.host)
        assertEquals("/QuietNext/quietnext-backup.zip", target.canonicalUri)
    }

    @Test
    fun s3TargetUsesVirtualHostForAwsChinaEndpoints() {
        val target = s3TargetForKey("https://s3.cn-north-1.amazonaws.com.cn", "my-bucket", "quietnext/quietnext-backup.zip")
        assertEquals("https://my-bucket.s3.cn-north-1.amazonaws.com.cn/quietnext/quietnext-backup.zip", target.url)
        assertEquals("my-bucket.s3.cn-north-1.amazonaws.com.cn", target.host)
    }

    @Test
    fun manifestSignatureIsStableAndDetectsContentChanges() {
        val entry = JSONObject()
            .put("size", 452)
            .put("modified", 1_798_050_932_819_000_000L)
            .put("hash", 3_944_710_218_691_876_723L)
        val same = JSONObject(entry.toString())
        val changed = JSONObject(entry.toString()).put("hash", 3_944_710_218_691_876_724L)
        assertEquals(manifestObjectSig(entry), manifestObjectSig(same))
        assertNotEquals(manifestObjectSig(entry), manifestObjectSig(changed))
        assertEquals("", manifestObjectSig(JSONObject()))
        assertEquals("", manifestObjectSig(null))
    }

    @Test
    fun remoteMetadataSignatureSkipsOnlyUnchangedPathMetaAndManifest() {
        val meta = WinMeta(id = "doc-1", created = 100, modified = 200)
        val entry = JSONObject().put("size", 1941).put("modified", 9000L).put("hash", 1234L)
        val baseline = remoteMetadataSig("Playground.xml", meta, entry)
        assertEquals(baseline, remoteMetadataSig("Playground.xml", meta, JSONObject(entry.toString())))
        assertNotEquals(baseline, remoteMetadataSig("Other.xml", meta, entry))
        assertNotEquals(baseline, remoteMetadataSig("Playground.xml", meta.copy(modified = 201), entry))
        assertNotEquals(
            baseline,
            remoteMetadataSig("Playground.xml", meta, JSONObject(entry.toString()).put("hash", 1235L)),
        )
        assertEquals("", remoteMetadataSig("Playground.xml", meta, null))
    }

    @Test
    fun manifestEntryMatchesLocalAssetBytes() {
        val bytes = "local asset content".toByteArray(Charsets.UTF_8)
        val hash = WindowsHash.ofBytes(bytes)
        val entry = JSONObject().put("size", bytes.size.toLong()).put("modified", 1L).put("hash", hash)
        org.junit.Assert.assertTrue(manifestObjectMatchesBytes(entry, bytes))
        org.junit.Assert.assertFalse(manifestObjectMatchesBytes(entry, bytes + 1))
        org.junit.Assert.assertFalse(manifestObjectMatchesBytes(JSONObject(), bytes))
        org.junit.Assert.assertFalse(manifestObjectMatchesBytes(null, bytes))
    }

    @Test
    fun sanitizesLargeManifestHashesAndWritesThemBackAsNumbers() {
        val raw = """
            {"files":{"a":{"size":169274,"modified":1797076609342692400,"hash":12964119685327252076}}}
        """.trimIndent()
        val parsed = JSONObject(sanitizeManifestJson(raw))
        val entry = parsed.getJSONObject("files").getJSONObject("a")
        assertEquals("12964119685327252076", manifestHashToken(entry))
        val written = JSONObject().put("files", manifestFilesForWrite(parsed.getJSONObject("files"))).toString()
        org.junit.Assert.assertTrue(written.contains("\"hash\":12964119685327252076"))
        org.junit.Assert.assertFalse(written.contains("\"hash\":\"129641"))
        org.junit.Assert.assertFalse(manifestObjectMatchesValues(entry, 169274, "15802767753730358020"))
    }

    @Test
    fun skipsWindowsThumbnailCacheAssets() {
        assertTrue(isSyncedAssetPath(".assets/7af34bc7-6eae-4c69-8bcc-9781eef684f3.jpg"))
        assertTrue(isSyncedAssetPath(".assets/files/id/document.pdf"))
        org.junit.Assert.assertFalse(isSyncedAssetPath(".assets/thumbs/dabb2f02b10e1e80/page.png"))
        org.junit.Assert.assertFalse(isSyncedAssetPath("Personal/note.xml"))
    }

    @Test
    fun signsRangeHeaderForResumableDownloads() {
        val base = AwsV4Signer.sign(
            method = "GET",
            canonicalUri = "/bucket/file.bin",
            canonicalQuery = "",
            host = "127.0.0.1:9000",
            payloadHash = AwsV4Signer.sha256Hex(""),
            amzDate = "20261224T000000Z",
            region = "cn-north-1",
            accessKey = "key",
            secretKey = "secret",
        )
        val ranged = AwsV4Signer.sign(
            method = "GET",
            canonicalUri = "/bucket/file.bin",
            canonicalQuery = "",
            host = "127.0.0.1:9000",
            payloadHash = AwsV4Signer.sha256Hex(""),
            amzDate = "20261224T000000Z",
            region = "cn-north-1",
            accessKey = "key",
            secretKey = "secret",
            extraSignedHeaders = mapOf("Range" to "bytes=100-"),
        )
        assertNotEquals(base, ranged)
        assertTrue(ranged.contains("SignedHeaders=host;range;x-amz-content-sha256;x-amz-date"))
    }

    @Test
    fun assetMetadataSignatureDetectsManifestAndPathChanges() {
        val entry = JSONObject().put("size", 435).put("modified", 1000L).put("hash", 55L)
        val baseline = assetMetadataSig(".assets/guides/meeting-notes.md", entry)
        assertEquals(baseline, assetMetadataSig(".assets/guides/meeting-notes.md", JSONObject(entry.toString())))
        assertNotEquals(baseline, assetMetadataSig(".assets/guides/other.md", entry))
        assertNotEquals(
            baseline,
            assetMetadataSig(".assets/guides/meeting-notes.md", JSONObject(entry.toString()).put("size", 452)),
        )
        assertEquals("", assetMetadataSig(".assets/guides/meeting-notes.md", null))
    }
}
