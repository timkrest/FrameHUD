// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.PhaseAverages
import org.junit.Test
import kotlin.test.assertEquals

class FrameWindowTest {

    private val window = FrameWindow(size = 8)

    private fun addFrame(totalMs: Float, frameBudgetMs: Float = BUDGET_MS, frameEndNs: Long = 0L) {
        window.add(durationsMs = phaseDurationsMs(totalMs), frameBudgetMs = frameBudgetMs, frameEndNs = frameEndNs)
    }

    @Test
    fun `fps counts frames completed within the last second`() {
        val second = 1_000_000_000L
        addFrame(totalMs = 10f, frameEndNs = second / 2)
        addFrame(totalMs = 10f, frameEndNs = second)
        addFrame(totalMs = 10f, frameEndNs = second * 2)
        assertEquals(2, window.fps(nowNs = second * 2))
        assertEquals(1, window.fps(nowNs = second * 3))
        assertEquals(0, window.fps(nowNs = second * 4))
    }

    @Test
    fun `percentile and worst frame use the total time`() {
        (1..8).forEach { addFrame(totalMs = it.toFloat()) }
        assertEquals(8f, window.worstTotalMs(), TOLERANCE)
        assertEquals(4f, window.totalPercentile(50f), TOLERANCE)
    }

    @Test
    fun `history keeps each frame with its budget`() {
        addFrame(totalMs = 1f, frameBudgetMs = 16.6f)
        addFrame(totalMs = 2f, frameBudgetMs = 8.3f)
        addFrame(totalMs = 20f, frameBudgetMs = 11.1f)
        val history = window.history()
        assertEquals(listOf(1f, 2f, 20f), List(history.size, history::totalMsAt))
        assertEquals(listOf(16.6f, 8.3f, 11.1f), List(history.size, history::budgetMsAt))
    }

    @Test
    fun `jank percent covers only the current window`() {
        repeat(4) { addFrame(totalMs = 10f) }
        repeat(4) { addFrame(totalMs = 20f) }
        assertEquals(50f, window.jankPercent(), TOLERANCE)

        repeat(4) { addFrame(totalMs = 20f) }
        assertEquals(100f, window.jankPercent(), TOLERANCE)
    }

    @Test
    fun `late frames are averaged apart from the rest`() {
        repeat(6) { window.add(phaseDurationsMs(totalMs = 6f, layoutMs = 5f), BUDGET_MS, frameEndNs = 0L) }
        listOf(30f, 50f).forEach { delayMs ->
            window.add(
                durationsMs = phaseDurationsMs(totalMs = delayMs + 6f, layoutMs = 3f, unknownDelayMs = delayMs),
                frameBudgetMs = BUDGET_MS,
                frameEndNs = 0L,
            )
        }

        assertEquals(2, window.lateFrames())
        assertEquals(
            PhaseAverages.of(unknownDelayMs = 40f, layoutMs = 3f, totalMs = 46f),
            window.lateFramePhases(hasGpuDuration = false),
        )
    }

    @Test
    fun `a frame that leaves the window no longer counts as late`() {
        addFrame(totalMs = 40f)
        repeat(8) { addFrame(totalMs = 10f) }

        assertEquals(PhaseAverages.EMPTY, window.lateFramePhases(hasGpuDuration = true))
    }

    @Test
    fun `clear drops all frames`() {
        addFrame(totalMs = 20f, frameEndNs = 1L)
        window.clear()
        assertEquals(0f, window.jankPercent(), TOLERANCE)
        assertEquals(0, window.fps(nowNs = 1L))
        assertEquals(0, window.history().size)
    }

    private companion object {
        const val BUDGET_MS = 16f
        const val TOLERANCE = 0.0001f
    }
}
