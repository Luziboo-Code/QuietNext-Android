package com.quietnext.android.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

data class SyncState(
    val busy: Boolean = false,
    val progress: String? = null,
    val message: String? = null,
    val failed: Boolean = false,
    val missingBackup: Boolean = false,
    val nonce: Long = 0L,
)

class SyncCoordinator(
    private val manager: SyncManager,
    private val settingsStore: SettingsStore,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state.asStateFlow()
    private val busy = AtomicBoolean(false)
    private var lastAutoAttemptAt = 0L

    fun request(action: SyncAction): Boolean {
        if (!busy.compareAndSet(false, true)) return false
        _state.value = _state.value.copy(
            busy = true,
            progress = "准备同步…",
            message = null,
            failed = false,
            missingBackup = false,
        )
        scope.launch {
            var failure: Throwable? = null
            var report: SyncReport? = null
            try {
                val result = runCatching {
                    withTimeout(SYNC_TIMEOUT_MS) {
                        manager.sync(action) { step ->
                            _state.value = _state.value.copy(busy = true, progress = step)
                        }
                    }
                }
                report = result.getOrNull()
                failure = result.exceptionOrNull()
            } catch (t: Throwable) {
                failure = t
            } finally {
                val previous = _state.value
                val timedOut = failure is kotlinx.coroutines.TimeoutCancellationException
                _state.value = SyncState(
                    busy = false,
                    progress = null,
                    message = when {
                        timedOut -> "同步超时，请检查网络与云端配置"
                        failure is RemoteBackupMissingException -> failure.message ?: "云端还没有 Windows 同步目录"
                        failure != null -> "同步失败：${syncFailureText(failure)}"
                        else -> report?.message
                    },
                    failed = failure != null,
                    missingBackup = failure is RemoteBackupMissingException,
                    nonce = previous.nonce + 1,
                )
                busy.set(false)
            }
        }
        return true
    }

    fun startAutoSync() {
        scope.launch {
            while (isActive) {
                val current = settingsStore.settings.value
                val now = System.currentTimeMillis()
                if (current.syncAuto && current.syncProvider != "none" &&
                    now - current.syncLastAt >= AUTO_SYNC_INTERVAL &&
                    now - lastAutoAttemptAt >= AUTO_SYNC_INTERVAL
                ) {
                    lastAutoAttemptAt = now
                    request(SyncAction.BIDIRECTIONAL)
                }
                delay(AUTO_SYNC_CHECK_INTERVAL)
            }
        }
    }

    companion object {
        const val AUTO_SYNC_INTERVAL = 5 * 60 * 1000L
        private const val AUTO_SYNC_CHECK_INTERVAL = 10_000L
        private const val SYNC_TIMEOUT_MS = 30 * 60 * 1000L
    }
}

private fun syncFailureText(failure: Throwable): String {
    val raw = failure.message?.takeIf { it.isNotBlank() }
    return when {
        failure is SocketTimeoutException -> "网络超时，请检查网络或云端服务"
        failure is IOException -> "网络连接中断（${raw ?: failure.javaClass.simpleName}），请检查网络后重试"
        else -> raw ?: "未知错误"
    }
}
