package com.quietnext.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportUtilsTest {
    @Test
    fun markdownTitleComesFromFirstHeading() {
        val (title, body) = ImportUtils.markdownTitleAndBody("file.md", "# 我的标题\n\n正文内容")
        assertEquals("我的标题", title)
        assertEquals("正文内容", body)
    }

    @Test
    fun markdownTitleFallsBackToFileName() {
        val (title, body) = ImportUtils.markdownTitleAndBody("notes.md", "没有标题的内容")
        assertEquals("notes", title)
        assertEquals("没有标题的内容", body)
    }

    @Test
    fun htmlConvertsToMarkdown() {
        val markdown = ImportUtils.htmlToMarkdown(
            "<h1>Title</h1><p>Hello <b>bold</b> and <a href=\"https://example.com\">link</a></p><ul><li>One</li><li>Two</li></ul><script>alert(1)</script>",
        )
        assertTrue(markdown.contains("# Title"))
        assertTrue(markdown.contains("**bold**"))
        assertTrue(markdown.contains("[link](https://example.com)"))
        assertTrue(markdown.contains("- One"))
        assertTrue(!markdown.contains("alert"))
    }

    @Test
    fun awsSignerEncodesAndSignsDeterministically() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", AwsV4Signer.sha256Hex(""))
        assertEquals("/bucket/a%20b/%E4%B8%AD%E6%96%87.txt", AwsV4Signer.canonicalUri("/bucket/a b/中文.txt"))
        val first = AwsV4Signer.sign(
            "PUT", "/bucket/key", "", "examplebucket.s3.amazonaws.com", "abc", "20260101T000000Z",
            "us-east-1", "AKID", "SECRET",
        )
        val second = AwsV4Signer.sign(
            "PUT", "/bucket/key", "", "examplebucket.s3.amazonaws.com", "abc", "20260101T000000Z",
            "us-east-1", "AKID", "SECRET",
        )
        assertEquals(first, second)
        assertTrue(first.startsWith("AWS4-HMAC-SHA256 Credential=AKID/20260101/us-east-1/s3/aws4_request"))
    }
}
