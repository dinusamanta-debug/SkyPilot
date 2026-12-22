package com.skypilot.agent.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.skypilot.agent.core.CoordinateMapper
import com.skypilot.agent.core.GhostCursorState
import com.skypilot.agent.core.OverlayAnnotation
import com.skypilot.agent.core.SessionState
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen pass-through overlay canvas that renders Skydive-style on-screen
 * annotations (circles, glowing arrows, highlight boxes, text notes) and an animated
 * Ghost Cursor with tap ripples.
 */
class AnnotationCanvasView(context: Context) : View(context) {

    private var annotations: List<OverlayAnnotation> = emptyList()
    private var cursor: GhostCursorState = GhostCursorState()

    private var renderCursorX = 500f
    private var renderCursorY = 500f

    private val density = context.resources.displayMetrics.density
    private val sp = context.resources.displayMetrics.scaledDensity

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13.5f * sp
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = Color.WHITE
    }

    private val noteBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val arrowHeadPath = Path()
    private val cursorPath = Path()
    private val rectF = RectF()
    private val dashEffect = DashPathEffect(floatArrayOf(14f * density, 8f * density), 0f)

    fun updateState(newAnnotations: List<OverlayAnnotation>, newCursor: GhostCursorState) {
        annotations = newAnnotations
        cursor = newCursor
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val now = System.currentTimeMillis()
        var needsNextFrame = false

        // Draw annotations
        for (item in annotations) {
            val remaining = item.expiresAtMs - now
            if (remaining <= 0L) continue
            val alphaFactor = (remaining / 600f).coerceIn(0f, 1f)
            if (remaining < 700L) needsNextFrame = true

            when (item) {
                is OverlayAnnotation.Circle -> {
                    val cx = CoordinateMapper.toPixelX(item.nx, w)
                    val cy = CoordinateMapper.toPixelY(item.ny, h)
                    val baseR = (item.nRadius / 1000f) * minOf(w, h)
                    val pulse = 1f + 0.07f * sin(now / 190.0).toFloat()
                    val r = baseR * pulse
                    val color = parseColorSafe(item.colorHex, Color.parseColor("#38BDF8"))

                    glowPaint.color = withAlpha(color, (90 * alphaFactor).toInt())
                    glowPaint.strokeWidth = 10f * density
                    canvas.drawCircle(cx, cy, r, glowPaint)

                    strokePaint.pathEffect = null
                    strokePaint.color = withAlpha(color, (240 * alphaFactor).toInt())
                    strokePaint.strokeWidth = 3f * density
                    canvas.drawCircle(cx, cy, r, strokePaint)

                    fillPaint.color = withAlpha(color, (32 * alphaFactor).toInt())
                    canvas.drawCircle(cx, cy, r, fillPaint)

                    if (item.label.isNotBlank()) {
                        drawPillLabel(canvas, item.label, cx, cy - r - 18f * density, color, alphaFactor)
                    }
                    needsNextFrame = true
                }

                is OverlayAnnotation.Arrow -> {
                    val x1 = CoordinateMapper.toPixelX(item.fromNx, w)
                    val y1 = CoordinateMapper.toPixelY(item.fromNy, h)
                    val x2 = CoordinateMapper.toPixelX(item.toNx, w)
                    val y2 = CoordinateMapper.toPixelY(item.toNy, h)
                    val color = parseColorSafe(item.colorHex, Color.parseColor("#38BDF8"))

                    glowPaint.color = withAlpha(color, (95 * alphaFactor).toInt())
                    glowPaint.strokeWidth = 9f * density
                    canvas.drawLine(x1, y1, x2, y2, glowPaint)

                    strokePaint.pathEffect = null
                    strokePaint.color = withAlpha(color, (250 * alphaFactor).toInt())
                    strokePaint.strokeWidth = 3.5f * density
                    canvas.drawLine(x1, y1, x2, y2, strokePaint)

                    // Arrow head
                    val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
                    val headLen = 16f * density
                    arrowHeadPath.reset()
                    arrowHeadPath.moveTo(x2, y2)
                    arrowHeadPath.lineTo(
                        x2 - (headLen * cos(angle - 0.5)).toFloat(),
                        y2 - (headLen * sin(angle - 0.5)).toFloat()
                    )
                    arrowHeadPath.lineTo(
                        x2 - (headLen * cos(angle + 0.5)).toFloat(),
                        y2 - (headLen * sin(angle + 0.5)).toFloat()
                    )
                    arrowHeadPath.close()
                    fillPaint.color = withAlpha(color, (250 * alphaFactor).toInt())
                    canvas.drawPath(arrowHeadPath, fillPaint)

                    if (item.label.isNotBlank()) {
                        drawPillLabel(canvas, item.label, x1, y1 - 14f * density, color, alphaFactor)
                    }
                }

                is OverlayAnnotation.Box -> {
                    val left = CoordinateMapper.toPixelX(item.leftN, w)
                    val top = CoordinateMapper.toPixelY(item.topN, h)
                    val right = CoordinateMapper.toPixelX(item.rightN, w)
                    val bottom = CoordinateMapper.toPixelY(item.bottomN, h)
                    val color = parseColorSafe(item.colorHex, Color.parseColor("#818CF8"))
                    rectF.set(left, top, right, bottom)
                    val corner = 14f * density

                    fillPaint.color = withAlpha(color, (28 * alphaFactor).toInt())
                    canvas.drawRoundRect(rectF, corner, corner, fillPaint)

                    strokePaint.pathEffect = dashEffect
                    strokePaint.color = withAlpha(color, (240 * alphaFactor).toInt())
                    strokePaint.strokeWidth = 3f * density
                    canvas.drawRoundRect(rectF, corner, corner, strokePaint)
                    strokePaint.pathEffect = null

                    if (item.label.isNotBlank()) {
                        drawPillLabel(canvas, item.label, (left + right) / 2f, top - 16f * density, color, alphaFactor)
                    }
                }

                is OverlayAnnotation.Note -> {
                    if (item.text.isBlank()) continue
                    val cx = CoordinateMapper.toPixelX(item.nx, w)
                    val cy = CoordinateMapper.toPixelY(item.ny, h)
                    val bg = parseColorSafe(item.bgColorHex, Color.parseColor("#0F172A"))
                    val fg = parseColorSafe(item.textColorHex, Color.WHITE)
                    drawNoteCard(canvas, item.text, cx, cy, bg, fg, alphaFactor)
                }
            }
        }

        // Smoothly interpolate ghost cursor position
        if (cursor.visible) {
            val dx = cursor.nx - renderCursorX
            val dy = cursor.ny - renderCursorY
            if (kotlin.math.abs(dx) > 1.5f || kotlin.math.abs(dy) > 1.5f) {
                renderCursorX += dx * 0.28f
                renderCursorY += dy * 0.28f
                needsNextFrame = true
            } else {
                renderCursorX = cursor.nx
                renderCursorY = cursor.ny
            }

            val cx = CoordinateMapper.toPixelX(renderCursorX, w)
            val cy = CoordinateMapper.toPixelY(renderCursorY, h)

            // Tap ripple animation
            val sinceTap = now - cursor.tapTimestampMs
            if (cursor.tapTimestampMs > 0L && sinceTap in 0..550L) {
                val p = sinceTap / 550f
                val rippleR = (12f + p * 38f) * density
                strokePaint.pathEffect = null
                strokePaint.strokeWidth = (3.5f * (1f - p)) * density
                strokePaint.color = withAlpha(Color.parseColor("#38BDF8"), ((1f - p) * 230).toInt())
                canvas.drawCircle(cx, cy, rippleR, strokePaint)
                needsNextFrame = true
            }

            // Soft glow halo
            fillPaint.color = withAlpha(Color.parseColor("#38BDF8"), 75)
            canvas.drawCircle(cx, cy, 12f * density, fillPaint)

            // Sleek pointer triangle
            cursorPath.reset()
            cursorPath.moveTo(cx, cy)
            cursorPath.lineTo(cx, cy + 24f * density)
            cursorPath.lineTo(cx + 7f * density, cy + 18f * density)
            cursorPath.lineTo(cx + 15f * density, cy + 22f * density)
            cursorPath.close()

            fillPaint.color = Color.parseColor("#0B0F17")
            canvas.drawPath(cursorPath, fillPaint)
            strokePaint.pathEffect = null
            strokePaint.strokeWidth = 2f * density
            strokePaint.color = Color.parseColor("#38BDF8")
            canvas.drawPath(cursorPath, strokePaint)

            if (cursor.label.isNotBlank()) {
                drawPillLabel(canvas, cursor.label, cx + 16f * density, cy - 18f * density, Color.parseColor("#0284C7"), 1f)
            }
        }

        if (annotations.any { it.expiresAtMs <= now }) {
            SessionState.removeExpiredAnnotations()
        }

        if (needsNextFrame) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawPillLabel(canvas: Canvas, label: String, cx: Float, cy: Float, accent: Int, alpha: Float) {
        val clipped = label.take(36)
        val tw = textPaint.measureText(clipped)
        val padH = 10f * density
        val padV = 6f * density
        val halfW = tw / 2f + padH
        val clampedX = cx.coerceIn(halfW + 8f * density, width - halfW - 8f * density)
        val clampedY = cy.coerceIn(22f * density, height - 22f * density)

        rectF.set(clampedX - halfW, clampedY - 10f * density - padV, clampedX + halfW, clampedY + 6f * density + padV)
        noteBgPaint.color = withAlpha(Color.parseColor("#0F172A"), (230 * alpha).toInt())
        canvas.drawRoundRect(rectF, 12f * density, 12f * density, noteBgPaint)

        strokePaint.pathEffect = null
        strokePaint.strokeWidth = 1.5f * density
        strokePaint.color = withAlpha(accent, (220 * alpha).toInt())
        canvas.drawRoundRect(rectF, 12f * density, 12f * density, strokePaint)

        textPaint.color = withAlpha(Color.WHITE, (255 * alpha).toInt())
        canvas.drawText(clipped, clampedX - tw / 2f, clampedY + 2f * density, textPaint)
    }

    private fun drawNoteCard(canvas: Canvas, text: String, cx: Float, cy: Float, bg: Int, fg: Int, alpha: Float) {
        val maxTextW = width * 0.72f
        val lines = wrapText(text.take(160), maxTextW)
        val lineH = 18f * sp
        val padH = 14f * density
        val padV = 10f * density
        val cardW = (lines.maxOfOrNull { textPaint.measureText(it) } ?: 80f) + padH * 2
        val cardH = lines.size * lineH + padV * 2

        val left = (cx - cardW / 2f).coerceIn(12f * density, width - cardW - 12f * density)
        val top = (cy - cardH / 2f).coerceIn(40f * density, height - cardH - 40f * density)
        rectF.set(left, top, left + cardW, top + cardH)

        noteBgPaint.color = withAlpha(bg, (238 * alpha).toInt())
        canvas.drawRoundRect(rectF, 14f * density, 14f * density, noteBgPaint)

        strokePaint.pathEffect = null
        strokePaint.strokeWidth = 1.5f * density
        strokePaint.color = withAlpha(Color.parseColor("#38BDF8"), (210 * alpha).toInt())
        canvas.drawRoundRect(rectF, 14f * density, 14f * density, strokePaint)

        textPaint.color = withAlpha(fg, (255 * alpha).toInt())
        lines.forEachIndexed { i, line ->
            canvas.drawText(line, left + padH, top + padV + (i + 0.8f) * lineH, textPaint)
        }
    }

    private fun wrapText(text: String, maxWidth: Float): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (textPaint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = word
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines.take(4)
    }

    private fun parseColorSafe(hex: String, fallback: Int): Int {
        return runCatching { Color.parseColor(hex) }.getOrDefault(fallback)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }
}
