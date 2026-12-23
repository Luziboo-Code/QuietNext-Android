package com.quietnext.android.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64

enum class SyncAction {
    UPLOAD,
    DOWNLOAD,
    BIDIRECTIONAL,
    OVERWRITE_REMOTE,
    OVERWRITE_LOCAL,
}

data class SyncReport(
    val uploaded: Boolean,
    val downloaded: Boolean,
    val documentCount: Int,
    val folderCount: Int,
    val message: String,
)

interface RemoteStorage {
    val label: String
    fun download(): ByteArray?
    fun upload(bytes: ByteArray)
}

class RemoteStorageException(message: String) : IOException(message)

internal fun normalizeS3Endpoint(endpoint: String): URI {
    val raw = endpoint.trim().trimEnd('/')
    val withScheme = if (
        raw.startsWith("http://", ignoreCase = true) ||
        raw.startsWith("https://", ignoreCase = true)
    ) {
        raw
    } else {
        "https://$raw"
    }
    return URI(withScheme)
}

class WebDavStorage(private val url: String, private val username: String, private val password: String, private val prefix: String) : RemoteStorage {
    override val label: String = "WebDAV"

    private val base: String = url.trim().trimEnd('/')
    private val folder: String = prefix.trim().trim('/').ifBlank { "QuietNext" }
    private val fileUrl: String = "$base/" + folder.split('/').joinToString("/") { AwsV4Signer.encodeRfc3986(it) } + "/quietnext-backup.zip"

    private fun authHeader(): String? {
        if (username.isBlank() && password.isBlank()) return null
        val token = Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
        return "Basic $token"
    }

    private fun open(method: String, target: String, followRedirects: Boolean = true): HttpURLConnection {
        val connection = URL(target).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 20_000
        connection.readTimeout = 90_000
        connection.instanceFollowRedirects = followRedirects
        connection.useCaches = false
        authHeader()?.let { connection.setRequestProperty("Authorization", it) }
        return connection
    }

