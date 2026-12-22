package com.skypilot.agent.ai

import com.skypilot.agent.core.LogKind
import com.skypilot.agent.core.OverlayAnnotation
import com.skypilot.agent.core.SafetyReviewRequest
import com.skypilot.agent.core.SessionPhase
import com.skypilot.agent.core.SessionState
import kotlinx.coroutines.delay

/**
 * Built-in zero-key interactive showcase that demonstrates every ChatGPT Skydive capability
 * right on the user's screen: floating ghost cursor, pulsing circles, arrows, note cards,
 * activity log, and human-in-the-loop safety review.
 */
object DemoAgentRunner {

    suspend fun runShowcase(onSpeak: (String) -> Unit) {
        SessionState.clearAnnotations()
        SessionState.setPhase(SessionPhase.THINKING, "Demo • Scanning screen")
        SessionState.addLog(LogKind.USER, "Demo: Show me how SkyPilot works on screen")
        SessionState.addLog(LogKind.SYSTEM, "Running offline interactive showcase (no API key used)")
        delay(850)

        SessionState.setPhase(SessionPhase.ACTING, "Demo • Drawing hints")
        SessionState.addAnnotation(
            OverlayAnnotation.Note(
                nx = 500f,
                ny = 200f,
                text = "SkyPilot Live Overlay — I can circle, point & tap across any app!",
                bgColorHex = "#0F172A",
                textColorHex = "#38BDF8"
            )
        )
        SessionState.addLog(LogKind.ANNOTATION, "Placed guidance note overlay", "Top banner")
        onSpeak("Hi! I am SkyPilot. Watch how I guide you right on screen.")
        delay(1700)

        // Move ghost cursor and circle an area
        SessionState.showCursorAt(320f, 440f, label = "Scanning UI", moveDurationMs = 300L)
        delay(650)
        SessionState.addAnnotation(
            OverlayAnnotation.Circle(
                nx = 500f,
                ny = 520f,
                nRadius = 90f,
                label = "Live Tap Target",
                colorHex = "#38BDF8"
            )
        )
        SessionState.addLog(LogKind.ANNOTATION, "Highlighted center target", "Circle (500, 520)")
        delay(1300)

        // Draw arrow and show tap ripple
        SessionState.addAnnotation(
            OverlayAnnotation.Arrow(
                fromNx = 240f,
                fromNy = 380f,
                toNx = 475f,
                toNy = 495f,
                label = "Tap here",
                colorHex = "#818CF8"
            )
        )
        SessionState.showCursorAt(500f, 520f, label = "Tap", moveDurationMs = 240L, tap = true)
        SessionState.addLog(LogKind.ACTION, "Simulated tap gesture", "(500, 520)", latencyMs = 142L)
        delay(1500)

        // Highlight box
        SessionState.addAnnotation(
            OverlayAnnotation.Box(
                leftN = 120f,
                topN = 660f,
                rightN = 880f,
                bottomN = 790f,
                label = "Safety Pause Demo",
                colorHex = "#F59E0B"
            )
        )
        delay(900)

        // Safety review gate demonstration
        val approved = SessionState.awaitSafetyApproval(
            SafetyReviewRequest(
                actionTitle = "Send Demo Message?",
                reason = "SkyPilot always pauses before sending messages, deleting files, or payments.",
                detail = "Tap APPROVE to finish the demo or CANCEL to stop safely."
            )
        )

        SessionState.clearAnnotations()
        SessionState.hideCursor()

        if (approved) {
            SessionState.addLog(LogKind.ASSISTANT, "Demo complete! Add a Gemini or OpenAI API key in Settings for live control.")
            onSpeak("Demo complete! Add your API key in Settings anytime.")
            SessionState.setPhase(SessionPhase.IDLE, "Demo complete")
        } else {
            SessionState.addLog(LogKind.SYSTEM, "Safety pause worked — action cancelled.")
            SessionState.setPhase(SessionPhase.IDLE, "Cancelled safely")
        }
    }
}
