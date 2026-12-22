package com.skypilot.agent.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores user preferences in private SharedPreferences and encrypts API keys
 * with an Android Keystore AES-256-GCM key. Never logs or prints secret values.
 */
class PreferencesStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<AppConfig> = _config.asStateFlow()

    private fun loadConfig(): AppConfig {
        val provider = runCatching {
            AiProvider.valueOf(prefs.getString(KEY_PROVIDER, AiProvider.GEMINI_LIVE.name)!!)
        }.getOrDefault(AiProvider.GEMINI_LIVE)

        val mode = runCatching {
            AgentMode.valueOf(prefs.getString(KEY_MODE, AgentMode.ACT.name)!!)
        }.getOrDefault(AgentMode.ACT)

        val speed = runCatching {
            ActionSpeed.valueOf(prefs.getString(KEY_SPEED, ActionSpeed.NORMAL.name)!!)
        }.getOrDefault(ActionSpeed.NORMAL)

        val language = runCatching {
            AppLanguage.valueOf(prefs.getString(KEY_LANGUAGE, AppLanguage.AUTO.name)!!)
        }.getOrDefault(AppLanguage.AUTO)

        return AppConfig(
            provider = provider,
            mode = mode,
            actionSpeed = speed,
            language = language,
            frameRateFps = prefs.getFloat(KEY_FPS, 1.0f).coerceIn(0.5f, 2.0f),
            pauseOnRiskyActions = prefs.getBoolean(KEY_PAUSE_RISKY, true),
            speakReplies = prefs.getBoolean(KEY_SPEAK_REPLIES, true),
            showGhostCursor = prefs.getBoolean(KEY_GHOST_CURSOR, true),
            customInstructions = prefs.getString(KEY_CUSTOM_INSTRUCTIONS, "") ?: "",
            geminiModel = prefs.getString(KEY_GEMINI_MODEL, "gemini-4-hydrogen") ?: "gemini-4-hydrogen",
            geminiLiveModel = prefs.getString(KEY_GEMINI_LIVE_MODEL, "gemini-3.8-live") ?: "gemini-3.8-live",
            openaiModel = prefs.getString(KEY_OPENAI_MODEL, "gpt-6.1-sol") ?: "gpt-6.1-sol",
            customBaseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, "https://openrouter.ai/api/v1") ?: "https://openrouter.ai/api/v1",
            customModel = prefs.getString(KEY_CUSTOM_MODEL, "google/gemini-2.5-flash") ?: "google/gemini-2.5-flash",
            hasGeminiKey = getApiKey(AiProvider.GEMINI_LIVE).isNotBlank(),
            hasOpenaiKey = getApiKey(AiProvider.OPENAI_VISION).isNotBlank(),
            hasCustomKey = getApiKey(AiProvider.CUSTOM_OPENAI).isNotBlank()
        )
    }

    fun update(transform: (AppConfig) -> AppConfig) {
        val next = transform(_config.value)
        prefs.edit()
            .putString(KEY_PROVIDER, next.provider.name)
            .putString(KEY_MODE, next.mode.name)
            .putString(KEY_SPEED, next.actionSpeed.name)
            .putString(KEY_LANGUAGE, next.language.name)
            .putFloat(KEY_FPS, next.frameRateFps.coerceIn(0.5f, 2.0f))
            .putBoolean(KEY_PAUSE_RISKY, next.pauseOnRiskyActions)
            .putBoolean(KEY_SPEAK_REPLIES, next.speakReplies)
            .putBoolean(KEY_GHOST_CURSOR, next.showGhostCursor)
            .putString(KEY_CUSTOM_INSTRUCTIONS, next.customInstructions)
            .putString(KEY_GEMINI_MODEL, next.geminiModel.trim())
            .putString(KEY_GEMINI_LIVE_MODEL, next.geminiLiveModel.trim())
            .putString(KEY_OPENAI_MODEL, next.openaiModel.trim())
            .putString(KEY_CUSTOM_BASE_URL, next.customBaseUrl.trim())
            .putString(KEY_CUSTOM_MODEL, next.customModel.trim())
            .apply()
        _config.value = next.copy(
            hasGeminiKey = getApiKey(AiProvider.GEMINI_LIVE).isNotBlank(),
            hasOpenaiKey = getApiKey(AiProvider.OPENAI_VISION).isNotBlank(),
            hasCustomKey = getApiKey(AiProvider.CUSTOM_OPENAI).isNotBlank()
        )
        SessionState.setActiveMode(next.mode)
        SessionState.setActiveProvider(next.provider)
    }

    fun saveApiKey(provider: AiProvider, rawKey: String) {
        val slot = keySlot(provider) ?: return
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(slot).apply()
        } else {
            val encrypted = encrypt(trimmed)
            prefs.edit().putString(slot, encrypted).apply()
        }
        _config.value = loadConfig()
    }

    fun getApiKey(provider: AiProvider): String {
        val slot = keySlot(provider) ?: return ""
        val stored = prefs.getString(slot, null) ?: return ""
        return decrypt(stored)
    }

    fun activeApiKey(): String = getApiKey(_config.value.provider)

    fun resetAllMemory() {
        SessionState.clearMemory()
        prefs.edit().remove(KEY_CUSTOM_INSTRUCTIONS).apply()
        _config.value = loadConfig()
    }

    private fun keySlot(provider: AiProvider): String? = when (provider) {
        AiProvider.GEMINI_LIVE, AiProvider.GEMINI_VISION -> KEY_SECRET_GEMINI
        AiProvider.OPENAI_VISION -> KEY_SECRET_OPENAI
        AiProvider.CUSTOM_OPENAI -> KEY_SECRET_CUSTOM
        AiProvider.DEMO -> null
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        return "$ivB64:$dataB64"
    }

    private fun decrypt(payload: String): String {
        return runCatching {
            val parts = payload.split(":", limit = 2)
            if (parts.size != 2) return ""
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrDefault("")
    }

    companion object {
        private const val PREFS_NAME = "skypilot_settings"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "skypilot_api_key_master"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_PROVIDER = "provider"
        private const val KEY_MODE = "mode"
        private const val KEY_SPEED = "speed"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_FPS = "fps"
        private const val KEY_PAUSE_RISKY = "pause_risky"
        private const val KEY_SPEAK_REPLIES = "speak_replies"
        private const val KEY_GHOST_CURSOR = "ghost_cursor"
        private const val KEY_CUSTOM_INSTRUCTIONS = "custom_instructions"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_GEMINI_LIVE_MODEL = "gemini_live_model"
        private const val KEY_OPENAI_MODEL = "openai_model"
        private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        private const val KEY_CUSTOM_MODEL = "custom_model"

        private const val KEY_SECRET_GEMINI = "enc_key_gemini"
        private const val KEY_SECRET_OPENAI = "enc_key_openai"
        private const val KEY_SECRET_CUSTOM = "enc_key_custom"
    }
}
