// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class JankDiagnosisTest {

    @Test
    fun `without jank the measured numbers stay`() {
        val diagnosis = diagnose(metrics = metrics(jankPercent = 1f, worstFrameMs = 21f, frameBudgetMs = 8f))

        assertEquals(
            JankDiagnosis.of(
                cause = JankCause.None,
                severity = JankSeverity.NONE,
                jankPercent = 1f,
                worstFrameMs = 21f,
                frameBudgetMs = 8f,
            ),
            diagnosis,
        )
    }

    @Test
    fun `the thresholds are inclusive`() {
        assertEquals(JankSeverity.NONE, JankSeverity.of(JankSeverity.WARNING_JANK_PERCENT - 0.1f))
        assertEquals(JankSeverity.WARNING, JankSeverity.of(JankSeverity.WARNING_JANK_PERCENT))
        assertEquals(JankSeverity.SEVERE, JankSeverity.of(JankSeverity.SEVERE_JANK_PERCENT))
    }

    @Test
    fun `throttling comes before other causes`() {
        val diagnosis = diagnose(
            metrics = metrics(jankPercent = 30f, unknownDelayMs = 20f),
            memory = MemoryStats.of(recentBlockingGcPercent = 50f),
            thermal = ThermalStats.of(level = ThermalLevel.SEVERE, headroom = null),
            choreographerTicksPerSecond = 10,
        )
        assertEquals(JankCause.Thermal.of(ThermalLevel.SEVERE), diagnosis.cause)
    }

    @Test
    fun `gc comes before vsync starvation`() {
        val diagnosis = diagnose(
            metrics = metrics(jankPercent = 30f),
            memory = MemoryStats.of(recentBlockingGcPercent = 3f),
            choreographerTicksPerSecond = 10,
        )
        assertEquals(JankCause.Gc.of(recentTimePercent = 3f), diagnosis.cause)
    }

    @Test
    fun `gc is blamed from two percent of the recent time`() {
        fun causeFor(recentBlockingGcPercent: Float) = diagnose(
            metrics = metrics(jankPercent = 30f, busiestStageMs = 12f),
            memory = MemoryStats.of(recentBlockingGcPercent = recentBlockingGcPercent),
        ).cause

        assertIs<JankCause.Stage>(causeFor(recentBlockingGcPercent = 1.9f))
        assertIs<JankCause.Gc>(causeFor(recentBlockingGcPercent = 2f))
    }

    @Test
    fun `gc earlier in the session is not blamed`() {
        val diagnosis = diagnose(
            metrics = metrics(jankPercent = 30f, busiestStageMs = 12f),
            memory = MemoryStats.of(blockingGcCount = 40, blockingGcTimeMs = 5_000L, recentBlockingGcPercent = 0f),
        )

        assertIs<JankCause.Stage>(diagnosis.cause)
    }

    @Test
    fun `vsync starvation comes before phases`() {
        val diagnosis = diagnose(
            metrics = metrics(jankPercent = 30f, busiestStageMs = 12f),
            choreographerTicksPerSecond = 30,
        )
        assertEquals(JankCause.VsyncStarvation.of(ticksPerSecond = 30, refreshRateHz = 60f), diagnosis.cause)
    }

    @Test
    fun `an app the system runs at half the display rate is not starved`() {
        val halfRate = PerformanceMetrics.of(
            window = metrics(jankPercent = 30f, busiestStageMs = 12f).window,
            display = DisplayInfo.of(refreshRateHz = 120f, frameBudgetMs = 16.6f),
        )

        assertIs<JankCause.Stage>(diagnose(halfRate, choreographerTicksPerSecond = 60).cause)
        assertIs<JankCause.VsyncStarvation>(diagnose(halfRate, choreographerTicksPerSecond = 30).cause)
    }

    @Test
    fun `late start comes before the slowest stage`() {
        val diagnosis = diagnose(metrics = metrics(jankPercent = 30f, unknownDelayMs = 14f, busiestStageMs = 9f))
        assertEquals(JankCause.LateStart.of(delayMs = 14f), diagnosis.cause)
    }

    @Test
    fun `otherwise the slowest stage is the cause`() {
        val diagnosis = diagnose(
            metrics = metrics(
                jankPercent = 30f,
                unknownDelayMs = 1f,
                busiestStageMs = 11f,
                bottleneckStage = PipelineStage.GPU,
            ),
        )
        assertEquals(JankCause.Stage.of(stage = PipelineStage.GPU, averageMs = 11f), diagnosis.cause)
    }

    @Test
    fun `the stage summary speaks of late frames`() {
        assertEquals("cpu bound, 5.7 ms per late frame", JankCause.Stage.of(PipelineStage.CPU, averageMs = 5.7f).summary)
    }

    private fun diagnose(
        metrics: PerformanceMetrics,
        memory: MemoryStats = MemoryStats.EMPTY,
        thermal: ThermalStats = ThermalStats.EMPTY,
        choreographerTicksPerSecond: Int = 60,
    ): JankDiagnosis = JankDiagnosis.of(
        metrics = metrics,
        memory = memory,
        thermal = thermal,
        choreographerTicksPerSecond = choreographerTicksPerSecond,
    )

    private fun metrics(
        jankPercent: Float,
        unknownDelayMs: Float = 0f,
        busiestStageMs: Float = 0f,
        bottleneckStage: PipelineStage = PipelineStage.CPU,
        worstFrameMs: Float = 0f,
        frameBudgetMs: Float = 16.7f,
    ): PerformanceMetrics {
        val latePhases = when (bottleneckStage) {
            PipelineStage.CPU -> PhaseAverages.of(unknownDelayMs = unknownDelayMs, drawMs = busiestStageMs)
            PipelineStage.RENDER -> PhaseAverages.of(unknownDelayMs = unknownDelayMs, syncMs = busiestStageMs)
            PipelineStage.GPU -> PhaseAverages.of(unknownDelayMs = unknownDelayMs, gpuMs = busiestStageMs)
        }
        return PerformanceMetrics.of(
            window = FrameWindowStats.of(
                jankPercent = jankPercent,
                worstFrameMs = worstFrameMs,
                frameBudgetMs = frameBudgetMs,
                lateFramePhases = latePhases,
            ),
            display = DisplayInfo.of(refreshRateHz = 60f),
        )
    }

    private companion object {
        const val TOLERANCE = 0.0001f
    }
}
