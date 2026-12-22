package com.skypilot.agent.ai

import android.util.Base64
import com.skypilot.agent.core.AiProvider
import com.skypilot.agent.core.AppConfig
import com.skypilot.agent.core.JsonParser
import com.skypilot.agent.core.SystemPrompts
import com.skypilot.agent.core.VisionStepResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Multi-provider fast Vision Agent client supporting:
 * - Gemini REST (generateContent with JSON mimeType)
 * - OpenAI Chat Completions Vision API
 * - Custom OpenAI-compatible endpoints (OpenRouter, Groq, Ollama, etc.)
 */
class VisionAgentClient {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun nextStep(
        config: AppConfig,
        apiKey: String,
        goal: String,
        stepNumber: Int,
        activePackage: String,
        uiTreeText: String,
        recentHistory: List<String>,
        screenshotJpeg: ByteArray?
    ): Result<VisionStepResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val userText = buildString {
                append("Goal: ").append(goal).append("\n")
                append("Step: ").append(stepNumber).append("\n")
                if (activePackage.isNotBlank()) append("Foreground App: ").append(activePackage).append("\n")
                if (recentHistory.isNotEmpty()) {
                    append("Recent actions:\n")
                    recentHistory.takeLast(6).forEach { append("- ").append(it).append('\n') }
                }
                append("Visible UI elements (0..1000 normalized):\n").append(uiTreeText)
            }

            val rawResponse = when (config.provider) {
                AiProvider.GEMINI_VISION, AiProvider.GEMINI_LIVE -> callGeminiRest(config, apiKey, userText, screenshotJpeg)
                AiProvider.OPENAI_VISION -> callOpenAiCompatible(
                    baseUrl = "https://api.openai.com/v1",
                    model = config.openaiModel.ifBlank { "gpt-6.1-sol" },
                    apiKey = apiKey,
                    systemPrompt = SystemPrompts.visionSystemInstruction(config),
                    userText = userText,
                    screenshotJpeg = screenshotJpeg
                )
                AiProvider.CUSTOM_OPENAI -> callOpenAiCompatible(
                    baseUrl = config.customBaseUrl.ifBlank { "https://openrouter.ai/api/v1" },
                    model = config.customModel.ifBlank { "google/gemini-2.5-flash" },
                    apiKey = apiKey,
                    systemPrompt = SystemPrompts.visionSystemInstruction(config),
                    userText = userText,
                    screenshotJpeg = screenshotJpeg
                )
                AiProvider.DEMO -> throw IllegalStateException("Demo mode does not call network APIs")
            }

            JsonParser.parseVisionResponse(rawResponse)
        }
    }

    private fun callGeminiRest(
        config: AppConfig,
        apiKey: String,
        userText: String,
        screenshotJpeg: ByteArray?
    ): String {
        val model = config.geminiModel.trim().ifBlank { "gemini-4-hydrogen" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"

        val parts = JSONArray().put(JSONObject().put("text", userText))
        if (screenshotJpeg != null && screenshotJpeg.isNotEmpty()) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", Base64.encodeToString(screenshotJpeg, Base64.NO_WRAP))
                )
            )
        }

        val body = JSONObject()
            .put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", SystemPrompts.visionSystemInstruction(config)))
                )
            )
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject().put("responseMimeType", "application/json")
            )

        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        http.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Gemini API HTTP ${resp.code}: ${extractErrorMessage(raw)}")
            }
            val root = JSONObject(raw)
            return root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Empty Gemini response")
        }
    }

    private fun callOpenAiCompatible(
        baseUrl: String,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userText: String,
        screenshotJpeg: ByteArray?
    ): String {
        val normalizedBase = baseUrl.trim().trimEnd('/')
        val url = if (normalizedBase.endsWith("/chat/completions")) normalizedBase else "$normalizedBase/chat/completions"

        val userContent = JSONArray().put(JSONObject().put("type", "text").put("text", userText))
        if (screenshotJpeg != null && screenshotJpeg.isNotEmpty()) {
            val b64 = Base64.encodeToString(screenshotJpeg, Base64.NO_WRAP)
            userContent.put(
                JSONObject()
                    .put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
            )
        }

        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userContent))

        val body = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("response_format", JSONObject().put("type", "json_object"))

        val reqBuilder = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")

        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }

        http.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("API HTTP ${resp.code}: ${extractErrorMessage(raw)}")
            }
            val root = JSONObject(raw)
            return root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content", "")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Empty model response")
        }
    }

    private fun extractErrorMessage(raw: String): String {
        return runCatching {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optString("message") ?: raw.take(180)
        }.getOrDefault(raw.take(180))
    }
}
