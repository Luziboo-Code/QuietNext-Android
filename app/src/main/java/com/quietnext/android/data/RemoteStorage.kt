package com.quietnext.android.data

import org.json.JSONObject
import java.io.IOException
import java.net.URI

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

class RemoteStorageException(message: String) : IOException(message)

class RemoteBackupMissingException(message: String) : IOException(message)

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

internal data class S3Target(
    val url: String,
    val host: String,
    val canonicalUri: String,
)

internal fun s3TargetForKey(endpoint: String, bucket: String, objectKey: String): S3Target {
    val uri = normalizeS3Endpoint(endpoint)
    val hostName = uri.host ?: throw IllegalArgumentException("S3 端点缺少主机名")
    val bucketName = bucket.trim().trim('/')
    val portPart = if (uri.port > 0) ":${uri.port}" else ""
    val awsVirtualHost = hostName == "s3.amazonaws.com" ||
        (
            hostName.startsWith("s3.") &&
                (hostName.endsWith(".amazonaws.com") || hostName.endsWith(".amazonaws.com.cn"))
            )
    val host = if (awsVirtualHost) "$bucketName.$hostName$portPart" else "$hostName$portPart"
    val basePath = uri.rawPath.orEmpty().trimEnd('/')
    val cleanKey = objectKey.trimStart('/')
    val path = AwsV4Signer.canonicalUri(
        if (awsVirtualHost) "$basePath/$cleanKey" else "$basePath/$bucketName/$cleanKey",
    )
    val scheme = uri.scheme.lowercase()
    return S3Target(url = "$scheme://$host$path", host = host, canonicalUri = path)
}

class SyncManager(
    private val repository: QuietRepository,
    private val settingsStore: SettingsStore,
) {
    private val windowsSync: WindowsSyncManager by lazy { WindowsSyncManager(repository, settingsStore) }

    suspend fun sync(action: SyncAction, onProgress: (String) -> Unit = {}): SyncReport =
        windowsSync.sync(action, onProgress)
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
