package com.skypilot.agent

import com.skypilot.agent.core.AgentAction
import com.skypilot.agent.core.CoordinateMapper
import com.skypilot.agent.core.JsonParser
import com.skypilot.agent.core.OverlayAnnotation
import com.skypilot.agent.core.SafetyGuard
import com.skypilot.agent.core.UiElementNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test
    fun coordinateMapper_clampsAndScales() {
        assertEquals(540f, CoordinateMapper.toPixelX(500f, 1080), 0.1f)
        assertEquals(0f, CoordinateMapper.toPixelX(-50f, 1080), 0.1f)
        assertEquals(2400f, CoordinateMapper.toPixelY(1200f, 2400), 0.1f)
        assertEquals(250, CoordinateMapper.toNormalized(270, 1080))
    }

    @Test
    fun jsonParser_parsesFencedJsonWithMixedActions() {
        val raw = """
            ```json
            {
              "thought": "Tap the search button and highlight it",
              "say": "Opening search",
              "done": false,
              "actions": [
                {"type": "circle", "x": 850, "y": 110, "radius": 60, "label": "Search", "color": "#38BDF8"},
                {"type": "tap", "x": 850, "y": 110, "reason": "Tap Search"},
                {"type": "swipe", "direction": "down", "reason": "Scroll feed"}
              ]
            }
            ```
        """.trimIndent()

        val resp = JsonParser.parseVisionResponse(raw)
        assertEquals("Opening search", resp.say)
        assertEquals(3, resp.actions.size)
        assertTrue(resp.actions[0] is AgentAction.Annotate)
        val circle = (resp.actions[0] as AgentAction.Annotate).annotation as OverlayAnnotation.Circle
        assertEquals("Search", circle.label)
        assertTrue(resp.actions[1] is AgentAction.Tap)
        assertTrue(resp.actions[2] is AgentAction.Swipe)
    }

    @Test
    fun jsonParser_sanitizesInvalidColors() {
        val raw = """{"actions":[{"type":"note","x":500,"y":200,"text":"Hi","bg_color":"not-a-color"}]}"""
        val resp = JsonParser.parseVisionResponse(raw)
        val note = (resp.actions.first() as AgentAction.Annotate).annotation as OverlayAnnotation.Note
        assertEquals("#0F172A", note.bgColorHex)
    }

    @Test
    fun safetyGuard_flagsEnglishAndBengaliRiskyTaps() {
        val sendNode = UiElementNode(
            text = "Send", contentDesc = "", className = "Button", viewId = "",
            clickable = true, editable = false, scrollable = false,
            leftN = 780, topN = 840, rightN = 960, bottomN = 920
        )
        val reviewEn = SafetyGuard.evaluate(AgentAction.Tap(860f, 880f, "Submit message"), listOf(sendNode))
        assertNotNull(reviewEn)

        val bnNode = UiElementNode(
            text = "ডিলিট", contentDesc = "", className = "Button", viewId = "",
            clickable = true, editable = false, scrollable = false,
            leftN = 100, topN = 500, rightN = 400, bottomN = 600
        )
        val reviewBn = SafetyGuard.evaluate(AgentAction.Tap(250f, 550f, ""), listOf(bnNode))
        assertNotNull(reviewBn)

        val safeNode = UiElementNode(
            text = "Play", contentDesc = "", className = "Button", viewId = "",
            clickable = true, editable = false, scrollable = false,
            leftN = 100, topN = 500, rightN = 400, bottomN = 600
        )
        val safeReview = SafetyGuard.evaluate(AgentAction.Tap(250f, 550f, "Play video"), listOf(safeNode))
        assertNull(safeReview)
    }
}
