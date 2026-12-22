package com.skypilot.agent.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skypilot.agent.SkyPilotApp
import com.skypilot.agent.core.AgentMode
import com.skypilot.agent.core.AiProvider
import com.skypilot.agent.core.SessionPhase
import com.skypilot.agent.core.SessionState
import com.skypilot.agent.overlay.SkyPilotOverlayService
import com.skypilot.agent.ui.theme.SkyColors

@Composable
fun HomeScreen(
    onRequestMicAndNotif: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val app = SkyPilotApp.instance
    val config by app.prefs.config.collectAsStateWithLifecycle()
    val phase by SessionState.phase.collectAsStateWithLifecycle()
    val statusLine by SessionState.statusLine.collectAsStateWithLifecycle()
    val isActive by SessionState.isSessionActive.collectAsStateWithLifecycle()
    val audioLevel by SessionState.audioLevel.collectAsStateWithLifecycle()
    val permissions by SessionState.permissions.collectAsStateWithLifecycle()
    val overlayRunning by SessionState.overlayRunning.collectAsStateWithLifecycle()

    var quickPrompt by remember { mutableStateOf("") }

    val quickSuggestions = listOf(
        "YouTube খুলে lo-fi music চালাও",
        "Open Wi-Fi settings",
        "Guide me to enable Dark Mode",
        "এই স্ক্রিনে কী আছে বাংলায় বলো"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("SkyPilot", style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Real-time voice & screen copilot",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SkyColors.SurfaceHigh,
                border = BorderStroke(1.dp, SkyColors.Border),
                modifier = Modifier.clickable { onOpenSettings() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (hasKeyForProvider(config.provider, config.hasGeminiKey, config.hasOpenaiKey, config.hasCustomKey)) SkyColors.Emerald else SkyColors.Amber)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        config.provider.displayName,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // Skydive animated orb
        SkyPilotOrb(phase = phase, audioLevel = audioLevel, active = isActive)

        Spacer(Modifier.height(12.dp))

        Text(
            text = statusLine,
            style = MaterialTheme.typography.titleMedium,
            color = when (phase) {
                SessionPhase.ERROR -> SkyColors.Danger
                SessionPhase.WAITING_REVIEW -> SkyColors.Amber
                SessionPhase.LISTENING, SessionPhase.ACTING -> SkyColors.Primary
                else -> SkyColors.TextPrimary
            }
        )
        Text(
            text = if (config.mode == AgentMode.ACT) "Act Mode • Can tap, scroll & type" else "Guide Mode • Draws hints only",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 2.dp)
        )

        Spacer(Modifier.height(18.dp))

        // Mode switcher (Act / Guide)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SkyColors.Surface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ModeSegment(
                modifier = Modifier.weight(1f),
                selected = config.mode == AgentMode.ACT,
                icon = Icons.Rounded.TouchApp,
                title = "Act Mode",
                subtitle = "Controls screen"
            ) {
                app.prefs.update { it.copy(mode = AgentMode.ACT) }
            }
            ModeSegment(
                modifier = Modifier.weight(1f),
                selected = config.mode == AgentMode.GUIDE,
                icon = Icons.Rounded.Visibility,
                title = "Guide Mode",
                subtitle = "Circles & hints"
            ) {
                app.prefs.update { it.copy(mode = AgentMode.GUIDE) }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Primary Launch / Stop Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    if (isActive || overlayRunning) {
                        app.orchestrator.stopSession("Stopped by user")
                        SkyPilotOverlayService.stop(context)
                    } else {
                        if (permissions.overlayGranted) {
                            SkyPilotOverlayService.start(context)
                        }
                        app.orchestrator.startLiveSession(quickPrompt.takeIf { it.isNotBlank() })
                        quickPrompt = ""
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isActive || overlayRunning) SkyColors.Danger else SkyColors.Primary,
                    contentColor = if (isActive || overlayRunning) Color.White else Color(0xFF041C2C)
                )
            ) {
                Icon(
                    imageVector = if (isActive || overlayRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isActive || overlayRunning) "Stop Session" else "Start Live Overlay",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            OutlinedButton(
                onClick = {
                    if (permissions.overlayGranted) {
                        SkyPilotOverlayService.start(context, demo = true)
                    } else {
                        app.orchestrator.startDemo()
                    }
                },
                modifier = Modifier.height(54.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SkyColors.Primary.copy(alpha = 0.6f))
            ) {
                Text("Demo", color = SkyColors.Primary, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(14.dp))

        // Inline command bar
        OutlinedTextField(
            value = quickPrompt,
            onValueChange = { quickPrompt = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Tell SkyPilot what to do (বাংলা or English)...") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SkyColors.Primary,
                unfocusedBorderColor = SkyColors.Border,
                focusedContainerColor = SkyColors.Surface,
                unfocusedContainerColor = SkyColors.Surface
            ),
            trailingIcon = {
                IconButton(
                    onClick = {
                        val prompt = quickPrompt.trim()
                        if (prompt.isNotEmpty()) {
                            quickPrompt = ""
                            if (permissions.overlayGranted && !overlayRunning) {
                                SkyPilotOverlayService.start(context, prompt = prompt)
                            } else {
                                app.orchestrator.submitPrompt(prompt)
                            }
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = "Send", tint = SkyColors.Primary)
                }
            }
        )

        Spacer(Modifier.height(10.dp))

        // Quick prompt chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickSuggestions.forEach { sample ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SkyColors.SurfaceHigh,
                    border = BorderStroke(1.dp, SkyColors.Border),
                    modifier = Modifier.clickable { quickPrompt = sample }
                ) {
                    Text(
                        text = sample,
                        style = MaterialTheme.typography.bodySmall,
                        color = SkyColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // Setup & Permission Readiness Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = SkyColors.Surface),
            border = BorderStroke(1.dp, SkyColors.Border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Permissions & Readiness", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Enable Accessibility & Overlay so SkyPilot can see, annotate, and tap across apps.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
                )

                PermissionRow(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Accessibility Control",
                    subtitle = if (permissions.accessibilityEnabled) "Connected" else "Tap to enable in Settings",
                    granted = permissions.accessibilityEnabled,
                    onClick = { PermissionHelpers.openAccessibilitySettings(context) }
                )
                Spacer(Modifier.height(8.dp))
                PermissionRow(
                    icon = Icons.Rounded.Layers,
                    title = "Screen Overlay",
                    subtitle = if (permissions.overlayGranted) "Ready for hints & Stop bar" else "Allow display over apps",
                    granted = permissions.overlayGranted,
                    onClick = { PermissionHelpers.openOverlaySettings(context) }
                )
                Spacer(Modifier.height(8.dp))
                PermissionRow(
                    icon = Icons.Rounded.Mic,
                    title = "Microphone",
                    subtitle = if (permissions.micGranted) "Voice steering ready" else "Tap to allow voice input",
                    granted = permissions.micGranted,
                    onClick = onRequestMicAndNotif
                )
                Spacer(Modifier.height(8.dp))
                PermissionRow(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications",
                    subtitle = if (permissions.notificationsGranted) "Quick Stop notification active" else "Recommended on Android 13+",
                    granted = permissions.notificationsGranted,
                    onClick = onRequestMicAndNotif
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Privacy pledge strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SkyColors.Surface.copy(alpha = 0.7f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null, tint = SkyColors.Emerald, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                "Privacy-first: screenshots and mic audio stream in RAM only and are never saved to disk.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SkyPilotOrb(phase: SessionPhase, audioLevel: Float, active: Boolean) {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )

    val coreColor = when (phase) {
        SessionPhase.LISTENING -> SkyColors.Emerald
        SessionPhase.ACTING, SessionPhase.THINKING -> SkyColors.Primary
        SessionPhase.WAITING_REVIEW -> SkyColors.Amber
        SessionPhase.ERROR -> SkyColors.Danger
        else -> SkyColors.Secondary
    }

    Box(modifier = Modifier.size(138.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val baseR = size.minDimension * 0.34f
            val boost = if (active) (audioLevel * 22f) else 0f
            val outerR = baseR * 1.42f * pulse + boost

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColor.copy(alpha = 0.38f), Color.Transparent),
                    center = c,
                    radius = outerR
                ),
                radius = outerR,
                center = c
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, coreColor, Color(0xFF0C1A30)),
                    center = c - Offset(baseR * 0.25f, baseR * 0.25f),
                    radius = baseR * 1.25f
                ),
                radius = baseR * (if (active) 1f + audioLevel * 0.14f else 0.96f),
                center = c
            )
        }
    }
}

@Composable
private fun ModeSegment(
    modifier: Modifier,
    selected: Boolean,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) SkyColors.SurfaceHigh else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, SkyColors.Primary.copy(alpha = 0.6f)) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) SkyColors.Primary else SkyColors.TextMuted,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.labelMedium, color = if (selected) SkyColors.TextPrimary else SkyColors.TextMuted)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SkyColors.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (granted) SkyColors.Emerald else SkyColors.Primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        if (granted) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = "Enabled", tint = SkyColors.Emerald, modifier = Modifier.size(20.dp))
        } else {
            Text("Enable", color = SkyColors.Primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun hasKeyForProvider(provider: AiProvider, gemini: Boolean, openai: Boolean, custom: Boolean): Boolean =
    when (provider) {
        AiProvider.GEMINI_LIVE, AiProvider.GEMINI_VISION -> gemini
        AiProvider.OPENAI_VISION -> openai
        AiProvider.CUSTOM_OPENAI -> custom
        AiProvider.DEMO -> true
    }
