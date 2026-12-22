package com.skypilot.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * Captures live screen frames purely in memory via AccessibilityService.takeScreenshot() (API 30+)
 * and compresses them to compact JPEGs for low-latency streaming. Nothing is ever saved to disk.
 */
object ScreenCaptureHelper {

    private val executor = Executors.newSingleThreadExecutor()

    suspend fun captureJpeg(
        service: AccessibilityService,
        maxDimension: Int = 720,
        quality: Int = 62
    ): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null

        return suspendCancellableCoroutine { cont ->
            try {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    executor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                            var hwBitmap: Bitmap? = null
                            var swBitmap: Bitmap? = null
                            var scaled: Bitmap? = null
                            try {
                                val buffer = result.hardwareBuffer
                                hwBitmap = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                buffer.close()
                                if (hwBitmap == null) {
                                    if (cont.isActive) cont.resume(null)
                                    return
                                }
                                swBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                val srcW = swBitmap.width
                                val srcH = swBitmap.height
                                val maxSide = maxOf(srcW, srcH)
                                val target = if (maxSide > maxDimension) {
                                    val ratio = maxDimension.toFloat() / maxSide.toFloat()
                                    val nw = (srcW * ratio).toInt().coerceAtLeast(1)
                                    val nh = (srcH * ratio).toInt().coerceAtLeast(1)
                                    scaled = Bitmap.createScaledBitmap(swBitmap, nw, nh, true)
                                    scaled
                                } else {
                                    swBitmap
                                }
                                val stream = ByteArrayOutputStream()
                                target.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                                if (cont.isActive) cont.resume(stream.toByteArray())
                            } catch (_: Throwable) {
                                if (cont.isActive) cont.resume(null)
                            } finally {
                                if (scaled != null && scaled !== swBitmap) scaled.recycle()
                                swBitmap?.recycle()
                                hwBitmap?.recycle()
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }
}
