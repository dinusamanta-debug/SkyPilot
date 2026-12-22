package com.skypilot.agent.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.skypilot.agent.core.AgentMode
import com.skypilot.agent.core.SafetyReviewRequest
import com.skypilot.agent.core.SessionPhase
import kotlin.math.abs

/**
 * Compact draggable Skydive-style floating pill with live status dot, Mic toggle,
 * Mode toggle (Act/Guide), Text prompt drawer, Instant STOP button, and Safety Review card.
 */
@SuppressLint("ViewConstructor")
class FloatingHudView(
    context: Context,
    private val onDrag: (dx: Int, dy: Int) -> Unit,
    private val onMicToggle: () -> Unit,
    private val onModeToggle: () -> Unit,
    private val onSendText: (String) -> Unit,
    private val onStopPressed: () -> Unit,
    private val onReviewDecision: (Boolean) -> Unit,
    private val onInputExpandedChanged: (Boolean) -> Unit
) : LinearLayout(context) {

    private val d = context.resources.displayMetrics.density
    private fun dp(value: Int): Int = (value * d).toInt()

    private val statusDot: View
    private val statusLabel: TextView
    private val modeChip: TextView
    private val micBtn: TextView
    private val typeBtn: TextView
    private val stopBtn: TextView

    private val inputRow: LinearLayout
    private val promptInput: EditText
    private val reviewCard: LinearLayout
    private val reviewTitle: TextView
    private val reviewReason: TextView

    private var isInputOpen = false
    private var initialX = 0f
    private var initialY = 0f
    private var dragging = false

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL

        // Main sleek dark glass pill
        val pill = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#EA0F172A"))
                setStroke(dp(1), Color.parseColor("#5538BDF8"))
            }
            elevation = dp(8).toFloat()
        }

        statusDot = View(context).apply {
            layoutParams = LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#10B981"))
            }
        }

        statusLabel = TextView(context).apply {
            text = "SkyPilot"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LayoutParams(dp(108), LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
        }

        modeChip = makeActionChip("ACT", "#1E293B", "#38BDF8").apply {
            setOnClickListener { onModeToggle() }
        }

        micBtn = makeActionChip("MIC", "#0C4A6E", "#E0F2FE").apply {
            setOnClickListener { onMicToggle() }
        }

        typeBtn = makeActionChip("TYPE", "#1E293B", "#E2E8F0").apply {
            setOnClickListener { toggleInputDrawer() }
        }

        stopBtn = makeActionChip("STOP", "#B91C1C", "#FFFFFF").apply {
            setOnClickListener { onStopPressed() }
        }

        pill.addView(statusDot)
        pill.addView(statusLabel)
        pill.addView(modeChip)
        pill.addView(micBtn)
        pill.addView(typeBtn)
        pill.addView(stopBtn)
        addView(pill)

        // Expandable text command bar
        inputRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = GONE
            setPadding(dp(10), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#F0131A27"))
                setStroke(dp(1), Color.parseColor("#6638BDF8"))
            }
            layoutParams = LayoutParams(dp(336), LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
        }

        promptInput = EditText(context).apply {
            hint = "Steer SkyPilot (BN or EN)..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            textSize = 13f
            setBackgroundColor(Color.TRANSPARENT)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submitPrompt()
                    true
                } else false
            }
        }

        val sendBtn = makeActionChip("GO", "#0284C7", "#FFFFFF").apply {
            setOnClickListener { submitPrompt() }
        }

        inputRow.addView(promptInput)
        inputRow.addView(sendBtn)
        addView(inputRow)

        // Skydive-style Safety Review Card
        reviewCard = LinearLayout(context).apply {
            orientation = VERTICAL
            visibility = GONE
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#F51E293B"))
                setStroke(dp(2), Color.parseColor("#F59E0B"))
            }
            layoutParams = LayoutParams(dp(336), LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        }

        reviewTitle = TextView(context).apply {
            setTextColor(Color.parseColor("#FDE68A"))
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        reviewReason = TextView(context).apply {
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 12f
            setPadding(0, dp(4), 0, dp(10))
        }

        val reviewActions = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.END
        }

        val cancelBtn = makeActionChip("CANCEL", "#334155", "#F8FAFC").apply {
            setOnClickListener { onReviewDecision(false) }
        }
        val approveBtn = makeActionChip("APPROVE", "#10B981", "#062018").apply {
            setOnClickListener { onReviewDecision(true) }
        }
        reviewActions.addView(cancelBtn)
        reviewActions.addView(approveBtn)

        reviewCard.addView(reviewTitle)
        reviewCard.addView(reviewReason)
        reviewCard.addView(reviewActions)
        addView(reviewCard)

        setupDragListener(pill)
    }

    private fun makeActionChip(label: String, bgHex: String, fgHex: String): TextView {
        return TextView(context).apply {
            text = label
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor(fgHex))
            setPadding(dp(9), dp(6), dp(9), dp(6))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor(bgHex))
            }
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragListener(handle: View) {
        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = event.rawX
                    initialY = event.rawY
                    dragging = false
                    false
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialX).toInt()
                    val dy = (event.rawY - initialY).toInt()
                    if (dragging || abs(dx) > dp(6) || abs(dy) > dp(6)) {
                        dragging = true
                        onDrag(dx, dy)
                        initialX = event.rawX
                        initialY = event.rawY
                        true
                    } else false
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging
                else -> false
            }
        }
    }

    private fun toggleInputDrawer() {
        isInputOpen = !isInputOpen
        inputRow.visibility = if (isInputOpen) VISIBLE else GONE
        onInputExpandedChanged(isInputOpen)
        if (isInputOpen) {
            promptInput.requestFocus()
            postDelayed({
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(promptInput, InputMethodManager.SHOW_IMPLICIT)
            }, 80L)
        } else {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(promptInput.windowToken, 0)
        }
    }

    private fun submitPrompt() {
        val text = promptInput.text?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) {
            promptInput.setText("")
            isInputOpen = false
            inputRow.visibility = GONE
            onInputExpandedChanged(false)
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(promptInput.windowToken, 0)
            onSendText(text)
        }
    }

    fun updateState(
        phase: SessionPhase,
        status: String,
        mode: AgentMode,
        micActive: Boolean,
        review: SafetyReviewRequest?
    ) {
        statusLabel.text = status.ifBlank { phase.label }
        val dotColor = when (phase) {
            SessionPhase.IDLE -> "#64748B"
            SessionPhase.CONNECTING -> "#818CF8"
            SessionPhase.LISTENING -> "#10B981"
            SessionPhase.THINKING -> "#38BDF8"
            SessionPhase.ACTING -> "#0EA5E9"
            SessionPhase.WAITING_REVIEW -> "#F59E0B"
            SessionPhase.PAUSED -> "#FBBF24"
            SessionPhase.ERROR -> "#EF4444"
        }
        (statusDot.background as? GradientDrawable)?.setColor(Color.parseColor(dotColor))

        modeChip.text = if (mode == AgentMode.ACT) "ACT" else "GUIDE"
        (modeChip.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (mode == AgentMode.ACT) "#1E293B" else "#312E81")
        )

        micBtn.text = if (micActive) "ON" else "MIC"
        (micBtn.background as? GradientDrawable)?.setColor(
            Color.parseColor(if (micActive) "#059669" else "#0C4A6E")
        )

        if (review != null) {
            reviewCard.visibility = VISIBLE
            reviewTitle.text = "⚠ ${review.actionTitle}"
            reviewReason.text = listOf(review.reason, review.detail).filter { it.isNotBlank() }.joinToString("\n")
        } else {
            reviewCard.visibility = GONE
        }
    }
}
