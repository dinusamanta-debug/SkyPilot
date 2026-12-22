package com.skypilot.agent

import android.app.Application
import com.skypilot.agent.ai.AiOrchestrator
import com.skypilot.agent.core.PreferencesStore
import com.skypilot.agent.core.SessionState

class SkyPilotApp : Application() {

    lateinit var prefs: PreferencesStore
        private set

    lateinit var orchestrator: AiOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = PreferencesStore(this)
        SessionState.setActiveMode(prefs.config.value.mode)
        SessionState.setActiveProvider(prefs.config.value.provider)
        orchestrator = AiOrchestrator(this, prefs)
    }

    override fun onTerminate() {
        orchestrator.shutdown()
        super.onTerminate()
    }

    companion object {
        lateinit var instance: SkyPilotApp
            private set
    }
}
