// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.FramePhases
import com.timkrest.framehud.MetricValue
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PanelVerdictTest {

    @Test
    fun `without jank nothing is blamed`() {
        assertEquals(PanelVerdict.Ok, verdict(jankPercent = 4.9f, drawMs = 20f))
    }

    @Test
    fun `the slowest phase is blamed`() {
        val attention = assertIs<PanelVerdict.Attention>(verdict(jankPercent = 10f, drawMs = 9f))
        assertEquals(LABEL_DRAW, attention.phaseLabel)
        assertEquals(9f, attention.phaseAvgMs, TOLERANCE)
    }

    @Test
    fun `delay can be blamed`() {
        val attention = assertIs<PanelVerdict.Attention>(
            verdict(jankPercent = 10f, drawMs = 4f, unknownDelayMs = 11f),
        )
        assertEquals(LABEL_DELAY, attention.phaseLabel)
    }

    @Test
    fun `the render thread can be blamed`() {
        val attention = assertIs<PanelVerdict.Attention>(verdict(jankPercent = 10f, drawMs = 4f, swapMs = 12f))
        assertEquals(LABEL_SWAP, attention.phaseLabel)
    }

    @Test
    fun `on an emulator render phases are not blamed`() {
        val attention = assertIs<PanelVerdict.Attention>(
            verdict(jankPercent = 10f, drawMs = 4f, swapMs = 12f, isEmulator = true),
        )
        assertEquals(LABEL_DRAW, attention.phaseLabel)
    }

    private fun verdict(
        jankPercent: Float,
        drawMs: Float = 0f,
        unknownDelayMs: Float = 0f,
        swapMs: Float = 0f,
        isEmulator: Boolean = false,
    ): PanelVerdict = panelVerdict(
        phases = FramePhases.of(
            unknownDelay = MetricValue.of(averageMs = unknownDelayMs),
            draw = MetricValue.of(averageMs = drawMs),
            swapBuffers = MetricValue.of(averageMs = swapMs),
        ),
        jankPercent = jankPercent,
        isEmulator = isEmulator,
    )

    private companion object {
        const val TOLERANCE = 0.0001f
    }
}
