package com.skypilot.agent.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.skypilot.agent.MainActivity
import com.skypilot.agent.R
import com.skypilot.agent.SkyPilotApp
import com.skypilot.agent.core.AgentMode
import com.skypilot.agent.core.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class SkyPilotOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var annotationView: AnnotationCanvasView? = null
    private var hudView: FloatingHudView? = null
    private var hudParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForegroundSafely()
        SessionState.setOverlayRunning(true)

        if (Settings.canDrawOverlays(this)) {
            attachOverlays()
        }
        observeState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                SkyPilotApp.instance.orchestrator.stopSession("Stopped by user")
                stopSelf()
            }
            ACTION_START_PROMPT -> {
                val prompt = intent.getStringExtra(EXTRA_PROMPT).orEmpty()
                if (prompt.isNotBlank()) {
                    SkyPilotApp.instance.orchestrator.submitPrompt(prompt)
                }
            }
            ACTION_START_DEMO -> {
                SkyPilotApp.instance.orchestrator.startDemo()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        detachOverlays()
        SessionState.setOverlayRunning(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (SessionState.permissions.value.micGranted) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            runCatching {
                startForeground(NOTIFICATION_ID, notification, type)
            }.onFailure {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun attachOverlays() {
        val wm = windowManager ?: return
        val overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        // Full-screen pass-through annotation layer
        annotationView = AnnotationCanvasView(this)
        val annoParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        runCatching { wm.addView(annotationView, annoParams) }

        // Draggable floating pill
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (resources.displayMetrics.density * 52).toInt()
        }
        hudParams = params

        hudView = FloatingHudView(
            context = this,
            onDrag = { dx, dy ->
                params.x += dx
                params.y = (params.y + dy).coerceAtLeast(16)
                runCatching { wm.updateViewLayout(hudView, params) }
            },
            onMicToggle = {
                SkyPilotApp.instance.orchestrator.toggleMic()
            },
            onModeToggle = {
                val store = SkyPilotApp.instance.prefs
                val next = if (store.config.value.mode == AgentMode.ACT) AgentMode.GUIDE else AgentMode.ACT
                store.update { it.copy(mode = next) }
            },
            onSendText = { prompt ->
                SkyPilotApp.instance.orchestrator.submitPrompt(prompt)
            },
            onStopPressed = {
                SkyPilotApp.instance.orchestrator.stopSession("Stopped instantly")
                stopSelf()
            },
            onReviewDecision = { approved ->
                SessionState.resolvePendingReview(approved)
            },
            onInputExpandedChanged = { expanded ->
                params.flags = if (expanded) {
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                } else {
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                }
                runCatching { wm.updateViewLayout(hudView, params) }
            }
        )
        runCatching { wm.addView(hudView, params) }
    }

    private fun detachOverlays() {
        val wm = windowManager ?: return
        hudView?.let { runCatching { wm.removeView(it) } }
        annotationView?.let { runCatching { wm.removeView(it) } }
        hudView = null
        annotationView = null
    }

    private fun observeState() {
        scope.launch {
            combine(SessionState.annotations, SessionState.cursor) { annos, cursor ->
                annos to cursor
            }.collect { (annos, cursor) ->
                annotationView?.updateState(annos, cursor)
            }
        }

        scope.launch {
            combine(
                SessionState.phase,
                SessionState.statusLine,
                SessionState.activeMode,
                SessionState.isMicActive,
                SessionState.pendingReview
            ) { phase, status, mode, mic, review ->
                HudSnapshot(phase, status, mode, mic, review)
            }.collect { snap ->
                hudView?.updateState(snap.phase, snap.status, snap.mode, snap.mic, snap.review)
            }
        }
    }

    private data class HudSnapshot(
        val phase: com.skypilot.agent.core.SessionPhase,
        val status: String,
        val mode: AgentMode,
        val mic: Boolean,
        val review: com.skypilot.agent.core.SafetyReviewRequest?
    )

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, SkyPilotOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("SkyPilot Live Session")
            .setContentText("Tap Stop anytime to take back control.")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(0, "STOP", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "skypilot_live_channel"
        const val NOTIFICATION_ID = 4401
        const val ACTION_STOP = "com.skypilot.agent.STOP"
        const val ACTION_START_PROMPT = "com.skypilot.agent.START_PROMPT"
        const val ACTION_START_DEMO = "com.skypilot.agent.START_DEMO"
        const val EXTRA_PROMPT = "extra_prompt"

        fun start(context: Context, prompt: String? = null, demo: Boolean = false) {
            val intent = Intent(context, SkyPilotOverlayService::class.java).apply {
                when {
                    demo -> action = ACTION_START_DEMO
                    !prompt.isNullOrBlank() -> {
                        action = ACTION_START_PROMPT
                        putExtra(EXTRA_PROMPT, prompt)
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SkyPilotOverlayService::class.java))
        }
    }
}
