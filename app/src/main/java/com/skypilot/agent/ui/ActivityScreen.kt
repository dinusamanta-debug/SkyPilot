package com.skypilot.agent.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skypilot.agent.core.ActivityEntry
import com.skypilot.agent.core.LogKind
import com.skypilot.agent.core.SessionState
import com.skypilot.agent.ui.theme.SkyColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ActivityScreen() {
    val logs by SessionState.logs.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Live Activity", style = MaterialTheme.typography.headlineLarge)
                Text("Actions, annotations & safety pauses", style = MaterialTheme.typography.bodySmall)
            }
            if (logs.isNotEmpty()) {
                IconButton(onClick = { SessionState.clearLogs() }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear log", tint = SkyColors.TextMuted)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (logs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = SkyColors.TextMuted, modifier = Modifier.size(38.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("No activity yet", style = MaterialTheme.typography.titleMedium, color = SkyColors.TextMuted)
                    Text(
                        "Tap Demo or Start Live Overlay on the Home tab.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(logs.asReversed(), key = { it.id }) { entry ->
                    ActivityLogCard(entry)
                }
            }
        }
    }
}

@Composable
private fun ActivityLogCard(entry: ActivityEntry) {
    val (icon, tint) = when (entry.kind) {
        LogKind.USER -> Icons.Rounded.Person to SkyColors.Secondary
        LogKind.ASSISTANT -> Icons.Rounded.AutoAwesome to SkyColors.Primary
        LogKind.ACTION -> Icons.Rounded.TouchApp to SkyColors.Emerald
        LogKind.ANNOTATION -> Icons.Rounded.Draw to SkyColors.Primary
        LogKind.SAFETY -> Icons.Rounded.Shield to SkyColors.Amber
        LogKind.ERROR -> Icons.Rounded.ErrorOutline to SkyColors.Danger
        LogKind.SYSTEM -> Icons.Rounded.Info to SkyColors.TextMuted
    }
    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampMs))

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SkyColors.Surface),
        border = BorderStroke(1.dp, SkyColors.Border)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp).padding(top = 2.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                if (entry.detail.isNotBlank()) {
                    Text(entry.detail, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                }
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(timeStr, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp)
                    entry.latencyMs?.let { ms ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SkyColors.SurfaceHigh
                        ) {
                            Text(
                                "${ms}ms",
                                style = MaterialTheme.typography.bodySmall,
                                color = SkyColors.Primary,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
