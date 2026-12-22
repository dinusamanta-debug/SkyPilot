package com.skypilot.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skypilot.agent.SkyPilotApp
import com.skypilot.agent.core.ActionSpeed
import com.skypilot.agent.core.AiProvider
import com.skypilot.agent.core.AppLanguage
import com.skypilot.agent.ui.theme.SkyColors

@Composable
fun SettingsScreen() {
    val store = SkyPilotApp.instance.prefs
    val config by store.config.collectAsStateWithLifecycle()

    var keyDraft by remember(config.provider) { mutableStateOf("") }
    var keySavedHint by remember(config.provider) { mutableStateOf("") }
    var customInstructions by remember(config.customInstructions) { mutableStateOf(config.customInstructions) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
            Text("Providers, encrypted keys, speed & safety", style = MaterialTheme.typography.bodySmall)
        }

        // Provider Picker
        SectionCard("AI Engine") {
            AiProvider.entries.forEach { provider ->
                val selected = config.provider == provider
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clickable { store.update { it.copy(provider = provider) } },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) SkyColors.SurfaceHigh else SkyColors.Background.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, if (selected) SkyColors.Primary else SkyColors.Border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(provider.displayName, style = MaterialTheme.typography.labelMedium)
                            Text(provider.badge, style = MaterialTheme.typography.bodySmall)
                        }
                        if (selected) {
                            Text("ACTIVE", color = SkyColors.Primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // API Key + Model Settings
        if (config.provider != AiProvider.DEMO) {
            SectionCard("API Key & Model") {
                val isStored = when (config.provider) {
                    AiProvider.GEMINI_LIVE, AiProvider.GEMINI_VISION -> config.hasGeminiKey
                    AiProvider.OPENAI_VISION -> config.hasOpenaiKey
                    AiProvider.CUSTOM_OPENAI -> config.hasCustomKey
                    AiProvider.DEMO -> true
                }
                Text(
                    text = if (isStored) "Key stored securely with Android Keystore AES-256-GCM." else "No key saved yet. Keys stay encrypted on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isStored) SkyColors.Emerald else SkyColors.Amber
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Paste ${config.provider.displayName} API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (keyDraft.isNotBlank()) {
                                store.saveApiKey(config.provider, keyDraft)
                                keyDraft = ""
                                keySavedHint = "Saved encrypted!"
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SkyColors.Primary, contentColor = SkyColors.Background)
                    ) { Text("Save Key", fontWeight = FontWeight.Bold) }

                    if (isStored) {
                        OutlinedButton(
                            onClick = {
                                store.saveApiKey(config.provider, "")
                                keySavedHint = "Removed."
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Remove", color = SkyColors.Danger) }
                    }
                }
                if (keySavedHint.isNotBlank()) {
                    Text(keySavedHint, style = MaterialTheme.typography.bodySmall, color = SkyColors.Emerald, modifier = Modifier.padding(top = 4.dp))
                }

                Spacer(Modifier.height(10.dp))
                when (config.provider) {
                    AiProvider.GEMINI_LIVE -> {
                        OutlinedTextField(
                            value = config.geminiLiveModel,
                            onValueChange = { v -> store.update { it.copy(geminiLiveModel = v) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Gemini Live Model ID") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors()
                        )
                    }
                    AiProvider.GEMINI_VISION -> {
                        OutlinedTextField(
                            value = config.geminiModel,
                            onValueChange = { v -> store.update { it.copy(geminiModel = v) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Gemini Vision Model ID") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors()
                        )
                    }
                    AiProvider.OPENAI_VISION -> {
                        OutlinedTextField(
                            value = config.openaiModel,
                            onValueChange = { v -> store.update { it.copy(openaiModel = v) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("OpenAI Model ID") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors()
                        )
                    }
                    AiProvider.CUSTOM_OPENAI -> {
                        OutlinedTextField(
                            value = config.customBaseUrl,
                            onValueChange = { v -> store.update { it.copy(customBaseUrl = v) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Base URL (OpenAI-compatible)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = config.customModel,
                            onValueChange = { v -> store.update { it.copy(customModel = v) } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Model ID") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors()
                        )
                    }
                    AiProvider.DEMO -> {}
                }
            }
        }

        // Speed & Language
        SectionCard("Speed & Language") {
            Text("Cursor & Action Speed", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ActionSpeed.entries.forEach { speed ->
                    val selected = config.actionSpeed == speed
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { store.update { it.copy(actionSpeed = speed) } },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) SkyColors.Primary.copy(alpha = 0.2f) else SkyColors.SurfaceHigh,
                        border = BorderStroke(1.dp, if (selected) SkyColors.Primary else SkyColors.Border)
                    ) {
                        Text(
                            speed.displayName,
                            modifier = Modifier.padding(vertical = 8.dp).fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) SkyColors.Primary else SkyColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("Live Screen Frame Rate: ${"%.1f".format(config.frameRateFps)} FPS", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = config.frameRateFps,
                onValueChange = { v -> store.update { it.copy(frameRateFps = v) } },
                valueRange = 0.5f..2.0f,
                steps = 2,
                colors = SliderDefaults.colors(thumbColor = SkyColors.Primary, activeTrackColor = SkyColors.Primary)
            )

            Spacer(Modifier.height(8.dp))
            Text("Response Language", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppLanguage.entries.forEach { lang ->
                    val selected = config.language == lang
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { store.update { it.copy(language = lang) } },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) SkyColors.Primary.copy(alpha = 0.2f) else SkyColors.SurfaceHigh,
                        border = BorderStroke(1.dp, if (selected) SkyColors.Primary else SkyColors.Border)
                    ) {
                        Text(
                            lang.displayName.substringBefore(" "),
                            modifier = Modifier.padding(vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) SkyColors.Primary else SkyColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        // Safety & Behavior toggles
        SectionCard("Safety & Overlay") {
            ToggleRow(
                title = "Pause before risky actions",
                subtitle = "Ask review before sending, deleting, or paying",
                checked = config.pauseOnRiskyActions,
                onChecked = { v -> store.update { it.copy(pauseOnRiskyActions = v) } }
            )
            ToggleRow(
                title = "Show ghost cursor",
                subtitle = "Animate AI pointer & tap ripples on screen",
                checked = config.showGhostCursor,
                onChecked = { v -> store.update { it.copy(showGhostCursor = v) } }
            )
            ToggleRow(
                title = "Speak replies (TTS)",
                subtitle = "Used in Vision & Demo modes",
                checked = config.speakReplies,
                onChecked = { v -> store.update { it.copy(speakReplies = v) } }
            )
        }

        // Custom Instructions (just like Skydive!)
        SectionCard("Custom Instructions") {
            OutlinedTextField(
                value = customInstructions,
                onValueChange = { customInstructions = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                placeholder = { Text("Example: Always speak in Banglish. Never delete WhatsApp chats.") },
                shape = RoundedCornerShape(12.dp),
                colors = fieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { store.update { it.copy(customInstructions = customInstructions) } },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SkyColors.Primary, contentColor = SkyColors.Background)
                ) { Text("Save", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = {
                        store.resetAllMemory()
                        customInstructions = ""
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Reset Memory", color = SkyColors.Danger) }
            }
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SkyColors.Surface),
        border = BorderStroke(1.dp, SkyColors.Border)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(checkedThumbColor = SkyColors.Background, checkedTrackColor = SkyColors.Primary)
        )
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SkyColors.Primary,
    unfocusedBorderColor = SkyColors.Border,
    focusedContainerColor = SkyColors.SurfaceHigh,
    unfocusedContainerColor = SkyColors.SurfaceHigh
)
