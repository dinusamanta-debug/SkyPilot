package com.skypilot.agent.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skypilot.agent.core.SessionState
import com.skypilot.agent.ui.theme.SkyColors

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
fun SkyPilotRootScreen(onRequestMicAndNotif: () -> Unit) {
    val tabs = listOf(
        NavTab("SkyPilot", Icons.Rounded.AutoAwesome),
        NavTab("Activity", Icons.Rounded.History),
        NavTab("Settings", Icons.Rounded.Tune)
    )
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val pendingReview by SessionState.pendingReview.collectAsStateWithLifecycle()
    val overlayRunning by SessionState.overlayRunning.collectAsStateWithLifecycle()

    if (pendingReview != null && !overlayRunning) {
        val review = pendingReview!!
        AlertDialog(
            onDismissRequest = { SessionState.resolvePendingReview(false) },
            containerColor = SkyColors.Surface,
            titleContentColor = SkyColors.Amber,
            textContentColor = SkyColors.TextPrimary,
            title = { Text(review.actionTitle) },
            text = {
                Text(listOf(review.reason, review.detail).filter { it.isNotBlank() }.joinToString("\n\n"))
            },
            confirmButton = {
                Button(
                    onClick = { SessionState.resolvePendingReview(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = SkyColors.Emerald, contentColor = SkyColors.Background)
                ) { Text("Approve") }
            },
            dismissButton = {
                TextButton(onClick = { SessionState.resolvePendingReview(false) }) {
                    Text("Cancel", color = SkyColors.TextMuted)
                }
            }
        )
    }

    Scaffold(
        containerColor = SkyColors.Background,
        bottomBar = {
            NavigationBar(containerColor = SkyColors.Surface) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = SkyColors.Primary,
                            selectedTextColor = SkyColors.Primary,
                            indicatorColor = SkyColors.Primary.copy(alpha = 0.14f),
                            unselectedIconColor = SkyColors.TextMuted,
                            unselectedTextColor = SkyColors.TextMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> HomeScreen(
                    onRequestMicAndNotif = onRequestMicAndNotif,
                    onOpenSettings = { selectedTab = 2 }
                )
                1 -> ActivityScreen()
                2 -> SettingsScreen()
            }
        }
    }
}
