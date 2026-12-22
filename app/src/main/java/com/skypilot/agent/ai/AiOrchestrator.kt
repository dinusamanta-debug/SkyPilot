package com.skypilot.agent.ai

import android.content.Context
import com.skypilot.agent.accessibility.SkyPilotAccessibilityService
import com.skypilot.agent.accessibility.UiTreeExtractor
import com.skypilot.agent.audio.LiveAudioEngine
import com.skypilot.agent.audio.SpeechInputHelper
import com.skypilot.agent.audio.TtsHelper
import com.skypilot.agent.core.AgentAction
import com.skypilot.agent.core.AgentMode
import com.skypilot.agent.core.AiProvider
import com.skypilot.agent.core.AppConfig
import com.skypilot.agent.core.LogKind
import com.skypilot.agent.core.PreferencesStore
import com.skypilot.agent.core.SafetyGuard
import com.skypilot.agent.core.SessionPhase
import com.skypilot.agent.core.SessionState
import com.skypilot.agent.core.UiElementNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Central orchestrator connecting Accessibility control, Overlay annotations,
 * Audio I/O, SafetyGuard review gates, and AI providers (Gemini Live / Vision REST / Demo).
 */
class AiOrchestrator(
    private val context: Context,
    private val prefs: PreferencesStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val audioEngine = LiveAudioEngine(scope)
    private val speechHelper = SpeechInputHelper(context)
    private val ttsHelper = TtsHelper(context)
    private val visionClient = VisionAgentClient()

    private var activeTaskJob: Job? = null
    private var frameStreamJob: Job? = null

    private val liveClient = GeminiLiveClient(
        scope = scope,
        onAudio24k = { pcm -> audioEngine.playPcm24k(pcm) },
        onBargeIn = { audioEngine.flushPlayback() },
        onToolAction = { name, action -> executeAction(action, currentNodes = emptyList()) },
        onDisconnected = { reason ->
            frameStreamJob?.cancel()
            audioEngine.stopCapture()
            if (SessionState.isSessionActive.value) {
                SessionState.setPhase(SessionPhase.IDLE, reason)
                SessionState.setSessionActive(false)
            }
        }
    )

    fun startLiveSession(initialPrompt: String? = null) {
        val config = prefs.config.value
        val apiKey = prefs.activeApiKey()

        if (config.provider == AiProvider.DEMO) {
            startDemo()
            return
        }

        if (apiKey.isBlank() && config.provider != AiProvider.CUSTOM_OPENAI) {
            SessionState.setPhase(SessionPhase.ERROR, "API key required")
            SessionState.addLog(
                LogKind.ERROR,
                "Missing ${config.provider.displayName} API key",
                "Open Settings to add your key, or switch to Demo Mode."
            )
            return
        }

        stopSession(silent = true)
        SessionState.setSessionActive(true)
        SessionState.setActiveMode(config.mode)
        SessionState.setActiveProvider(config.provider)

        if (config.provider == AiProvider.GEMINI_LIVE) {
            startGeminiLive(apiKey, config, initialPrompt)
        } else {
            if (!initialPrompt.isNullOrBlank()) {
                submitPrompt(initialPrompt)
            } else {
                SessionState.setPhase(SessionPhase.LISTENING, "Ready • Tap MIC or TYPE")
                SessionState.addLog(LogKind.SYSTEM, "${config.provider.displayName} ready", "Use MIC or TYPE on the floating bar.")
            }
        }
    }

    private fun startGeminiLive(apiKey: String, config: AppConfig, initialPrompt: String?) {
        audioEngine.ensurePlayback()
        liveClient.connect(apiKey, config, initialPrompt)

        if (SessionState.permissions.value.micGranted) {
            audioEngine.startCapture { pcm ->
                liveClient.sendAudioPcm16(pcm)
            }
        }

        val frameDelayMs = (1000f / config.frameRateFps.coerceIn(0.5f, 2.0f)).toLong()
        frameStreamJob?.cancel()
        frameStreamJob = scope.launch(Dispatchers.IO) {
            while (isActive && SessionState.isSessionActive.value) {
                if (liveClient.isConnected) {
                    val service = SkyPilotAccessibilityService.instance
                    if (service != null) {
                        val jpeg = service.captureScreenshotJpeg(maxDimension = 640, quality = 56)
                        if (jpeg != null) liveClient.sendScreenFrame(jpeg)
                    }
                }
                delay(frameDelayMs)
            }
        }
    }

    fun startDemo() {
        stopSession(silent = true)
        SessionState.setSessionActive(true)
        SessionState.setActiveProvider(AiProvider.DEMO)
        activeTaskJob = scope.launch {
            try {
                DemoAgentRunner.runShowcase { line ->
                    if (prefs.config.value.speakReplies) {
                        ttsHelper.speak(line, prefs.config.value.language.speechCode)
                    }
                }
            } finally {
                SessionState.setSessionActive(false)
            }
        }
    }

    fun toggleMic() {
        val config = prefs.config.value
        if (config.provider == AiProvider.GEMINI_LIVE && liveClient.isConnected) {
            if (SessionState.isMicActive.value) {
                audioEngine.stopCapture()
                SessionState.setPhase(SessionPhase.PAUSED, "Mic muted")
            } else if (SessionState.permissions.value.micGranted) {
                audioEngine.startCapture { pcm -> liveClient.sendAudioPcm16(pcm) }
                SessionState.setPhase(SessionPhase.LISTENING, "Live • Listening")
            } else {
                SessionState.addLog(LogKind.ERROR, "Microphone permission not granted")
            }
            return
        }

        if (SessionState.isMicActive.value) {
            speechHelper.stop()
        } else {
            if (!SessionState.permissions.value.micGranted) {
                SessionState.addLog(LogKind.ERROR, "Microphone permission required")
                return
            }
            SessionState.setPhase(SessionPhase.LISTENING, "Listening...")
            speechHelper.startListening(
                languageCode = config.language.speechCode,
                onResult = { spoken -> submitPrompt(spoken) },
                onError = { err ->
                    SessionState.addLog(LogKind.SYSTEM, err)
                    SessionState.setPhase(SessionPhase.IDLE, "Ready")
                }
            )
        }
    }

    fun submitPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return

        val config = prefs.config.value
        SessionState.addLog(LogKind.USER, clean)

        if (config.provider == AiProvider.DEMO) {
            startDemo()
            return
        }

        if (config.provider == AiProvider.GEMINI_LIVE && liveClient.isConnected) {
            SessionState.setPhase(SessionPhase.THINKING, "Steering live...")
            liveClient.sendText(clean)
            return
        }

        val apiKey = prefs.activeApiKey()
        if (apiKey.isBlank() && config.provider != AiProvider.CUSTOM_OPENAI) {
            SessionState.setPhase(SessionPhase.ERROR, "API key required")
            SessionState.addLog(LogKind.ERROR, "Add your API key in Settings first")
            return
        }

        activeTaskJob?.cancel()
        SessionState.setSessionActive(true)
        activeTaskJob = scope.launch {
            runVisionLoop(clean, apiKey)
        }
    }

    private suspend fun runVisionLoop(goal: String, apiKey: String) {
        val history = mutableListOf<String>()
        val maxSteps = 14

        try {
            for (step in 1..maxSteps) {
                val config = prefs.config.value
                SessionState.setPhase(SessionPhase.THINKING, "Step $step • Reading screen")

                val service = SkyPilotAccessibilityService.instance
                val nodes = service?.captureUiNodes().orEmpty()
                val treeText = UiTreeExtractor.formatCompact(nodes)
                val screenshot = service?.captureScreenshotJpeg(maxDimension = 720, quality = 62)

                val startedAt = System.currentTimeMillis()
                val result = visionClient.nextStep(
                    config = config,
                    apiKey = apiKey,
                    goal = goal,
                    stepNumber = step,
                    activePackage = SessionState.lastPackageName.value,
                    uiTreeText = treeText,
                    recentHistory = history,
                    screenshotJpeg = screenshot
                )
                val latency = System.currentTimeMillis() - startedAt

                val stepResp = result.getOrElse { err ->
                    SessionState.addLog(LogKind.ERROR, "AI request failed", err.message ?: "Unknown error", latency)
                    SessionState.setPhase(SessionPhase.ERROR, "Error • Check Settings")
                    return
                }

                if (stepResp.thought.isNotBlank()) {
                    SessionState.addLog(LogKind.SYSTEM, stepResp.thought, latencyMs = latency)
                }
                if (stepResp.say.isNotBlank()) {
                    SessionState.addLog(LogKind.ASSISTANT, stepResp.say, latencyMs = latency)
                    if (config.speakReplies) {
                        ttsHelper.speak(stepResp.say, config.language.speechCode)
                    }
                }

                for (action in stepResp.actions) {
                    val outcome = executeAction(action, nodes)
                    history.add(outcome)
                    if (outcome == "cancelled_by_user" || action is AgentAction.Finish) {
                        SessionState.setPhase(SessionPhase.IDLE, if (outcome == "cancelled_by_user") "Cancelled" else "Done")
                        return
                    }
                    delay(config.actionSpeed.stepDelayMs)
                }

                if (stepResp.done || config.mode == AgentMode.GUIDE) {
                    SessionState.setPhase(SessionPhase.IDLE, "Done")
                    return
                }
            }
            SessionState.addLog(LogKind.SYSTEM, "Reached step limit ($maxSteps). Give another instruction to continue.")
            SessionState.setPhase(SessionPhase.IDLE, "Step limit reached")
        } finally {
            SessionState.hideCursor()
            SessionState.setSessionActive(false)
        }
    }

    private suspend fun executeAction(action: AgentAction, currentNodes: List<UiElementNode>): String {
        val config = prefs.config.value
        val service = SkyPilotAccessibilityService.instance

        // Safety gate for risky actions
        if (config.pauseOnRiskyActions && config.mode == AgentMode.ACT) {
            val nodesForCheck = if (currentNodes.isNotEmpty()) currentNodes else service?.captureUiNodes().orEmpty()
            val review = SafetyGuard.evaluate(action, nodesForCheck)
            if (review != null) {
                val approved = SessionState.awaitSafetyApproval(review)
                if (!approved) {
                    SessionState.setPhase(SessionPhase.PAUSED, "Cancelled")
                    return "cancelled_by_user"
                }
                SessionState.setPhase(SessionPhase.ACTING, "Approved • Executing")
            }
        }

        // Enforce Guide Mode safety (never touch screen)
        if (config.mode == AgentMode.GUIDE && action !is AgentAction.Annotate &&
            action !is AgentAction.ClearAnnotations && action !is AgentAction.Finish && action !is AgentAction.Wait
        ) {
            SessionState.addLog(LogKind.SYSTEM, "Guide mode blocked action: ${action.javaClass.simpleName}")
            return "blocked_in_guide_mode"
        }

        return when (action) {
            is AgentAction.Annotate -> {
                SessionState.addAnnotation(action.annotation)
                SessionState.addLog(LogKind.ANNOTATION, "Overlay: ${action.annotation.javaClass.simpleName}")
                "annotation_drawn"
            }

            AgentAction.ClearAnnotations -> {
                SessionState.clearAnnotations()
                SessionState.addLog(LogKind.ANNOTATION, "Cleared screen annotations")
                "annotations_cleared"
            }

            is AgentAction.Tap -> {
                if (config.showGhostCursor) {
                    SessionState.showCursorAt(action.nx, action.ny, action.reason, config.actionSpeed.cursorMoveMs, tap = true)
                    delay(config.actionSpeed.cursorMoveMs / 2)
                }
                SessionState.setPhase(SessionPhase.ACTING, action.reason.ifBlank { "Tapping..." })
                val ok = service?.tapNormalized(action.nx, action.ny) ?: false
                SessionState.addLog(LogKind.ACTION, "Tap (${action.nx.toInt()}, ${action.ny.toInt()})", action.reason)
                if (ok) "tapped_ok" else "accessibility_service_unavailable"
            }

            is AgentAction.LongPress -> {
                if (config.showGhostCursor) {
                    SessionState.showCursorAt(action.nx, action.ny, "Hold", config.actionSpeed.cursorMoveMs, tap = true)
                }
                val ok = service?.longPressNormalized(action.nx, action.ny, action.durationMs) ?: false
                SessionState.addLog(LogKind.ACTION, "Long press (${action.nx.toInt()}, ${action.ny.toInt()})", action.reason)
                if (ok) "long_pressed_ok" else "failed"
            }

            is AgentAction.Swipe -> {
                if (config.showGhostCursor) {
                    SessionState.showCursorAt(action.x1, action.y1, "Swipe", 140L)
                    delay(120L)
                    SessionState.showCursorAt(action.x2, action.y2, "", config.actionSpeed.gestureDurationMs)
                }
                val ok = service?.swipeNormalized(action.x1, action.y1, action.x2, action.y2, config.actionSpeed.gestureDurationMs) ?: false
                SessionState.addLog(LogKind.ACTION, "Swipe", action.reason)
                if (ok) "swiped_ok" else "failed"
            }

            is AgentAction.TypeText -> {
                val ok = service?.typeText(action.text, action.pressEnter) ?: false
                SessionState.addLog(LogKind.ACTION, "Typed \"${action.text.take(40)}\"", action.reason)
                if (ok) "typed_ok" else "no_editable_field"
            }

            is AgentAction.GlobalAction -> {
                val ok = service?.performNamedGlobalAction(action.name) ?: false
                SessionState.addLog(LogKind.ACTION, "System: ${action.name}", action.reason)
                if (ok) "global_${action.name}_ok" else "failed"
            }

            is AgentAction.LaunchApp -> {
                val ok = service?.launchAppByName(action.appQuery) ?: false
                SessionState.addLog(LogKind.ACTION, "Open app: ${action.appQuery}", action.reason)
                delay(750L)
                if (ok) "opened_${action.appQuery}" else "app_not_found"
            }

            is AgentAction.AskReview -> "approved"

            is AgentAction.Wait -> {
                delay(action.ms)
                "waited_${action.ms}ms"
            }

            is AgentAction.Finish -> {
                SessionState.addLog(LogKind.ASSISTANT, action.summary)
                "finished"
            }
        }
    }

    fun stopSession(reason: String = "Stopped", silent: Boolean = false) {
        activeTaskJob?.cancel()
        activeTaskJob = null
        frameStreamJob?.cancel()
        frameStreamJob = null
        liveClient.disconnect()
        audioEngine.flushPlayback()
        audioEngine.stopCapture()
        speechHelper.stop()
        ttsHelper.stop()
        SessionState.resolvePendingReview(false)
        SessionState.clearAnnotations()
        SessionState.hideCursor()
        SessionState.setSessionActive(false)
        if (!silent) {
            SessionState.setPhase(SessionPhase.IDLE, reason)
            SessionState.addLog(LogKind.SYSTEM, reason)
        }
    }

    fun shutdown() {
        stopSession(silent = true)
        audioEngine.release()
        ttsHelper.release()
    }
}
