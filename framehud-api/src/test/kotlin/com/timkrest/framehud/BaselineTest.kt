// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BaselineTest {

    @Test
    fun `a baseline value is the median, so one bad run does not move it`() {
        assertEquals(11f, BaselineValues(10f, 90f, 11f).median)
        assertEquals(10.5f, BaselineValues(10f, 11f).median)
    }

    @Test
    fun `noise is the scaled median distance from the median`() {
        assertEquals(1.4826f, BaselineValues(10f, 11f, 12f, 13f, 90f).noise)
        assertEquals(0f, BaselineValues(10f).noise)
    }

    @Test
    fun `values outside what a run can measure are rejected`() {
        assertFailsWith<IllegalArgumentException> { BaselineValues(emptyList()) }
        assertFailsWith<IllegalArgumentException> { BaselineValues(List(11) { 1f }) }
        assertFailsWith<IllegalArgumentException> { BaselineValues(-1f) }
        assertFailsWith<IllegalArgumentException> { BaselineValues(Float.NaN) }
    }

    @Test
    fun `the eleventh run pushes the oldest out`() {
        val baseline = recorded(List(11) { run -> sessionOf(p95FrameMs = run.toFloat()) })

        assertEquals(List(10) { it + 1f }, baseline.session(BaselineMetric.P95_MS)?.oldestFirst)
    }

    @Test
    fun `lost time and frozen frames are counted per frame`() {
        val baseline = recorded(sessionOf(frames = 200, lostTimeMs = 50f, frozenFrames = 2))

        assertEquals(0.25f, baseline.session(BaselineMetric.LOST_TIME_MS_PER_FRAME)?.median)
        assertEquals(1f, baseline.session(BaselineMetric.FROZEN_PERCENT)?.median)
    }

    @Test
    fun `runs with a low battery leave a good baseline as it was`() {
        val good = recorded(List(3) { sessionOf(p95FrameMs = 10f, jankPercent = 5f, phases = PhaseAverages.of(layoutMs = 4f)) })

        val after = List(12) { sessionOf(p95FrameMs = 40f, jankPercent = 50f, budgetMs = 8.3f, issues = LOW_BATTERY) }
            .fold(good) { baseline, run -> baseline.updatedWith(ENVIRONMENT, listOf(run)) }

        assertEquals(good, after)
    }

    @Test
    fun `an issue keeps out only the figures it taints`() {
        val baseline = recorded(
            sessionOf(
                p95FrameMs = 10f,
                phases = PhaseAverages.of(layoutMs = 4f, swapBuffersMs = 30f, gpuMs = 20f),
                issues = listOf(ConfidenceIssue.Emulator),
            ),
        )

        val entry = baseline.entries.getValue(IntervalId.Session)
        assertEquals(10f, entry.metrics[BaselineMetric.P95_MS]?.median)
        assertEquals(4f, entry.phases[FramePhase.LAYOUT]?.median)
        assertNull(entry.phases[FramePhase.SWAP_BUFFERS])
        assertNull(entry.phases[FramePhase.GPU])
    }

    @Test
    fun `an interval nothing measured cleanly does not enter the baseline`() {
        assertEquals(emptyMap(), recorded(sessionOf(p95FrameMs = 10f, issues = LOW_BATTERY)).entries)
    }

    @Test
    fun `a metric never measured cleanly is absent, not zero`() {
        val baseline = recorded(sessionOf(p95FrameMs = 40f, issues = listOf(ConfidenceIssue.ShortSample.of(30))))

        assertNull(baseline.session(BaselineMetric.P95_MS))
        val interval = baseline.comparedWith(sessionOf(p95FrameMs = 10f))
        assertNull(interval.delta(BaselineMetric.P95_MS))
        assertEquals(ComparisonGap.BASELINE_HAS_NONE, interval.gapOf(BaselineMetric.P95_MS))
    }

    @Test
    fun `jank keeps a history per frame budget`() {
        val baseline = recorded(
            sessionOf(jankPercent = 2f, budgetMs = 16.7f),
            sessionOf(jankPercent = 9f, budgetMs = 8.3f),
            sessionOf(jankPercent = 9f, budgetMs = 8.3f),
            sessionOf(jankPercent = 9f, budgetMs = 8.3f),
            sessionOf(jankPercent = 4f, budgetMs = 16.6f),
        )

        val at60Hz = baseline.comparedWith(sessionOf(jankPercent = 5f, budgetMs = 16.67f))
        assertEquals(3f, at60Hz.delta(BaselineMetric.JANK_PERCENT)?.baselineMedian)
        assertEquals(2, at60Hz.delta(BaselineMetric.JANK_PERCENT)?.baselineRuns)
        val at120Hz = baseline.comparedWith(sessionOf(jankPercent = 9f, budgetMs = 8.3f))
        assertEquals(3, at120Hz.delta(BaselineMetric.JANK_PERCENT)?.baselineRuns)
        assertEquals(5, at120Hz.delta(BaselineMetric.P95_MS)?.baselineRuns)
    }

    @Test
    fun `jank under a budget the baseline has not seen is not compared`() {
        val interval = recorded(sessionOf(jankPercent = 2f, budgetMs = 16.7f))
            .comparedWith(sessionOf(jankPercent = 2f, budgetMs = null))

        assertEquals(ComparisonGap.OTHER_FRAME_BUDGET, interval.gapOf(BaselineMetric.JANK_PERCENT))
        assertEquals(ComparisonGap.OTHER_FRAME_BUDGET, interval.gapOf(BaselineMetric.LOST_TIME_MS_PER_FRAME))
    }

    @Test
    fun `runs where every frame had its own deadline compare with each other`() {
        val interval = recorded(List(3) { sessionOf(jankPercent = 6f, lostTimeMs = 20f, budgetMs = null) })
            .comparedWith(sessionOf(jankPercent = 8f, lostTimeMs = 50f, budgetMs = null))

        assertEquals(2f, interval.delta(BaselineMetric.JANK_PERCENT)?.change)
        assertEquals(0.3f, assertNotNull(interval.delta(BaselineMetric.LOST_TIME_MS_PER_FRAME)).change, TOLERANCE)
    }

    @Test
    fun `an entry holds jank only under a budget`() {
        val values = BaselineValues(1f)

        assertFailsWith<IllegalArgumentException> { BaselineEntry(metrics = mapOf(BaselineMetric.JANK_PERCENT to values)) }
        assertFailsWith<IllegalArgumentException> {
            BaselineEntry(budgetMetrics = mapOf(BudgetClass.OwnDeadlines to mapOf(BaselineMetric.P95_MS to values)))
        }
    }

    @Test
    fun `another environment starts a new baseline`() {
        val updated = recorded(sessionOf(p95FrameMs = 10f)).updatedWith(OTHER_ENVIRONMENT, listOf(sessionOf(p95FrameMs = 20f)))

        assertEquals(listOf(20f), updated.session(BaselineMetric.P95_MS)?.oldestFirst)
        assertEquals(OTHER_ENVIRONMENT, updated.environment)
    }

    @Test
    fun `a run too short for its median does not enter the baseline`() {
        val glimpse = sessionOf(frames = 3, frozenFrames = 1, issues = listOf(ConfidenceIssue.ShortSample.of(3)))

        assertEquals(emptyMap(), recorded(glimpse).entries)
    }

    @Test
    fun `an interval missing from the run keeps its baseline`() {
        val scroll = IntervalId.Mark("scroll")
        val baseline = recorded(sessionOf(id = scroll, p95FrameMs = 10f))

        val updated = baseline.updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 20f)))

        assertEquals(baseline.entries[scroll], updated.entries[scroll])
    }

    @Test
    fun `another environment is not compared`() {
        val comparison = recorded(sessionOf(p95FrameMs = 10f)).compare(OTHER_ENVIRONMENT, listOf(sessionOf(p95FrameMs = 20f)))

        val other = assertIs<BaselineComparison.OtherEnvironment>(comparison)
        assertEquals(ENVIRONMENT, other.recorded)
        assertEquals(OTHER_ENVIRONMENT, other.current)
    }

    @Test
    fun `an interval with no frames is neither saved nor compared`() {
        val empty = sessionOf(frames = 0)

        assertEquals(emptyMap(), recorded(empty).entries)
        val comparison = recorded(sessionOf(p95FrameMs = 10f)).compare(ENVIRONMENT, listOf(empty))
        assertEquals(emptyList(), assertIs<BaselineComparison.Compared>(comparison).intervals)
    }

    @Test
    fun `a tainted metric is not compared but still tells how many runs it has`() {
        val interval = recorded(List(3) { sessionOf(p95FrameMs = 10f) })
            .comparedWith(sessionOf(p95FrameMs = 30f, issues = LOW_BATTERY))

        val left = interval.uncompared.single { it.metric == BaselineMetric.P95_MS }
        assertEquals(ComparisonGap.RUN_UNTRUSTED, left.gap)
        assertEquals(3, left.baselineRuns)
    }

    @Test
    fun `a delta names the metric, the median, the change, the noise and the runs`() {
        val interval = recorded(List(3) { run -> sessionOf(p95FrameMs = 9f + run) }).comparedWith(sessionOf(p95FrameMs = 12f))

        assertEquals(
            "p95 12.0 ms against a median of 10.0 ms, +2.0 ms (+20%), noise 1.5 ms over 3 baseline run(s)",
            interval.delta(BaselineMetric.P95_MS)?.summary,
        )
    }

    @Test
    fun `growth from zero has no percentage but still names the change`() {
        val delta = assertNotNull(
            recorded(sessionOf(frozenFrames = 0)).comparedWith(sessionOf(frozenFrames = 1)).delta(BaselineMetric.FROZEN_PERCENT),
        )

        assertNull(delta.changePercent)
        assertContains(delta.summary, "+1.0%, noise")
    }

    @Test
    fun `phases compare with their median, the most grown first`() {
        val interval = recorded(
            sessionOf(phases = PhaseAverages.of(layoutMs = 4f, drawMs = 2f, inputMs = 1f)),
            sessionOf(phases = PhaseAverages.of(layoutMs = 90f, drawMs = 2f, inputMs = 1f)),
            sessionOf(phases = PhaseAverages.of(layoutMs = 4f, drawMs = 2f, inputMs = 1f)),
        ).comparedWith(sessionOf(phases = PhaseAverages.of(layoutMs = 7f, drawMs = 3f, inputMs = 1f)))

        assertEquals(listOf(FramePhase.LAYOUT, FramePhase.DRAW), interval.grownPhases.map { it.phase })
        assertEquals(3f, interval.grownPhases.first().changeMs)
    }

    @Test
    fun `a phase that grew within its noise is not named`() {
        val interval = recorded(List(3) { run -> sessionOf(phases = PhaseAverages.of(layoutMs = 4f + run)) })
            .comparedWith(sessionOf(phases = PhaseAverages.of(layoutMs = 6f)))

        assertEquals(1f, interval.phases.single { it.phase == FramePhase.LAYOUT }.changeMs)
        assertEquals(emptyList(), interval.grownPhases)
    }

    @Test
    fun `a phase counts only the runs that reported it`() {
        val baseline = recorded(
            sessionOf(phases = PhaseAverages.of(gpuMs = 10f)),
            sessionOf(phases = PhaseAverages.of(gpuMs = null)),
            sessionOf(phases = PhaseAverages.of(gpuMs = 20f)),
        )

        assertEquals(listOf(10f, 20f), baseline.entries.getValue(IntervalId.Session).phases[FramePhase.GPU]?.oldestFirst)
    }

    private fun recorded(vararg runs: IntervalReport): Baseline = recorded(runs.toList())

    private fun recorded(runs: List<IntervalReport>): Baseline =
        runs.fold(Baseline(ENVIRONMENT, emptyMap())) { baseline, run -> baseline.updatedWith(ENVIRONMENT, listOf(run)) }

    private fun Baseline.session(metric: BaselineMetric): BaselineValues? =
        entries.getValue(IntervalId.Session)[metric, BudgetClass.OwnDeadlines]

    private fun IntervalComparison.gapOf(metric: BaselineMetric): ComparisonGap = uncompared.single { it.metric == metric }.gap

    private fun Baseline.comparedWith(run: IntervalReport): IntervalComparison =
        assertNotNull(assertIs<BaselineComparison.Compared>(compare(ENVIRONMENT, listOf(run))).interval(run.id))

    private fun sessionOf(
        id: IntervalId = IntervalId.Session,
        frames: Int = 100,
        p95FrameMs: Float = 0f,
        jankPercent: Float = 0f,
        lostTimeMs: Float = 0f,
        frozenFrames: Int = 0,
        phases: PhaseAverages = PhaseAverages.EMPTY,
        budgetMs: Float? = null,
        issues: List<ConfidenceIssue> = emptyList(),
    ) = IntervalReport.of(
        id = id,
        stats = IntervalStats.of(
            frames = frames,
            p95FrameMs = p95FrameMs,
            jankPercent = jankPercent,
            lostTimeMs = lostTimeMs,
            frozenFrames = frozenFrames,
            phases = phases,
            confidence = MeasurementConfidence.of(issues),
        ),
        frameBudgetMs = budgetMs,
    )

    private companion object {
        const val TOLERANCE = 0.001f

        val ENVIRONMENT = BaselineEnvironment(manufacturer = "Google", model = "Pixel 8", apiLevel = 34)

        val OTHER_ENVIRONMENT = ENVIRONMENT.copy(model = "Pixel 5")

        val LOW_BATTERY = listOf(ConfidenceIssue.LowBattery.of(powerSaveMode = true, levelPercent = 10))
    }
}
