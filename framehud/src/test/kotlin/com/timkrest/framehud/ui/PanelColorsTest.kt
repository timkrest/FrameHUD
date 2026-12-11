// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import androidx.compose.ui.graphics.Color
import org.junit.Test
import kotlin.test.assertEquals

class PanelColorsTest {

    @Test
    fun `fps color depends on the refresh rate`() {
        assertEquals(TextGood, fpsColor(fps = 60, refreshRateHz = 60f))
        assertEquals(TextWarning, fpsColor(fps = 60, refreshRateHz = 120f))
        assertEquals(TextNormal, fpsColor(fps = 100, refreshRateHz = 120f))
        assertEquals(TextGood, fpsColor(fps = 118, refreshRateHz = 120f))
        assertEquals(TextHeader, fpsColor(fps = 0, refreshRateHz = 120f))
    }

    @Test
    fun `any overrun changes the color`() {
        assertEquals(TextGood, overrunColor(overrunMs = -4f))
        assertEquals(TextGood, overrunColor(overrunMs = 0f))
        assertEquals(TextCaution, overrunColor(overrunMs = 4f))
        assertEquals(TextWarning, overrunColor(overrunMs = 20f))
    }

    @Test
    fun `only the blamed phase turns amber`() {
        assertEquals(TextNormal, phaseColor(valueMs = 4f, isAttention = false))
        assertEquals(TextCaution, phaseColor(valueMs = 4f, isAttention = true))
        assertEquals(TextWarning, phaseColor(valueMs = 20f, isAttention = true))
    }

    @Test
    fun `a bar uses the budget of its frame`() {
        assertEquals(TextGood, sparklineBarColor(totalMs = 8f, budgetMs = FRAME_BUDGET_MS))
        assertEquals(TextCaution, sparklineBarColor(totalMs = 20f, budgetMs = FRAME_BUDGET_MS))
        assertEquals(TextWarning, sparklineBarColor(totalMs = 20f, budgetMs = 8.3f))
    }

    private fun overrunColor(overrunMs: Float): Color = metricRowColor(
        valueMs = overrunMs,
        frameBudgetMs = FRAME_BUDGET_MS,
        kind = MetricRowKind.OVERRUN,
        isAttention = false,
    )

    private fun phaseColor(valueMs: Float, isAttention: Boolean): Color = metricRowColor(
        valueMs = valueMs,
        frameBudgetMs = FRAME_BUDGET_MS,
        kind = MetricRowKind.PHASE,
        isAttention = isAttention,
    )

    private companion object {
        const val FRAME_BUDGET_MS = 16.7f
    }
}
