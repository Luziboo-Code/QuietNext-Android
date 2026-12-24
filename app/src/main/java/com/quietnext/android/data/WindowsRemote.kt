package com.quietnext.android.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.SSLSocketFactory
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64

interface WindowsObjectStore {
    val label: String
    fun get(path: String): ByteArray?
    fun put(path: String, bytes: ByteArray)
    fun delete(path: String)

    fun getToFile(path: String, target: File, onProgress: (Long, Long) -> Unit = { _, _ -> }): Boolean {
        val bytes = get(path) ?: return false
        target.writeBytes(bytes)
        onProgress(bytes.size.toLong(), bytes.size.toLong())
        return true
    }
}

private fun encodeRelativePath(path: String): String =
    path.trim().trimStart('/').split('/').filter { it.isNotBlank() }
        .joinToString("/") { AwsV4Signer.encodeRfc3986(it) }

private fun readErrorSnippet(connection: HttpURLConnection): String =
    runCatching { connection.errorStream?.use { stream -> stream.bufferedReader().readText().take(280) }.orEmpty() }
        .getOrDefault("")

private fun <T> retryIo(block: () -> T): T {
    var attempt = 0
    while (true) {
        try {
            return block()
        } catch (e: RemoteStorageException) {
            throw e
        } catch (e: IOException) {
            if (attempt >= 2) throw e
            attempt++
            try {
                Thread.sleep(300L * attempt)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw e
            }
        }
    }
}

