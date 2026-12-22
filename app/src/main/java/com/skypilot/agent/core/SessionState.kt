package com.skypilot.agent.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared reactive state across MainActivity, AccessibilityService, OverlayService, and AI engines.
 * No screenshots, video frames, or raw audio are persisted here or to disk.
 */
object SessionState {
    private val _phase = MutableStateFlow(SessionPhase.IDLE)
    val phase: StateFlow<SessionPhase> = _phase.asStateFlow()

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive.asStateFlow()

    private val _isMicActive = MutableStateFlow(false)
    val isMicActive: StateFlow<Boolean> = _isMicActive.asStateFlow()

    private val _statusLine = MutableStateFlow("Ready to launch")
    val statusLine: StateFlow<String> = _statusLine.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _activeMode = MutableStateFlow(AgentMode.ACT)
    val activeMode: StateFlow<AgentMode> = _activeMode.asStateFlow()

    private val _activeProvider = MutableStateFlow(AiProvider.GEMINI_LIVE)
    val activeProvider: StateFlow<AiProvider> = _activeProvider.asStateFlow()

    private val _annotations = MutableStateFlow<List<OverlayAnnotation>>(emptyList())
    val annotations: StateFlow<List<OverlayAnnotation>> = _annotations.asStateFlow()

    private val _cursor = MutableStateFlow(GhostCursorState())
    val cursor: StateFlow<GhostCursorState> = _cursor.asStateFlow()

    private val _pendingReview = MutableStateFlow<SafetyReviewRequest?>(null)
    val pendingReview: StateFlow<SafetyReviewRequest?> = _pendingReview.asStateFlow()

    private val _logs = MutableStateFlow<List<ActivityEntry>>(emptyList())
    val logs: StateFlow<List<ActivityEntry>> = _logs.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionStatus())
    val permissions: StateFlow<PermissionStatus> = _permissions.asStateFlow()

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    private val _overlayRunning = MutableStateFlow(false)
    val overlayRunning: StateFlow<Boolean> = _overlayRunning.asStateFlow()

    private val _lastPackageName = MutableStateFlow("")
    val lastPackageName: StateFlow<String> = _lastPackageName.asStateFlow()

    private val _memoryNotes = MutableStateFlow<List<String>>(emptyList())
    val memoryNotes: StateFlow<List<String>> = _memoryNotes.asStateFlow()

    @Volatile
    private var reviewDeferred: CompletableDeferred<Boolean>? = null

    fun setPhase(phase: SessionPhase, status: String? = null) {
        _phase.value = phase
        if (status != null) _statusLine.value = status
    }

    fun setSessionActive(active: Boolean) {
        _isSessionActive.value = active
        if (!active) {
            _isMicActive.value = false
            _audioLevel.value = 0f
            hideCursor()
            resolvePendingReview(false)
        }
    }

    fun setMicActive(active: Boolean) {
        _isMicActive.value = active
        if (!active) _audioLevel.value = 0f
    }

    fun setAudioLevel(level: Float) {
        _audioLevel.value = level.coerceIn(0f, 1f)
    }

    fun setActiveMode(mode: AgentMode) {
        _activeMode.value = mode
    }

    fun setActiveProvider(provider: AiProvider) {
        _activeProvider.value = provider
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _accessibilityConnected.value = connected
        _permissions.update { it.copy(accessibilityEnabled = connected) }
    }

    fun setOverlayRunning(running: Boolean) {
        _overlayRunning.value = running
    }

    fun updatePermissions(status: PermissionStatus) {
        _permissions.value = status
    }

    fun setLastPackageName(pkg: String) {
        if (pkg.isNotBlank() && pkg != "com.skypilot.agent" && pkg != "com.skypilot.agent.debug") {
            _lastPackageName.value = pkg
        }
    }

    fun addAnnotation(annotation: OverlayAnnotation) {
        val now = System.currentTimeMillis()
        _annotations.update { existing ->
            (existing.filter { it.expiresAtMs > now } + annotation).takeLast(10)
        }
    }

    fun removeExpiredAnnotations() {
        val now = System.currentTimeMillis()
        _annotations.update { existing ->
            val filtered = existing.filter { it.expiresAtMs > now }
            if (filtered.size == existing.size) existing else filtered
        }
    }

    fun clearAnnotations() {
        _annotations.value = emptyList()
    }

    fun showCursorAt(nx: Float, ny: Float, label: String = "", moveDurationMs: Long = 260L, tap: Boolean = false) {
        _cursor.value = GhostCursorState(
            visible = true,
            nx = nx.coerceIn(0f, 1000f),
            ny = ny.coerceIn(0f, 1000f),
            isTapping = tap,
            label = label,
            moveDurationMs = moveDurationMs,
            tapTimestampMs = if (tap) System.currentTimeMillis() else 0L
        )
    }

    fun hideCursor() {
        _cursor.value = GhostCursorState(visible = false)
    }

    suspend fun awaitSafetyApproval(request: SafetyReviewRequest): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        reviewDeferred = deferred
        _pendingReview.value = request
        setPhase(SessionPhase.WAITING_REVIEW, "Waiting for your approval")
        addLog(LogKind.SAFETY, "Review required: ${request.actionTitle}", request.reason)
        return try {
            deferred.await()
        } finally {
            _pendingReview.value = null
            if (reviewDeferred === deferred) reviewDeferred = null
        }
    }

    fun resolvePendingReview(approved: Boolean) {
        val deferred = reviewDeferred
        _pendingReview.value = null
        if (deferred != null && !deferred.isCompleted) {
            addLog(
                LogKind.SAFETY,
                if (approved) "Action approved by user" else "Action cancelled by user"
            )
            deferred.complete(approved)
        }
    }

    fun addLog(kind: LogKind, title: String, detail: String = "", latencyMs: Long? = null) {
        val entry = ActivityEntry(kind = kind, title = title, detail = detail, latencyMs = latencyMs)
        _logs.update { current -> (current + entry).takeLast(200) }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun addMemoryNote(note: String) {
        val trimmed = note.trim()
        if (trimmed.isNotEmpty()) {
            _memoryNotes.update { (it + trimmed).distinct().takeLast(20) }
        }
    }

    fun clearMemory() {
        _memoryNotes.value = emptyList()
        _logs.value = emptyList()
        clearAnnotations()
        hideCursor()
    }
}
