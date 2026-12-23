package com.quietnext.android.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class SyncState(
    val busy: Boolean = false,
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
        _state.value = _state.value.copy(busy = true, failed = false, missingBackup = false)
        scope.launch {
            val result = runCatching { manager.sync(action) }
            val failure = result.exceptionOrNull()
            val previous = _state.value
            _state.value = SyncState(
                busy = false,
                message = if (failure != null) {
                    if (failure is RemoteBackupMissingException) {
                        failure.message ?: "云端还没有 Windows 同步目录"
                    } else {
                        "同步失败：${failure.message ?: "未知错误"}"
                    }
                } else {
                    result.getOrNull()?.message
                },
                failed = failure != null,
                missingBackup = failure is RemoteBackupMissingException,
                nonce = previous.nonce + 1,
            )
            busy.set(false)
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
    }
}
