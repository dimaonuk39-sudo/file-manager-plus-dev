package com.fmplus.dev

import android.app.Application
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.file.TrashRepository
import com.fmplus.dev.data.prefs.SettingsRepository
import com.fmplus.dev.data.shizuku.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {

    lateinit var settings: SettingsRepository
        private set
    lateinit var trash: TrashRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsRepository(this)
        trash = TrashRepository(this)
        ShizukuManager.init()
        // Пробрасываем настройки в нижележащие слои (Data), чтобы не тащить ViewModel в репозитории
        appScope.launch {
            settings.settings.collect { s ->
                FileRepository.rootEnabled = s.rootEnabled && s.useRoot
                ShizukuManager.loggingEnabled = s.shizukuLogging
                httpLogging = s.httpLogging
            }
        }
    }

    companion object {
        lateinit var instance: App
            private set

        @Volatile
        var httpLogging: Boolean = false
    }
}
