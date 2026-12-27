package com.example

import android.app.Application
import com.example.ai.AiStateBus
import com.example.ai.DeviceAiProfiler
import com.example.capture.ScreenCaptureService
import com.example.core.SettingsRepository
import com.example.vision.PrototypeStore
import com.example.vision.VisualPrototypeLearner

class SpaceAcesApp : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var prototypeStore: PrototypeStore
        private set

    lateinit var prototypeLearner: VisualPrototypeLearner
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        prototypeStore = PrototypeStore(applicationContext)
        prototypeLearner = VisualPrototypeLearner(prototypeStore.load())
        AiStateBus.updateHardwareProfile(DeviceAiProfiler.inspect(applicationContext))
        ScreenCaptureService.ensureNotificationChannel(this)
    }
}
