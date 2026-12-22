package com.skypilot.agent.accessibility

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.skypilot.agent.core.CoordinateMapper
import com.skypilot.agent.core.UiElementNode

object UiTreeExtractor {

    fun extract(root: AccessibilityNodeInfo?, screenWidth: Int, screenHeight: Int, maxNodes: Int = 90): List<UiElementNode> {
        if (root == null || screenWidth <= 0 || screenHeight <= 0) return emptyList()
        val result = mutableListOf<UiElementNode>()
        val bounds = Rect()
        traverse(root, screenWidth, screenHeight, bounds, result, maxNodes, depth = 0)
        return result
    }

    private fun traverse(
        node: AccessibilityNodeInfo?,
        screenW: Int,
        screenH: Int,
        rect: Rect,
        out: MutableList<UiElementNode>,
        maxNodes: Int,
        depth: Int
    ) {
        if (node == null || out.size >= maxNodes || depth > 28) return
        if (!node.isVisibleToUser) return

        node.getBoundsInScreen(rect)
        val hasSize = rect.width() > 8 && rect.height() > 8 &&
            rect.right > 0 && rect.bottom > 0 &&
            rect.left < screenW && rect.top < screenH

        val text = node.text?.toString()?.trim()?.replace("\n", " ")?.take(70) ?: ""
        val desc = node.contentDescription?.toString()?.trim()?.replace("\n", " ")?.take(70) ?: ""
        val viewId = node.viewIdResourceName ?: ""
        val clickable = node.isClickable || node.isCheckable
        val editable = node.isEditable
        val scrollable = node.isScrollable

        val useful = hasSize && (text.isNotEmpty() || desc.isNotEmpty() || clickable || editable || scrollable)
        if (useful) {
            out.add(
                UiElementNode(
                    text = text,
                    contentDesc = desc,
                    className = node.className?.toString()?.substringAfterLast('.') ?: "View",
                    viewId = viewId,
                    clickable = clickable,
                    editable = editable,
                    scrollable = scrollable,
                    leftN = CoordinateMapper.toNormalized(rect.left.coerceAtLeast(0), screenW),
                    topN = CoordinateMapper.toNormalized(rect.top.coerceAtLeast(0), screenH),
                    rightN = CoordinateMapper.toNormalized(rect.right.coerceAtMost(screenW), screenW),
                    bottomN = CoordinateMapper.toNormalized(rect.bottom.coerceAtMost(screenH), screenH)
                )
            )
        }

        val count = node.childCount
        for (i in 0 until count) {
            if (out.size >= maxNodes) break
            traverse(node.getChild(i), screenW, screenH, rect, out, maxNodes, depth + 1)
        }
    }

    fun formatCompact(nodes: List<UiElementNode>): String {
        if (nodes.isEmpty()) return "(no accessible elements)"
        return buildString {
            nodes.forEachIndexed { idx, n ->
                val flags = buildList {
                    if (n.clickable) add("tap")
                    if (n.editable) add("edit")
                    if (n.scrollable) add("scroll")
                }.joinToString(",")
                val flagPart = if (flags.isNotEmpty()) " [$flags]" else ""
                append(idx)
                append(": ")
                append(n.className)
                if (n.label.isNotBlank()) {
                    append(" \"")
                    append(n.label)
                    append("\"")
                }
                append(" (")
                append(n.leftN).append(',').append(n.topN).append(',')
                append(n.rightN).append(',').append(n.bottomN)
                append(")")
                append(flagPart)
                append('\n')
            }
        }
    }
}
