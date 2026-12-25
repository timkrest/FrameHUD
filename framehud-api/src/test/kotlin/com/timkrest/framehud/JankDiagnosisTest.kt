// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class JankDiagnosisTest {

    @Test
    fun `no jank means healthy`() {
        val diagnosis = diagnose(metrics = metrics(jankPercent = 1f))
        assertEquals(JankDiagnosis.HEALTHY, diagnosis)
    }

    @Test
    fun `the thresholds are inclusive`() {
        assertEquals(JankSeverity.NONE, JankSeverity.of(JankSeverity.WARNING_JANK_PERCENT - 0.1f))
        assertEquals(JankSeverity.WARNING, JankSeverity.of(JankSeverity.WARNING_JANK_PERCENT))
        assertEquals(JankSeverity.SEVERE, JankSeverity.of(JankSeverity.SEVERE_JANK_PERCENT))
    }

    @Test
    fun `the diagnosis uses the window's budget`() {
        val diagnosis = diagnose(metrics = metrics(jankPercent = 30f, frameBudgetMs = 8f))

        assertEquals(8f, diagnosis.frameBudgetMs, TOLERANCE)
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
        frameBudgetMs: Float = 16.7f,
    ): PerformanceMetrics {
        val busiestStage = MetricValue.of(averageMs = busiestStageMs)
        val unknownDelay = MetricValue.of(averageMs = unknownDelayMs)
        return PerformanceMetrics.of(
            phases = when (bottleneckStage) {
                PipelineStage.CPU -> FramePhases.of(unknownDelay = unknownDelay, draw = busiestStage)
                PipelineStage.RENDER -> FramePhases.of(unknownDelay = unknownDelay, sync = busiestStage)
                PipelineStage.GPU -> FramePhases.of(unknownDelay = unknownDelay, gpu = busiestStage)
            },
            window = FrameWindowStats.of(jankPercent = jankPercent, frameBudgetMs = frameBudgetMs),
            display = DisplayInfo.of(refreshRateHz = 60f),
        )
    }

    private companion object {
        const val TOLERANCE = 0.0001f
    }
}
