package com.skypilot.agent

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.skypilot.agent.ui.PermissionHelpers
import com.skypilot.agent.ui.SkyPilotRootScreen
import com.skypilot.agent.ui.theme.SkyColors
import com.skypilot.agent.ui.theme.SkyPilotTheme

class MainActivity : ComponentActivity() {

    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        PermissionHelpers.refresh(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PermissionHelpers.refresh(this)

        setContent {
            SkyPilotTheme {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SkyColors.Background),
                    color = SkyColors.Background
                ) {
                    SkyPilotRootScreen(
                        onRequestMicAndNotif = {
                            val needed = buildList {
                                add(Manifest.permission.RECORD_AUDIO)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }.toTypedArray()
                            runtimePermissionLauncher.launch(needed)
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        PermissionHelpers.refresh(this)
    }
}
