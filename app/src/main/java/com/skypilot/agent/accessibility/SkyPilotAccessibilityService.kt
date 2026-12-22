package com.skypilot.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.skypilot.agent.core.CoordinateMapper
import com.skypilot.agent.core.SessionState
import com.skypilot.agent.core.UiElementNode
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class SkyPilotAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        SessionState.setAccessibilityConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.let { pkg ->
            SessionState.setLastPackageName(pkg)
        }
    }

    override fun onInterrupt() {
        // User always retains control
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        SessionState.setAccessibilityConnected(false)
        super.onDestroy()
    }

    fun getScreenSize(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    fun captureUiNodes(): List<UiElementNode> {
        val (w, h) = getScreenSize()
        val root = rootInActiveWindow ?: return emptyList()
        return UiTreeExtractor.extract(root, w, h)
    }

    suspend fun captureScreenshotJpeg(maxDimension: Int = 720, quality: Int = 62): ByteArray? {
        return ScreenCaptureHelper.captureJpeg(this, maxDimension, quality)
    }

    suspend fun tapNormalized(nx: Float, ny: Float, durationMs: Long = 80L): Boolean {
        val (w, h) = getScreenSize()
        val px = CoordinateMapper.toPixelX(nx, w)
        val py = CoordinateMapper.toPixelY(ny, h)
        val path = Path().apply { moveTo(px, py) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(40L, 200L))
        return dispatchGestureAsync(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun longPressNormalized(nx: Float, ny: Float, durationMs: Long = 650L): Boolean {
        val (w, h) = getScreenSize()
        val px = CoordinateMapper.toPixelX(nx, w)
        val py = CoordinateMapper.toPixelY(ny, h)
        val path = Path().apply { moveTo(px, py) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(450L, 1800L))
        return dispatchGestureAsync(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun swipeNormalized(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 300L): Boolean {
        val (w, h) = getScreenSize()
        val px1 = CoordinateMapper.toPixelX(x1, w)
        val py1 = CoordinateMapper.toPixelY(y1, h)
        val px2 = CoordinateMapper.toPixelX(x2, w)
        val py2 = CoordinateMapper.toPixelY(y2, h)
        val path = Path().apply {
            moveTo(px1, py1)
            lineTo(px2, py2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(100L, 1200L))
        return dispatchGestureAsync(GestureDescription.Builder().addStroke(stroke).build())
    }

    fun typeText(text: String, pressEnter: Boolean = false): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditableNode(root) ?: return false

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (!ok) {
            // Clipboard fallback for apps blocking direct ACTION_SET_TEXT
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("SkyPilot", text))
            ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }

        if (ok && pressEnter && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return ok
    }

    fun performNamedGlobalAction(name: String): Boolean {
        val actionId = when (name.lowercase()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents", "overview" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            else -> return false
        }
        return performGlobalAction(actionId)
    }

    fun launchAppByName(query: String): Boolean {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return false
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(intent, 0)

        val exact = apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase() == clean ||
                it.activityInfo.packageName.lowercase() == clean
        }
        val partial = exact ?: apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase().contains(clean) ||
                it.activityInfo.packageName.lowercase().contains(clean)
        } ?: return false

        val launch = pm.getLaunchIntentForPackage(partial.activityInfo.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launch)
        return true
    }

    private fun findEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused

        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val node = stack.removeFirst()
            if (node.isVisibleToUser && node.isEditable) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        return null
    }

    private suspend fun dispatchGestureAsync(gesture: GestureDescription): Boolean {
        return suspendCancellableCoroutine { cont ->
            val accepted = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!accepted && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    companion object {
        @Volatile
        var instance: SkyPilotAccessibilityService? = null
            private set
    }
}