class WindowsWebDavStore(
    url: String,
    private val username: String,
    private val password: String,
) : WindowsObjectStore {
    override val label: String = "WebDAV"

    private val base: String = url.trim().trimEnd('/')
    private val madeDirs = mutableSetOf<String>()

    private fun authHeader(): String? {
        if (username.isBlank() && password.isBlank()) return null
        val token = Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
        return "Basic $token"
    }

    private fun open(method: String, path: String, targetUrl: String = "$base/${encodeRelativePath(path)}"): HttpURLConnection {
        val connection = URL(targetUrl).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 20_000
        connection.readTimeout = 180_000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        authHeader()?.let { connection.setRequestProperty("Authorization", it) }
        return connection
    }

    private fun mkcol(path: String) {
        val target = URL("$base/${encodeRelativePath(path)}")
        val port = if (target.port > 0) target.port else target.defaultPort
        val factory = if (target.protocol.equals("https", ignoreCase = true)) {
            SSLSocketFactory.getDefault() as SSLSocketFactory
        } else {
            null
        }
        val socket: Socket = factory?.createSocket() ?: Socket()
        try {
            socket.connect(InetSocketAddress(target.host, port), 20_000)
            socket.soTimeout = 30_000
            val hostHeader = if (target.port > 0 && target.port != target.defaultPort) {
                "${target.host}:${target.port}"
            } else {
                target.host
            }
            val request = buildString {
                append("MKCOL ").append(target.file).append(" HTTP/1.1\r\n")
                append("Host: ").append(hostHeader).append("\r\n")
                authHeader()?.let { append("Authorization: ").append(it).append("\r\n") }
                append("Content-Length: 0\r\nConnection: close\r\n\r\n")
            }
            socket.getOutputStream().apply {
                write(request.toByteArray(Charsets.UTF_8))
                flush()
            }
            val statusLine = socket.getInputStream().bufferedReader(Charsets.UTF_8).readLine().orEmpty()
            val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: -1
            if (code !in 200..299 && code != 405 && code != 409 && code != 301 && code != 302) {
                throw RemoteStorageException("WebDAV 创建目录失败（HTTP $code）")
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    @Synchronized
    private fun ensureParent(path: String) {
        val parts = path.trim().trimStart('/').split('/').dropLast(1).filter { it.isNotBlank() }
        var current = ""
        for (part in parts) {
            current = if (current.isEmpty()) part else "$current/$part"
            if (!madeDirs.add(current)) continue
            retryIo { mkcol(current) }
        }
    }

    override fun get(path: String): ByteArray? = retryIo {
        val connection = open("GET", path)
        try {
            val code = connection.responseCode
            if (code == 404) {
                readErrorSnippet(connection)
                return@retryIo null
            }
            if (code !in 200..299) {
                val detail = readErrorSnippet(connection)
                throw RemoteStorageException("WebDAV 下载失败（HTTP $code）：$detail")
            }
            connection.inputStream.use { it.readBytes() }
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }

    override fun put(path: String, bytes: ByteArray) {
        ensureParent(path)
        retryIo {
            val connection = open("PUT", path)
            try {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/octet-stream")
                connection.setRequestProperty("Content-Length", bytes.size.toString())
                connection.outputStream.use { it.write(bytes) }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val detail = readErrorSnippet(connection)
                    throw RemoteStorageException("WebDAV 上传失败（HTTP $code）：$detail")
                }
                runCatching { connection.inputStream?.use { it.readBytes() } }
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
        }
    }

    override fun delete(path: String) {
        retryIo {
            val connection = open("DELETE", path)
            try {
                val code = connection.responseCode
                if (code != 404 && code !in 200..299) {
                    val detail = readErrorSnippet(connection)
                    throw RemoteStorageException("WebDAV 删除失败（HTTP $code）：$detail")
                }
                if (code != 404) runCatching { connection.inputStream?.use { it.readBytes() } }
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
        }
    }
}

class WindowsS3Store(
    endpoint: String,
    bucket: String,
    private val region: String,
    private val accessKey: String,
    private val secretKey: String,
    rootPrefix: String,
) : WindowsObjectStore {
    override val label: String = "S3"

    private val endpoint: String = endpoint
    private val bucket: String = bucket.trim().trim('/')
    private val rootPrefix: String = rootPrefix.trim().trim('/')

    private fun fullKey(path: String): String {
        val clean = path.trim().trimStart('/')
        return if (rootPrefix.isEmpty()) clean else "$rootPrefix/$clean"
    }

    private fun request(method: String, path: String, payload: ByteArray?, range: String? = null): HttpURLConnection {
        val target = s3TargetForKey(endpoint, bucket, fullKey(path))
        val connection = URL(target.url).openConnection() as HttpURLConnection
        val amzDate = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC)
            .format(Instant.now())
        val payloadHash = AwsV4Signer.sha256Hex(payload ?: ByteArray(0))
        val authorization = AwsV4Signer.sign(
            method = method,
            canonicalUri = target.canonicalUri,
            canonicalQuery = "",
            host = target.host,
            payloadHash = payloadHash,
            amzDate = amzDate,
            region = region.ifBlank { "us-east-1" },
            accessKey = accessKey,
            secretKey = secretKey,
            extraSignedHeaders = if (range != null) mapOf("range" to range) else emptyMap(),
        )
        connection.requestMethod = method
        connection.connectTimeout = 20_000
        connection.readTimeout = 180_000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("x-amz-date", amzDate)
        connection.setRequestProperty("x-amz-content-sha256", payloadHash)
        connection.setRequestProperty("Authorization", authorization)
        if (range != null) connection.setRequestProperty("Range", range)
        if (payload != null) {
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            connection.setRequestProperty("Content-Length", payload.size.toString())
        }
        return connection
    }

    override fun get(path: String): ByteArray? = retryIo {
        val connection = request("GET", path, null)
        try {
            val code = connection.responseCode
            if (code == 404) {
                val detail = readErrorSnippet(connection)
                if (detail.contains("NoSuchBucket", ignoreCase = true)) {
                    throw RemoteStorageException("S3 存储桶不存在或不可访问：$bucket")
                }
                if (detail.contains("AccessDenied", ignoreCase = true)) {
                    throw RemoteStorageException("S3 访问被拒绝（HTTP 404）：${detail.take(180)}")
                }
                return@retryIo null
            }
            if (code !in 200..299) {
                val detail = readErrorSnippet(connection)
                throw RemoteStorageException("S3 下载失败（HTTP $code）：$detail")
            }
            connection.inputStream.use { it.readBytes() }
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }

    override fun getToFile(path: String, target: File, onProgress: (Long, Long) -> Unit): Boolean = retryIo {
        val existing = if (target.isFile) target.length() else 0L
        val connection = request("GET", path, null, if (existing > 0) "bytes=$existing-" else null)
        try {
            val code = connection.responseCode
            if (code == 404) {
                val detail = readErrorSnippet(connection)
                if (detail.contains("NoSuchBucket", ignoreCase = true)) {
                    throw RemoteStorageException("S3 存储桶不存在或不可访问：$bucket")
                }
                if (detail.contains("AccessDenied", ignoreCase = true)) {
                    throw RemoteStorageException("S3 访问被拒绝（HTTP 404）：${detail.take(180)}")
                }
                return@retryIo false
            }
            if (code == 416 && existing > 0) {
                readErrorSnippet(connection)
                return@retryIo true
            }
            if (code !in 200..299) {
                val detail = readErrorSnippet(connection)
                throw RemoteStorageException("S3 下载失败（HTTP $code）：$detail")
            }
            val append = existing > 0 && code == 206
            if (!append && target.exists()) target.delete()
            val total = connection.getHeaderField("Content-Range")
                ?.substringAfter('/', "")?.toLongOrNull()
                ?: connection.contentLengthLong.takeIf { it > 0 }?.let { if (append) existing + it else it }
                ?: -1L
            val parent = target.parentFile
            if (parent != null) parent.mkdirs()
            var copied = if (append) existing else 0L
            connection.inputStream.use { input ->
                java.io.FileOutputStream(target, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        copied += count
                        onProgress(copied, total)
                    }
                }
            }
            true
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }

    override fun put(path: String, bytes: ByteArray) {
        retryIo {
            val connection = request("PUT", path, bytes)
            try {
                connection.doOutput = true
                connection.outputStream.use { it.write(bytes) }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val detail = readErrorSnippet(connection)
                    throw RemoteStorageException("S3 上传失败（HTTP $code）：$detail")
                }
                runCatching { connection.inputStream?.use { it.readBytes() } }
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
        }
    }

    override fun delete(path: String) {
        retryIo {
            val connection = request("DELETE", path, null)
            try {
                val code = connection.responseCode
                if (code != 404 && code !in 200..299) {
                    val detail = readErrorSnippet(connection)
                    throw RemoteStorageException("S3 删除失败（HTTP $code）：$detail")
                }
                if (code != 404) runCatching { connection.inputStream?.use { it.readBytes() } }
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
        }
    }
}

fun windowsObjectStore(settings: AppSettings): WindowsObjectStore {
    return when (settings.syncProvider) {
        "webdav" -> {
            if (settings.syncUrl.isBlank()) throw RemoteStorageException("请先填写 WebDAV 地址")
            WindowsWebDavStore(settings.syncUrl, settings.syncAccessKey, settings.syncSecretKey)
        }
        "s3" -> {
            if (settings.syncUrl.isBlank() || settings.syncBucket.isBlank() ||
                settings.syncAccessKey.isBlank() || settings.syncSecretKey.isBlank()
            ) {
                throw RemoteStorageException("请完整填写 S3 地址、存储桶、Access Key 与 Secret Key")
            }
            WindowsS3Store(
                endpoint = settings.syncUrl,
                bucket = settings.syncBucket,
                region = settings.syncRegion,
                accessKey = settings.syncAccessKey,
                secretKey = settings.syncSecretKey,
                rootPrefix = settings.syncPrefix,
            )
        }
        else -> throw RemoteStorageException("请先在设置 › 同步中选择 WebDAV 或 S3")
    }
}

internal fun windowsRemoteLabel(settings: AppSettings): String {
    val prefix = settings.syncPrefix.trim().trim('/')
    val root = if (prefix.isEmpty()) "" else "$prefix/"
    return when (settings.syncProvider) {
        "s3" -> "s3://${settings.syncBucket.trim().trim('/')}/$root"
        "webdav" -> settings.syncUrl.trim().trimEnd('/') + "/"
        else -> ""
    }
}
