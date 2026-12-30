package com.quietnext.android

import android.app.Application
import androidx.room.Room
import com.quietnext.android.data.AiClient
import com.quietnext.android.data.AppDatabase
import com.quietnext.android.data.AppPaths
import com.quietnext.android.data.ExportManager
import com.quietnext.android.data.QuietRepository
import com.quietnext.android.data.SettingsStore
import com.quietnext.android.data.SyncCoordinator
import com.quietnext.android.data.SyncManager
import com.quietnext.android.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(private val application: Application) {
    val database: AppDatabase = Room.databaseBuilder(
        application,
        AppDatabase::class.java,
        "quietnext.db",
    ).addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3).build()

    val paths: AppPaths = AppPaths(application)
    val settingsStore: SettingsStore = SettingsStore(application)
    val repository: QuietRepository = QuietRepository(application, database, paths, settingsStore)
    val aiClient: AiClient = AiClient(paths)
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val syncManager: SyncManager = SyncManager(repository, settingsStore)
    val syncCoordinator: SyncCoordinator = SyncCoordinator(syncManager, settingsStore, applicationScope)
    val exportManager: ExportManager = ExportManager(application)
    init {
        applicationScope.launch {
            runCatching { repository.seedIfNeeded() }
        }
        syncCoordinator.startAutoSync()
    }
}

class QuietNextApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderScheduler.ensureChannel(this)
    }
}
