package com.quietnext.android.data

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object AwsV4Signer {
    const val ALGORITHM = "AWS4-HMAC-SHA256"
    const val SERVICE = "s3"

    fun sha256Hex(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun hmacSha256(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun canonicalUri(path: String): String {
        val withSlash = if (path.startsWith("/")) path else "/$path"
        return withSlash.split("/").joinToString("/") { segment ->
            encodeRfc3986(segment)
        }.ifBlank { "/" }
    }

    fun encodeRfc3986(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder()
        for (byte in bytes) {
            val c = byte.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
                out.append(ch)
            } else {
                out.append('%').append("%02X".format(c))
            }
        }
        return out.toString()
    }

    fun sign(
        method: String,
        canonicalUri: String,
        canonicalQuery: String,
        host: String,
        payloadHash: String,
        amzDate: String,
        region: String,
        accessKey: String,
        secretKey: String,
        service: String = SERVICE,
        extraSignedHeaders: Map<String, String> = emptyMap(),
    ): String {
        val date = amzDate.take(8)
        val headers = buildMap {
            put("host", host.trim())
            putAll(extraSignedHeaders.mapKeys { it.key.lowercase() })
            put("x-amz-content-sha256", payloadHash)
            put("x-amz-date", amzDate)
        }
        val signedHeaders = headers.keys.sorted().joinToString(";")
        val canonicalHeaders = headers.keys.sorted().joinToString("") { name ->
            "$name:${headers.getValue(name)}\n"
        }
        val canonicalRequest = listOf(
            method.uppercase(),
            canonicalUri,
            canonicalQuery,
            canonicalHeaders,
            signedHeaders,
            payloadHash,
        ).joinToString("\n")
        val scope = "$date/$region/$service/aws4_request"
        val stringToSign = listOf(
            ALGORITHM,
            amzDate,
            scope,
            sha256Hex(canonicalRequest),
        ).joinToString("\n")
        var key = hmacSha256(("AWS4$secretKey").toByteArray(Charsets.UTF_8), date)
        key = hmacSha256(key, region)
        key = hmacSha256(key, service)
        key = hmacSha256(key, "aws4_request")
        val signature = hex(hmacSha256(key, stringToSign))
        return "$ALGORITHM Credential=$accessKey/$scope, SignedHeaders=$signedHeaders, Signature=$signature"
    }
}
