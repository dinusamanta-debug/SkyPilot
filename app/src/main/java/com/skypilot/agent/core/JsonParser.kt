package com.skypilot.agent.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses structured JSON responses from Vision models and strips markdown fences safely.
 */
object JsonParser {

    fun parseVisionResponse(rawText: String): VisionStepResponse {
        val cleaned = extractJsonObject(rawText)
        val obj = JSONObject(cleaned)
        val thought = obj.optString("thought", "")
        val say = obj.optString("say", "")
        val done = obj.optBoolean("done", false)

        val actionsList = mutableListOf<AgentAction>()
        val actionsArray = obj.optJSONArray("actions") ?: JSONArray()
        for (i in 0 until actionsArray.length()) {
            val a = actionsArray.optJSONObject(i) ?: continue
            parseActionObject(a)?.let { actionsList.add(it) }
        }

        // Also support top-level single "action" object if a smaller model returns it
        if (actionsList.isEmpty()) {
            obj.optJSONObject("action")?.let { single ->
                parseActionObject(single)?.let { actionsList.add(it) }
            }
        }

        return VisionStepResponse(
            thought = thought,
            say = say,
            actions = actionsList,
            done = done || actionsList.any { it is AgentAction.Finish }
        )
    }

    fun parseActionObject(a: JSONObject): AgentAction? {
        return when (a.optString("type").lowercase()) {
            "tap", "click" -> AgentAction.Tap(
                nx = a.optDouble("x", 500.0).toFloat(),
                ny = a.optDouble("y", 500.0).toFloat(),
                reason = a.optString("reason", "")
            )

            "long_press", "hold" -> AgentAction.LongPress(
                nx = a.optDouble("x", 500.0).toFloat(),
                ny = a.optDouble("y", 500.0).toFloat(),
                durationMs = a.optLong("duration_ms", 650L).coerceIn(400L, 2000L),
                reason = a.optString("reason", "")
            )

            "swipe", "scroll" -> {
                val direction = a.optString("direction", "").lowercase()
                if (direction.isNotBlank() && !a.has("x1")) {
                    val (x1, y1, x2, y2) = when (direction) {
                        "down" -> listOf(500f, 760f, 500f, 260f)
                        "up" -> listOf(500f, 280f, 500f, 780f)
                        "left" -> listOf(820f, 500f, 180f, 500f)
                        "right" -> listOf(180f, 500f, 820f, 500f)
                        else -> listOf(500f, 720f, 500f, 300f)
                    }
                    AgentAction.Swipe(x1, y1, x2, y2, a.optLong("duration_ms", 320L), a.optString("reason", "Scroll $direction"))
                } else {
                    AgentAction.Swipe(
                        x1 = a.optDouble("x1", 500.0).toFloat(),
                        y1 = a.optDouble("y1", 720.0).toFloat(),
                        x2 = a.optDouble("x2", 500.0).toFloat(),
                        y2 = a.optDouble("y2", 280.0).toFloat(),
                        durationMs = a.optLong("duration_ms", 320L).coerceIn(120L, 1200L),
                        reason = a.optString("reason", "")
                    )
                }
            }

            "type", "type_text", "input" -> AgentAction.TypeText(
                text = a.optString("text", ""),
                pressEnter = a.optBoolean("press_enter", false),
                reason = a.optString("reason", "")
            )

            "back" -> AgentAction.GlobalAction("back", a.optString("reason", "Navigate back"))
            "home" -> AgentAction.GlobalAction("home", a.optString("reason", "Go Home"))
            "recents" -> AgentAction.GlobalAction("recents", a.optString("reason", "Open Recents"))
            "notifications" -> AgentAction.GlobalAction("notifications", a.optString("reason", "Open Notifications"))
            "global_action" -> AgentAction.GlobalAction(
                name = a.optString("action", "back"),
                reason = a.optString("reason", "")
            )

            "open_app", "launch_app" -> AgentAction.LaunchApp(
                appQuery = a.optString("app", a.optString("name", "")),
                reason = a.optString("reason", "")
            )

            "circle", "annotate_circle" -> AgentAction.Annotate(
                OverlayAnnotation.Circle(
                    nx = a.optDouble("x", 500.0).toFloat(),
                    ny = a.optDouble("y", 500.0).toFloat(),
                    nRadius = a.optDouble("radius", 68.0).toFloat(),
                    label = a.optString("label", ""),
                    colorHex = sanitizeHex(a.optString("color", "#38BDF8"), "#38BDF8")
                )
            )

            "arrow", "annotate_arrow" -> AgentAction.Annotate(
                OverlayAnnotation.Arrow(
                    fromNx = a.optDouble("from_x", 500.0).toFloat(),
                    fromNy = a.optDouble("from_y", 300.0).toFloat(),
                    toNx = a.optDouble("to_x", 500.0).toFloat(),
                    toNy = a.optDouble("to_y", 500.0).toFloat(),
                    label = a.optString("label", ""),
                    colorHex = sanitizeHex(a.optString("color", "#38BDF8"), "#38BDF8")
                )
            )

            "box", "annotate_box" -> AgentAction.Annotate(
                OverlayAnnotation.Box(
                    leftN = a.optDouble("left", 150.0).toFloat(),
                    topN = a.optDouble("top", 350.0).toFloat(),
                    rightN = a.optDouble("right", 850.0).toFloat(),
                    bottomN = a.optDouble("bottom", 650.0).toFloat(),
                    label = a.optString("label", ""),
                    colorHex = sanitizeHex(a.optString("color", "#818CF8"), "#818CF8")
                )
            )

            "note", "annotate_note" -> AgentAction.Annotate(
                OverlayAnnotation.Note(
                    nx = a.optDouble("x", 500.0).toFloat(),
                    ny = a.optDouble("y", 220.0).toFloat(),
                    text = a.optString("text", ""),
                    bgColorHex = sanitizeHex(a.optString("bg_color", "#0F172A"), "#0F172A"),
                    textColorHex = sanitizeHex(a.optString("text_color", "#F8FAFC"), "#F8FAFC")
                )
            )

            "clear_annotations" -> AgentAction.ClearAnnotations

            "ask_confirmation", "review" -> AgentAction.AskReview(
                title = a.optString("title", "Confirm Action"),
                reason = a.optString("reason", "Please review before proceeding."),
                detail = a.optString("detail", "")
            )

            "wait" -> AgentAction.Wait(a.optLong("ms", 700L).coerceIn(100L, 4000L))

            "done", "finish", "finish_task" -> AgentAction.Finish(a.optString("summary", "Done!"))

            else -> null
        }
    }

    fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val withoutFence = if (trimmed.startsWith("```")) {
            trimmed
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .substringBeforeLast("```")
                .trim()
        } else trimmed

        val firstBrace = withoutFence.indexOf('{')
        val lastBrace = withoutFence.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return withoutFence.substring(firstBrace, lastBrace + 1)
        }
        return withoutFence
    }

    private fun sanitizeHex(value: String, fallback: String): String {
        val cleaned = value.trim()
        return if (cleaned.matches(Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$"))) cleaned else fallback
    }
}
