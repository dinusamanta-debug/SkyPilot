package com.skypilot.agent.ai

import android.util.Base64
import com.skypilot.agent.core.AgentAction
import com.skypilot.agent.core.AppConfig
import com.skypilot.agent.core.JsonParser
import com.skypilot.agent.core.LogKind
import com.skypilot.agent.core.SessionPhase
import com.skypilot.agent.core.SessionState
import com.skypilot.agent.core.SystemPrompts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Bidirectional WebSocket client for Gemini Live API (BidiGenerateContent).
 * Streams raw 16 kHz PCM microphone audio + ~1 FPS JPEG screen frames and handles
 * native 24 kHz audio replies + real-time device-control tool calls.
 */
class GeminiLiveClient(
    private val scope: CoroutineScope,
    private val onAudio24k: (ByteArray) -> Unit,
    private val onBargeIn: () -> Unit,
    private val onToolAction: suspend (name: String, action: AgentAction) -> String,
    private val onDisconnected: (String) -> Unit
) {

    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var setupComplete = false

    val isConnected: Boolean get() = webSocket != null && setupComplete

    fun connect(apiKey: String, config: AppConfig, initialPrompt: String? = null) {
        disconnect()
        setupComplete = false
        val url = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"
        val request = Request.Builder().url(url).build()

        SessionState.setPhase(SessionPhase.CONNECTING, "Connecting live...")
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                val setup = buildSetupPayload(config)
                ws.send(setup.toString())
                SessionState.addLog(LogKind.SYSTEM, "Connected to ${config.geminiLiveModel}", "Streaming voice & screen live")
                if (!initialPrompt.isNullOrBlank()) {
                    scope.launch(Dispatchers.IO) {
                        kotlinx.coroutines.delay(500)
                        sendText(initialPrompt)
                    }
                }
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleServerMessage(text)
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                setupComplete = false
                webSocket = null
                onDisconnected(reason.ifBlank { "Session closed" })
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                setupComplete = false
                webSocket = null
                val msg = t.message ?: "Connection failed"
                SessionState.addLog(LogKind.ERROR, "Live connection failed", msg)
                onDisconnected(msg)
            }
        })
    }

    fun sendAudioPcm16(pcmBytes: ByteArray) {
        val ws = webSocket ?: return
        if (!setupComplete) return
        val b64 = Base64.encodeToString(pcmBytes, Base64.NO_WRAP)
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "audio",
                JSONObject()
                    .put("data", b64)
                    .put("mimeType", "audio/pcm;rate=16000")
            )
        )
        ws.send(payload.toString())
    }

    fun sendScreenFrame(jpegBytes: ByteArray) {
        val ws = webSocket ?: return
        if (!setupComplete) return
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "video",
                JSONObject()
                    .put("data", b64)
                    .put("mimeType", "image/jpeg")
            )
        )
        ws.send(payload.toString())
    }

    fun sendText(text: String) {
        val ws = webSocket ?: return
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put("text", text)
        )
        ws.send(payload.toString())
    }

    fun disconnect() {
        setupComplete = false
        val ws = webSocket
        webSocket = null
        ws?.close(1000, "User stopped")
    }

    private fun handleServerMessage(raw: String) {
        val msg = runCatching { JSONObject(raw) }.getOrNull() ?: return

        if (msg.has("setupComplete")) {
            setupComplete = true
            SessionState.setPhase(SessionPhase.LISTENING, "Live • Listening")
            return
        }

        msg.optJSONObject("serverContent")?.let { content ->
            if (content.optBoolean("interrupted", false)) {
                onBargeIn()
                SessionState.setPhase(SessionPhase.LISTENING, "Listening...")
            }

            content.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val inline = part.optJSONObject("inlineData")
                    if (inline != null && inline.optString("mimeType").startsWith("audio/")) {
                        val b64 = inline.optString("data")
                        if (b64.isNotBlank()) {
                            onAudio24k(Base64.decode(b64, Base64.DEFAULT))
                        }
                    }
                    val txt = part.optString("text", "")
                    if (txt.isNotBlank()) {
                        SessionState.addLog(LogKind.ASSISTANT, txt)
                    }
                }
            }

            content.optJSONObject("outputTranscription")?.optString("text", "")?.takeIf { it.isNotBlank() }?.let {
                SessionState.addLog(LogKind.ASSISTANT, it)
            }
            content.optJSONObject("inputTranscription")?.optString("text", "")?.takeIf { it.isNotBlank() }?.let {
                SessionState.addLog(LogKind.USER, it)
            }

            if (content.optBoolean("turnComplete", false)) {
                SessionState.setPhase(SessionPhase.LISTENING, "Live • Listening")
            }
        }

        msg.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
            scope.launch(Dispatchers.Default) {
                val responses = JSONArray()
                for (i in 0 until calls.length()) {
                    val call = calls.optJSONObject(i) ?: continue
                    val id = call.optString("id")
                    val name = call.optString("name")
                    val args = call.optJSONObject("args") ?: JSONObject()
                    val typedArgs = JSONObject(args.toString()).put("type", name)
                    val action = JsonParser.parseActionObject(typedArgs)
                    val resultText = if (action != null) {
                        onToolAction(name, action)
                    } else {
                        "unknown_tool: $name"
                    }
                    responses.put(
                        JSONObject()
                            .put("id", id)
                            .put("name", name)
                            .put("response", JSONObject().put("result", resultText))
                    )
                }
                val reply = JSONObject().put(
                    "toolResponse",
                    JSONObject().put("functionResponses", responses)
                )
                webSocket?.send(reply.toString())
            }
        }
    }

    private fun buildSetupPayload(config: AppConfig): JSONObject {
        val modelId = config.geminiLiveModel.trim().ifBlank { "gemini-3.8-live" }
        val setup = JSONObject()
            .put("model", "models/$modelId")
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", SystemPrompts.liveSystemInstruction(config)))
                )
            )
            .put(
                "tools",
                JSONArray().put(
                    JSONObject().put("functionDeclarations", buildToolDeclarations())
                )
            )

        return JSONObject().put("setup", setup)
    }

    private fun buildToolDeclarations(): JSONArray {
        return JSONArray()
            .put(
                fnDecl(
                    "tap",
                    "Tap the Android screen at normalized coordinates (0..1000).",
                    props = JSONObject()
                        .put("x", numProp("Normalized X (0..1000)"))
                        .put("y", numProp("Normalized Y (0..1000)"))
                        .put("reason", strProp("Short label of what you are tapping")),
                    required = listOf("x", "y")
                )
            )
            .put(
                fnDecl(
                    "long_press",
                    "Long-press the screen at normalized coordinates.",
                    props = JSONObject()
                        .put("x", numProp("Normalized X (0..1000)"))
                        .put("y", numProp("Normalized Y (0..1000)"))
                        .put("reason", strProp("Why long pressing")),
                    required = listOf("x", "y")
                )
            )
            .put(
                fnDecl(
                    "swipe",
                    "Scroll or swipe in a direction: down, up, left, or right.",
                    props = JSONObject()
                        .put("direction", strProp("down, up, left, or right"))
                        .put("reason", strProp("Short reason")),
                    required = listOf("direction")
                )
            )
            .put(
                fnDecl(
                    "type_text",
                    "Type text into the currently focused or editable input field.",
                    props = JSONObject()
                        .put("text", strProp("Text to type"))
                        .put("press_enter", boolProp("Press IME enter/search after typing"))
                        .put("reason", strProp("Short reason")),
                    required = listOf("text")
                )
            )
            .put(
                fnDecl(
                    "open_app",
                    "Launch an installed Android app by name or package.",
                    props = JSONObject()
                        .put("app", strProp("App name e.g. YouTube, Settings, Chrome"))
                        .put("reason", strProp("Short reason")),
                    required = listOf("app")
                )
            )
            .put(
                fnDecl(
                    "global_action",
                    "Trigger a system navigation action: back, home, recents, notifications.",
                    props = JSONObject()
                        .put("action", strProp("back, home, recents, or notifications"))
                        .put("reason", strProp("Short reason")),
                    required = listOf("action")
                )
            )
            .put(
                fnDecl(
                    "circle",
                    "Draw a glowing pulsing circle annotation on the screen overlay.",
                    props = JSONObject()
                        .put("x", numProp("Normalized center X (0..1000)"))
                        .put("y", numProp("Normalized center Y (0..1000)"))
                        .put("radius", numProp("Normalized radius (40..180)"))
                        .put("label", strProp("Short caption"))
                        .put("color", strProp("Hex color e.g. #38BDF8")),
                    required = listOf("x", "y")
                )
            )
            .put(
                fnDecl(
                    "arrow",
                    "Draw a glowing arrow pointing from one normalized coordinate to another.",
                    props = JSONObject()
                        .put("from_x", numProp("Start X (0..1000)"))
                        .put("from_y", numProp("Start Y (0..1000)"))
                        .put("to_x", numProp("Target X (0..1000)"))
                        .put("to_y", numProp("Target Y (0..1000)"))
                        .put("label", strProp("Short label"))
                        .put("color", strProp("Hex color")),
                    required = listOf("from_x", "from_y", "to_x", "to_y")
                )
            )
            .put(
                fnDecl(
                    "note",
                    "Show a crisp floating text note card on the screen overlay.",
                    props = JSONObject()
                        .put("x", numProp("Center X (0..1000)"))
                        .put("y", numProp("Center Y (0..1000)"))
                        .put("text", strProp("Short note text"))
                        .put("bg_color", strProp("Background hex color"))
                        .put("text_color", strProp("Text hex color")),
                    required = listOf("text")
                )
            )
            .put(
                fnDecl(
                    "clear_annotations",
                    "Clear all drawn circles, arrows, boxes, and notes from the screen.",
                    props = JSONObject(),
                    required = emptyList()
                )
            )
            .put(
                fnDecl(
                    "ask_confirmation",
                    "Pause and ask the user to approve before sending, deleting, paying, or irreversible actions.",
                    props = JSONObject()
                        .put("title", strProp("Short action title"))
                        .put("reason", strProp("Why confirmation is needed"))
                        .put("detail", strProp("Specific target or preview")),
                    required = listOf("title", "reason")
                )
            )
    }

    private fun fnDecl(name: String, desc: String, props: JSONObject, required: List<String>): JSONObject {
        val params = JSONObject().put("type", "OBJECT").put("properties", props)
        if (required.isNotEmpty()) {
            params.put("required", JSONArray(required))
        }
        return JSONObject()
            .put("name", name)
            .put("description", desc)
            .put("parameters", params)
    }

    private fun numProp(desc: String) = JSONObject().put("type", "NUMBER").put("description", desc)
    private fun strProp(desc: String) = JSONObject().put("type", "STRING").put("description", desc)
    private fun boolProp(desc: String) = JSONObject().put("type", "BOOLEAN").put("description", desc)
}
