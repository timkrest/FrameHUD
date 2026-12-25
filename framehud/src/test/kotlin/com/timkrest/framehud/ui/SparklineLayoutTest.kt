// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.FrameHistory
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SparklineLayoutTest {

    @Test
    fun `a narrow chart keeps the worst frames`() {
        val history = historyOf(
            totalsMs = floatArrayOf(10f, 50f, 10f, 10f, 10f, 10f, 10f, 10f),
            budgetsMs = FloatArray(8) { 16f },
        )
        val frames = worstFramePerSlot(history = history, slotCount = 4)
        assertEquals(listOf(50f, 10f, 10f, 10f), List(frames.size, frames::totalMsAt))
    }

    @Test
    fun `a history that fits is drawn as it is`() {
        val history = historyOf(totalsMs = floatArrayOf(10f, 50f), budgetsMs = floatArrayOf(16f, 16f))
        assertSame(history, worstFramePerSlot(history = history, slotCount = 2))
    }

    @Test
    fun `a bar shows the frame with the largest overrun`() {
        val history = historyOf(totalsMs = floatArrayOf(40f, 30f), budgetsMs = floatArrayOf(39f, 10f))
        val frames = worstFramePerSlot(history = history, slotCount = 1)
        assertEquals(30f, frames.totalMsAt(0), TOLERANCE)
        assertEquals(10f, frames.budgetMsAt(0), TOLERANCE)
    }

    @Test
    fun `the scale grows by doubling`() {
        assertEquals(20f, fullHeightFor(peakMs = 12f), TOLERANCE)
        assertEquals(20f, fullHeightFor(peakMs = 20f), TOLERANCE)
        assertEquals(40f, fullHeightFor(peakMs = 21f), TOLERANCE)
        assertEquals(80f, fullHeightFor(peakMs = 45f), TOLERANCE)
    }

    @Test
    fun `the scale has a limit`() {
        assertEquals(160f, fullHeightFor(peakMs = 5_000f), TOLERANCE)
    }

    private fun historyOf(totalsMs: FloatArray, budgetsMs: FloatArray): FrameHistory =
        FrameHistory.of(totalsMs = totalsMs, budgetsMs = budgetsMs)

    private fun fullHeightFor(peakMs: Float): Float = budgetDoublingCovering(
        bars = historyOf(totalsMs = floatArrayOf(peakMs), budgetsMs = floatArrayOf(BUDGET_MS)),
        frameBudgetMs = BUDGET_MS,
    )

    private companion object {
        const val BUDGET_MS = 10f
        const val TOLERANCE = 0.0001f
    }
}
