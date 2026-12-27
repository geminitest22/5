package com.example

import android.app.Application
import com.example.bot.BotStateBus
import com.example.bot.BoxCollectorBus
import com.example.bot.LearnedBoxRegistry
import com.example.capture.ScreenCaptureService
import com.example.core.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SpaceAcesApp : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        ScreenCaptureService.ensureNotificationChannel(this)
        appScope.launch {
            val saved = settingsRepository.settingsFlow.first()
            LearnedBoxRegistry.setAll(saved.learnedBoxes)
            BotStateBus.updateConfig(BoxCollectorBus.enforceBoxOnly(saved.botConfig))
        }
    }
}
