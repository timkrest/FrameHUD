// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.PhaseAverages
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
        assertEquals(FramePhase.DRAW, attention.phase)
        assertEquals(9f, attention.lateFrameAverageMs, TOLERANCE)
    }

    @Test
    fun `delay can be blamed`() {
        val attention = assertIs<PanelVerdict.Attention>(
            verdict(jankPercent = 10f, drawMs = 4f, unknownDelayMs = 11f),
        )
        assertEquals(FramePhase.UNKNOWN_DELAY, attention.phase)
    }

    @Test
    fun `the render thread can be blamed`() {
        val attention = assertIs<PanelVerdict.Attention>(verdict(jankPercent = 10f, drawMs = 4f, swapMs = 12f))
        assertEquals(FramePhase.SWAP_BUFFERS, attention.phase)
    }

    @Test
    fun `on an emulator render phases are not blamed`() {
        val attention = assertIs<PanelVerdict.Attention>(
            verdict(jankPercent = 10f, drawMs = 4f, swapMs = 12f, isEmulator = true),
        )
        assertEquals(FramePhase.DRAW, attention.phase)
    }

    private fun verdict(
        jankPercent: Float,
        drawMs: Float = 0f,
        unknownDelayMs: Float = 0f,
        swapMs: Float = 0f,
        isEmulator: Boolean = false,
    ): PanelVerdict = panelVerdict(
        window = FrameWindowStats.of(
            jankPercent = jankPercent,
            lateFramePhases = PhaseAverages.of(
                unknownDelayMs = unknownDelayMs,
                drawMs = drawMs,
                swapBuffersMs = swapMs,
            ),
        ),
        isEmulator = isEmulator,
    )

    private companion object {
        const val TOLERANCE = 0.0001f
    }
}
