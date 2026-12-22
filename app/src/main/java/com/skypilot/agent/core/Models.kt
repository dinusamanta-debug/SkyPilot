package com.skypilot.agent.core

import java.util.UUID

enum class AiProvider(val displayName: String, val badge: String, val supportsLiveAudio: Boolean) {
    GEMINI_LIVE("Gemini Live", "Live Voice + Video", true),
    GEMINI_VISION("Gemini Vision", "Fast Vision Loop", false),
    OPENAI_VISION("OpenAI Vision", "GPT Vision Loop", false),
    CUSTOM_OPENAI("Custom Endpoint", "OpenAI-Compatible", false),
    DEMO("Demo Mode", "No API Key Needed", false)
}

enum class AgentMode(val displayName: String, val subtitle: String) {
    ACT("Act", "Controls taps, swipes & typing"),
    GUIDE("Guide", "Draws hints & arrows only")
}

enum class SessionPhase(val label: String) {
    IDLE("Ready"),
    CONNECTING("Connecting"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    ACTING("Acting"),
    WAITING_REVIEW("Review Required"),
    PAUSED("Paused"),
    ERROR("Attention")
}

enum class ActionSpeed(val displayName: String, val stepDelayMs: Long, val gestureDurationMs: Long, val cursorMoveMs: Long) {
    SLOW("Slow", 900L, 480L, 450L),
    NORMAL("Normal", 450L, 280L, 280L),
    FAST("Fast", 220L, 180L, 160L),
    TURBO("Turbo", 90L, 100L, 80L)
}

enum class AppLanguage(val displayName: String, val speechCode: String, val promptHint: String) {
    AUTO("Auto (BN / EN)", "en-US", "Reply in the same language the user speaks or types (Bengali, Banglish, or English)."),
    BENGALI("বাংলা (Bengali)", "bn-BD", "Always reply concisely in natural Bengali (বাংলা)."),
    ENGLISH("English", "en-US", "Always reply concisely in natural English.")
}

enum class LogKind {
    USER,
    ASSISTANT,
    ACTION,
    ANNOTATION,
    SAFETY,
    SYSTEM,
    ERROR
}

data class ActivityEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val kind: LogKind,
    val title: String,
    val detail: String = "",
    val latencyMs: Long? = null
)

sealed class OverlayAnnotation(
    open val id: String = UUID.randomUUID().toString(),
    open val expiresAtMs: Long = System.currentTimeMillis() + 6500L
) {
    data class Circle(
        override val id: String = UUID.randomUUID().toString(),
        val nx: Float,
        val ny: Float,
        val nRadius: Float = 65f,
        val label: String = "",
        val colorHex: String = "#38BDF8",
        override val expiresAtMs: Long = System.currentTimeMillis() + 7000L
    ) : OverlayAnnotation(id, expiresAtMs)

    data class Arrow(
        override val id: String = UUID.randomUUID().toString(),
        val fromNx: Float,
        val fromNy: Float,
        val toNx: Float,
        val toNy: Float,
        val label: String = "",
        val colorHex: String = "#38BDF8",
        override val expiresAtMs: Long = System.currentTimeMillis() + 7000L
    ) : OverlayAnnotation(id, expiresAtMs)

    data class Box(
        override val id: String = UUID.randomUUID().toString(),
        val leftN: Float,
        val topN: Float,
        val rightN: Float,
        val bottomN: Float,
        val label: String = "",
        val colorHex: String = "#818CF8",
        override val expiresAtMs: Long = System.currentTimeMillis() + 7000L
    ) : OverlayAnnotation(id, expiresAtMs)

    data class Note(
        override val id: String = UUID.randomUUID().toString(),
        val nx: Float,
        val ny: Float,
        val text: String,
        val bgColorHex: String = "#0F172A",
        val textColorHex: String = "#F8FAFC",
        override val expiresAtMs: Long = System.currentTimeMillis() + 8500L
    ) : OverlayAnnotation(id, expiresAtMs)
}

