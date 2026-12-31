package io.github.yutils.suishengji

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import io.github.yutils.suishengji.ads.AdManager
import io.github.yutils.suishengji.core.data.AppDatabase
import io.github.yutils.suishengji.core.data.SettingsStore
import io.github.yutils.suishengji.core.data.SuiShengJiRepository
import io.github.yutils.suishengji.core.text.ChineseScriptConverter
import io.github.yutils.suishengji.engine.TranscriptionCoordinator

class AppContainer(val context: Context) {
    val settingsStore = SettingsStore(context)
    val appDb = AppDatabase(context)
    val repo = SuiShengJiRepository(context, appDb)
    val coordinator = TranscriptionCoordinator(context, settingsStore, repo, appDb)
    val scriptConverter = ChineseScriptConverter(context)
    val adManager = AdManager(context, settingsStore)

    init {
        adManager.onPrivacyStateChanged()
    }
}

class SuiShengJiApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Pure local initialization only: no analytics, no ad SDK init, no device IDs.
        container = AppContainer(this)
        io.github.yutils.suishengji.core.i18n.L10n.setLanguageSync(
            io.github.yutils.suishengji.core.i18n.L10n.resolveTag(container.settingsStore.settings.value.uiLang)
        )
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel("record_status", io.github.yutils.suishengji.core.i18n.L10n.t(getString(R.string.channel_record_name)), NotificationManager.IMPORTANCE_LOW).apply {
                    description = io.github.yutils.suishengji.core.i18n.L10n.t(getString(R.string.channel_record_desc))
                    setShowBadge(false)
                }
            )
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW && level != TRIM_MEMORY_UI_HIDDEN) {
            runCatching { container.coordinator.clearShareCaches() }
        }
    }

    companion object {
        lateinit var instance: SuiShengJiApp
            private set
    }
}