    private fun ensureFolder() {
        val segments = folder.split('/').filter { it.isNotBlank() }
        var current = base
        for (segment in segments) {
            current += "/" + AwsV4Signer.encodeRfc3986(segment)
            val connection = open("MKCOL", current, followRedirects = false)
            try {
                val code = connection.responseCode
                if (code !in 200..299 && code != 405 && code != 409 && code != 301 && code != 302) {
                    throw RemoteStorageException("WebDAV 创建目录失败（HTTP $code）：${errorSnippet(connection)}")
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    override fun download(): ByteArray? {
        val connection = open("GET", fileUrl)
        try {
            val code = connection.responseCode
            if (code == 404) return null
            if (code !in 200..299) throw RemoteStorageException("WebDAV 下载失败（HTTP $code）：${errorSnippet(connection)}")
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    override fun upload(bytes: ByteArray) {
        ensureFolder()
        val connection = open("PUT", fileUrl)
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/zip")
            connection.setRequestProperty("Content-Length", bytes.size.toString())
            connection.outputStream.use { it.write(bytes) }
            val code = connection.responseCode
            if (code !in 200..299) throw RemoteStorageException("WebDAV 上传失败（HTTP $code）：${errorSnippet(connection)}")
        } finally {
            connection.disconnect()
        }
    }

    private fun errorSnippet(connection: HttpURLConnection): String {
        return runCatching {
            connection.errorStream?.bufferedReader()?.use { it.readText().take(280) }.orEmpty()
        }.getOrDefault("")
    }
}

class S3Storage(
    private val endpoint: String,
    private val bucket: String,
    private val region: String,
    private val accessKey: String,
    private val secretKey: String,
    prefix: String,
) : RemoteStorage {
    override val label: String = "S3"

    private val normalizedEndpoint: URI = normalizeS3Endpoint(endpoint)
    private val key: String = prefix.trim().trim('/').ifBlank { "QuietNext" } + "/quietnext-backup.zip"
    private val canonicalUri: String = AwsV4Signer.canonicalUri(
        (normalizedEndpoint.rawPath.orEmpty().trimEnd('/')) + "/" + bucket + "/" + key,
    )
    private val host: String = normalizedEndpoint.host + if (normalizedEndpoint.port > 0) ":${normalizedEndpoint.port}" else ""

    private fun request(method: String, payload: ByteArray?, payloadHash: String): HttpURLConnection {
        val scheme = normalizedEndpoint.scheme
        val target = URL("$scheme://$host$canonicalUri")
        val connection = target.openConnection() as HttpURLConnection
        val amzDate = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC)
            .format(Instant.now())
        val authorization = AwsV4Signer.sign(
            method = method,
            canonicalUri = canonicalUri,
            canonicalQuery = "",
            host = host,
            payloadHash = payloadHash,
            amzDate = amzDate,
            region = region.ifBlank { "us-east-1" },
            accessKey = accessKey,
            secretKey = secretKey,
        )
        connection.requestMethod = method
        connection.connectTimeout = 20_000
        connection.readTimeout = 90_000
        connection.instanceFollowRedirects = true
        connection.useCaches = false
        connection.setRequestProperty("x-amz-date", amzDate)
        connection.setRequestProperty("x-amz-content-sha256", payloadHash)
        connection.setRequestProperty("Authorization", authorization)
        if (payload != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/zip")
            connection.setRequestProperty("Content-Length", payload.size.toString())
            connection.outputStream.use { it.write(payload) }
        }
        return connection
    }

    override fun download(): ByteArray? {
        val emptyHash = AwsV4Signer.sha256Hex(ByteArray(0))
        val connection = request("GET", null, emptyHash)
        try {
            val code = connection.responseCode
            if (code == 404) return null
            if (code !in 200..299) throw RemoteStorageException("S3 下载失败（HTTP $code）：${errorSnippet(connection)}")
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    override fun upload(bytes: ByteArray) {
        val hash = AwsV4Signer.sha256Hex(bytes)
        val connection = request("PUT", bytes, hash)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw RemoteStorageException("S3 上传失败（HTTP $code）：${errorSnippet(connection)}")
        } finally {
            connection.disconnect()
        }
    }

    private fun errorSnippet(connection: HttpURLConnection): String {
        return runCatching {
            connection.errorStream?.bufferedReader()?.use { it.readText().take(280) }.orEmpty()
        }.getOrDefault("")
    }
}

class SyncManager(
    private val repository: QuietRepository,
    private val settingsStore: SettingsStore,
) {
    private fun storageFor(settings: AppSettings): RemoteStorage {
        return when (settings.syncProvider) {
            "webdav" -> {
                if (settings.syncUrl.isBlank()) throw RemoteStorageException("请先填写 WebDAV 地址")
                WebDavStorage(settings.syncUrl, settings.syncAccessKey, settings.syncSecretKey, settings.syncPrefix)
            }
            "s3" -> {
                if (settings.syncUrl.isBlank() || settings.syncBucket.isBlank() || settings.syncAccessKey.isBlank() || settings.syncSecretKey.isBlank()) {
                    throw RemoteStorageException("请完整填写 S3 地址、存储桶、Access Key 与 Secret Key")
                }
                S3Storage(
                    endpoint = settings.syncUrl,
                    bucket = settings.syncBucket,
                    region = settings.syncRegion,
                    accessKey = settings.syncAccessKey,
                    secretKey = settings.syncSecretKey,
                    prefix = settings.syncPrefix,
                )
            }
            else -> throw RemoteStorageException("请先在设置 › 同步中选择 WebDAV 或 S3")
        }
    }

    suspend fun sync(action: SyncAction): SyncReport = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        val storage = storageFor(settings)
        val now = System.currentTimeMillis()
        val local = repository.buildArchive()
        val localDocCount = local.bundle.documents.count { it.deletedAt == null }
        val localFolderCount = local.bundle.folders.size

        when (action) {
            SyncAction.UPLOAD -> {
                storage.upload(BackupCodec.encodeArchive(local))
                updateLastSync(now)
                SyncReport(true, false, localDocCount, localFolderCount, "已上传到 ${storage.label}")
            }
            SyncAction.OVERWRITE_REMOTE -> {
                storage.upload(BackupCodec.encodeArchive(local))
                updateLastSync(now)
                SyncReport(true, false, localDocCount, localFolderCount, "已覆盖云端（${storage.label}）")
            }
            SyncAction.DOWNLOAD, SyncAction.OVERWRITE_LOCAL -> {
                val remoteBytes = storage.download() ?: throw RemoteStorageException("云端没有找到 QuietNext 备份")
                val archive = BackupCodec.decodeArchive(remoteBytes)
                repository.importArchive(archive, createPreBackup = true)
                updateLastSync(now)
                SyncReport(
                    false,
                    true,
                    archive.bundle.documents.count { it.deletedAt == null },
                    archive.bundle.folders.size,
                    "已从 ${storage.label} 覆盖本地（已自动备份原资料库）",
                )
            }
            SyncAction.BIDIRECTIONAL -> {
                val remoteBytes = storage.download()
                if (remoteBytes == null) {
                    storage.upload(BackupCodec.encodeArchive(local))
                    updateLastSync(now)
                    SyncReport(true, false, localDocCount, localFolderCount, "云端为空，已上传本地资料库")
                } else {
                    val remote = BackupCodec.decodeArchive(remoteBytes)
                    val merged = BackupCodec.merge(local, remote, settings.syncConflict, settings.syncLastAt, now)
                    repository.importArchive(merged, createPreBackup = true)
                    storage.upload(BackupCodec.encodeArchive(merged))
                    updateLastSync(now)
                    SyncReport(
                        true,
                        true,
                        merged.bundle.documents.count { it.deletedAt == null },
                        merged.bundle.folders.size,
                        "双向同步完成：已合并本地与 ${storage.label}",
                    )
                }
            }
        }
    }

    private fun updateLastSync(time: Long) {
        settingsStore.update { it.copy(syncLastAt = time) }
    }
}

fun AppSettings.syncSummary(): String {
    val provider = when (syncProvider) {
        "webdav" -> "WebDAV"
        "s3" -> "S3"
        else -> "未配置"
    }
    val conflict = when (syncConflict) {
        "localWins" -> "以本机为准"
        "remoteWins" -> "以云端为准"
        "newerWins" -> "较新者优先"
        else -> "保留双方"
    }
    val target = if (syncProvider == "s3") "$syncUrl / $syncBucket" else syncUrl
    return JSONObject().put("provider", provider).put("target", target).put("conflict", conflict).toString()
}