data class GhostCursorState(
    val visible: Boolean = false,
    val nx: Float = 500f,
    val ny: Float = 500f,
    val isTapping: Boolean = false,
    val label: String = "",
    val moveDurationMs: Long = 260L,
    val tapTimestampMs: Long = 0L
)

data class SafetyReviewRequest(
    val id: String = UUID.randomUUID().toString(),
    val actionTitle: String,
    val reason: String,
    val detail: String = ""
)

data class AppConfig(
    val provider: AiProvider = AiProvider.GEMINI_LIVE,
    val mode: AgentMode = AgentMode.ACT,
    val actionSpeed: ActionSpeed = ActionSpeed.NORMAL,
    val language: AppLanguage = AppLanguage.AUTO,
    val frameRateFps: Float = 1.0f,
    val pauseOnRiskyActions: Boolean = true,
    val speakReplies: Boolean = true,
    val showGhostCursor: Boolean = true,
    val customInstructions: String = "",
    val geminiModel: String = "gemini-4-hydrogen",
    val geminiLiveModel: String = "gemini-3.8-live",
    val openaiModel: String = "gpt-6.1-sol",
    val customBaseUrl: String = "https://openrouter.ai/api/v1",
    val customModel: String = "google/gemini-2.5-flash",
    val hasGeminiKey: Boolean = false,
    val hasOpenaiKey: Boolean = false,
    val hasCustomKey: Boolean = false
)

data class PermissionStatus(
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
    val micGranted: Boolean = false,
    val notificationsGranted: Boolean = false
) {
    val readyForDemo: Boolean get() = true
    val readyForOverlay: Boolean get() = overlayGranted
    val readyForFullControl: Boolean get() = accessibilityEnabled && overlayGranted
}

data class UiElementNode(
    val text: String,
    val contentDesc: String,
    val className: String,
    val viewId: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val leftN: Int,
    val topN: Int,
    val rightN: Int,
    val bottomN: Int
) {
    val centerNx: Float get() = (leftN + rightN) / 2f
    val centerNy: Float get() = (topN + bottomN) / 2f
    val label: String get() = text.ifBlank { contentDesc }.ifBlank { viewId.substringAfterLast('/') }
}

sealed class AgentAction {
    data class Tap(val nx: Float, val ny: Float, val reason: String = "") : AgentAction()
    data class LongPress(val nx: Float, val ny: Float, val durationMs: Long = 650L, val reason: String = "") : AgentAction()
    data class Swipe(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val durationMs: Long = 300L, val reason: String = "") : AgentAction()
    data class TypeText(val text: String, val pressEnter: Boolean = false, val reason: String = "") : AgentAction()
    data class GlobalAction(val name: String, val reason: String = "") : AgentAction()
    data class LaunchApp(val appQuery: String, val reason: String = "") : AgentAction()
    data class Annotate(val annotation: OverlayAnnotation) : AgentAction()
    data object ClearAnnotations : AgentAction()
    data class AskReview(val title: String, val reason: String, val detail: String = "") : AgentAction()
    data class Wait(val ms: Long) : AgentAction()
    data class Finish(val summary: String) : AgentAction()
}

data class VisionStepResponse(
    val thought: String = "",
    val say: String = "",
    val actions: List<AgentAction> = emptyList(),
    val done: Boolean = false
)

object CoordinateMapper {
    fun toPixelX(normalizedX: Float, screenWidth: Int): Float {
        val clamped = normalizedX.coerceIn(0f, 1000f)
        return (clamped / 1000f) * screenWidth.coerceAtLeast(1)
    }

    fun toPixelY(normalizedY: Float, screenHeight: Int): Float {
        val clamped = normalizedY.coerceIn(0f, 1000f)
        return (clamped / 1000f) * screenHeight.coerceAtLeast(1)
    }

    fun toNormalized(pixel: Int, screenSize: Int): Int {
        if (screenSize <= 0) return 0
        return ((pixel.toFloat() / screenSize.toFloat()) * 1000f).toInt().coerceIn(0, 1000)
    }
}
