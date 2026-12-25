// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import org.junit.Test
import kotlin.test.assertEquals

class PhaseAveragesTest {

    @Test
    fun `gpu work under the swap is not unattributed`() {
        val phases = PhaseAverages.of(drawMs = 4f, syncMs = 1f, commandIssueMs = 2f, swapBuffersMs = 3f, gpuMs = 9f, totalMs = 17f)

        assertEquals(1f, phases.unattributedMs, TOLERANCE)
    }

    @Test
    fun `a swap longer than the gpu is subtracted whole`() {
        val phases = PhaseAverages.of(drawMs = 4f, swapBuffersMs = 8f, gpuMs = 3f, totalMs = 13f)

        assertEquals(1f, phases.unattributedMs, TOLERANCE)
    }

    @Test
    fun `the live phases leave the same remainder`() {
        val phases = FramePhases.of(
            draw = MetricValue.of(currentMs = 5f, averageMs = 4f),
            swapBuffers = MetricValue.of(currentMs = 6f, averageMs = 3f),
            gpu = MetricValue.of(currentMs = 2f, averageMs = 9f),
            total = MetricValue.of(currentMs = 13f, averageMs = 14f),
        )

        assertEquals(MetricValue.of(currentMs = 2f, averageMs = 1f), phases.unattributed)
    }

    @Test
    fun `the culprit is the longest phase of the slowest stage`() {
        val manySmallCpuPhases =
            PhaseAverages.of(unknownDelayMs = 6f, inputMs = 4f, animationMs = 3f, layoutMs = 5f, swapBuffersMs = 7f)

        assertEquals(PipelineStage.CPU, manySmallCpuPhases.bottleneckStage)
        assertEquals(FramePhase.LAYOUT, manySmallCpuPhases.culprit)
    }

    @Test
    fun `a wait longer than every stage is the culprit`() {
        assertEquals(FramePhase.UNKNOWN_DELAY, PhaseAverages.of(unknownDelayMs = 13f, layoutMs = 5f, drawMs = 7f).culprit)
        assertEquals(FramePhase.DRAW, PhaseAverages.of(unknownDelayMs = 11f, layoutMs = 5f, drawMs = 7f).culprit)
    }

    private companion object {
        const val TOLERANCE = 0.0001f
    }
}
