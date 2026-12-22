package com.skypilot.agent.core

/**
 * Skydive-style safety guardrail that detects potentially irreversible actions
 * (sending messages, deleting data, payments, uninstalls, posting publicly)
 * and asks for user confirmation before executing.
 */
object SafetyGuard {

    private val riskyTerms = listOf(
        "send", "delete", "remove", "erase", "permanently", "clear all", "factory reset",
        "uninstall", "pay", "payment", "purchase", "buy now", "checkout", "place order",
        "transfer", "withdraw", "confirm order", "post now", "publish", "submit payment",
        "sign out", "deactivate", "close account", "block user", "format",
        // Bengali & Banglish terms
        "পাঠান", "ডিলিট", "মুছুন", "পে করুন", "অর্ডার", "কিনুন", "ট্রান্সফার",
        "আনইনস্টল", "পোস্ট", "pathao", "pathan", "delete koro", "pay koro"
    )

    fun evaluate(action: AgentAction, activeNodes: List<UiElementNode> = emptyList()): SafetyReviewRequest? {
        return when (action) {
            is AgentAction.AskReview -> SafetyReviewRequest(
                actionTitle = action.title.ifBlank { "Confirm Action" },
                reason = action.reason.ifBlank { "SkyPilot paused so you can review this step." },
                detail = action.detail
            )

            is AgentAction.Tap -> {
                val hitNode = activeNodes.firstOrNull { node ->
                    action.nx in node.leftN.toFloat()..node.rightN.toFloat() &&
                        action.ny in node.topN.toFloat()..node.bottomN.toFloat() &&
                        node.label.isNotBlank()
                }
                val combined = "${action.reason} ${hitNode?.label.orEmpty()}".lowercase()
                val matched = riskyTerms.firstOrNull { combined.contains(it) }
                if (matched != null) {
                    SafetyReviewRequest(
                        actionTitle = "Confirm Tap (${hitNode?.label?.ifBlank { "Button" } ?: "Screen"})",
                        reason = "This tap looks sensitive (matched \"$matched\").",
                        detail = action.reason
                    )
                } else null
            }

            is AgentAction.TypeText -> {
                if (action.pressEnter) {
                    val lower = action.reason.lowercase()
                    val matched = riskyTerms.firstOrNull { lower.contains(it) }
                    if (matched != null) {
                        SafetyReviewRequest(
                            actionTitle = "Confirm Submit",
                            reason = "Typing and submitting may trigger \"$matched\".",
                            detail = "Text: ${action.text.take(80)}"
                        )
                    } else null
                } else null
            }

            else -> null
        }
    }
}
