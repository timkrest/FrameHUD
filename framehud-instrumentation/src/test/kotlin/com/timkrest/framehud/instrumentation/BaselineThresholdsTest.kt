// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import com.timkrest.framehud.Baseline
import com.timkrest.framehud.BaselineComparison
import com.timkrest.framehud.BaselineEntry
import com.timkrest.framehud.BaselineEnvironment
import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.BaselineValues
import com.timkrest.framehud.BudgetClass
import com.timkrest.framehud.ConfidenceIssue
import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MeasurementConfidence
import com.timkrest.framehud.PhaseAverages
import com.timkrest.framehud.ThermalLevel
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class BaselineThresholdsTest {

    @Test
    fun `a run at the median passes`() {
        assertIs<GateVerdict.Pass>(P95_ONLY.verdictOf(steadyP95(10f), run(p95FrameMs = 10f)))
    }

    @Test
    fun `growth over the limit fails and names the median, the run, the change and the noise`() {
        val baseline = p95Of(9.8f, 9.8f, 9.9f, 9.9f, 10f, 10.1f, 10.1f, 10.2f, 10.2f)

        val failed = assertIs<GateVerdict.Fail>(P95_ONLY.verdictOf(baseline, run(p95FrameMs = 12f)))

        assertContains(
            failed.message,
            "p95 12.0 ms against a median of 10.0 ms, +2.0 ms (+20%), noise 0.1 ms over 9 baseline run(s)",
        )
    }

    @Test
    fun `growth under the limit passes`() {
        assertIs<GateVerdict.Pass>(P95_ONLY.verdictOf(steadyP95(10f), run(p95FrameMs = 10.9f)))
    }

    @Test
    fun `growth the runs already show between themselves passes`() {
        val noisy = p95Of(8f, 8f, 9f, 9f, 10f, 11f, 11f, 12f, 12f)

        assertIs<GateVerdict.Pass>(P95_ONLY.verdictOf(noisy, run(p95FrameMs = 15f)))
        assertIs<GateVerdict.Fail>(P95_ONLY.verdictOf(noisy, run(p95FrameMs = 15.5f)))
    }

    @Test
    fun `a change under half a millisecond passes whatever its share`() {
        assertIs<GateVerdict.Pass>(P95_ONLY.verdictOf(steadyP95(0.4f), run(p95FrameMs = 0.8f)))
    }

    @Test
    fun `three frozen frames in 600 fail a baseline without any`() {
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.FROZEN_PERCENT))
        val baseline = BaselineEntry(metrics = mapOf(BaselineMetric.FROZEN_PERCENT to steady(0f)))

        assertIs<GateVerdict.Fail>(thresholds.verdictOf(baseline, run(frames = 600, frozenFrames = 3)))
        assertIs<GateVerdict.Pass>(thresholds.verdictOf(baseline, run(frames = 600, frozenFrames = 0)))
    }

    @Test
    fun `a metric with too few baseline runs only warns, however much it grew`() {
        val verdict = P95_ONLY.verdictOf(p95Of(10f, 10f), run(p95FrameMs = 90f))

        assertContains(assertIs<GateVerdict.NothingToCompare>(verdict).message, "p95 has 2 of 8 baseline runs")
    }

    @Test
    fun `too few runs also only warn when this run is tainted`() {
        val verdict = P95_ONLY.verdictOf(p95Of(10f, 10f), run(p95FrameMs = 90f, issues = THROTTLED))

        assertIs<GateVerdict.NothingToCompare>(verdict)
    }

    @Test
    fun `a metric with enough runs is judged next to one without`() {
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.P95_MS, BaselineMetric.P99_MS))
        val baseline = BaselineEntry(
            metrics = mapOf(BaselineMetric.P95_MS to steady(10f), BaselineMetric.P99_MS to BaselineValues(20f)),
        )

        val failed = assertIs<GateVerdict.Fail>(thresholds.verdictOf(baseline, run(p95FrameMs = 20f)))
        assertContains(failed.message, "not judged: p99 has 1 of 8 baseline runs")
        assertIs<GateVerdict.NothingToCompare>(thresholds.verdictOf(baseline, run(p95FrameMs = 10f)))
    }

    @Test
    fun `the caller chooses how many runs are enough`() {
        val thresholds = P95_ONLY.copy(minBaselineRuns = 1)

        assertIs<GateVerdict.Fail>(thresholds.verdictOf(p95Of(10f), run(p95FrameMs = 20f)))
    }

    @Test
    fun `jank recorded only under another budget warns`() {
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.JANK_PERCENT))
        val baseline = jankUnder(BudgetClass.SharedBudget(17))

        val verdict = thresholds.verdictOf(baseline, run(jankPercent = 50f, budgetMs = 8.3f))

        assertContains(
            assertIs<GateVerdict.NothingToCompare>(verdict).message,
            "jank has 0 of 8 baseline runs under this frame budget",
        )
    }

    @Test
    fun `jank is judged where every frame has its own deadline`() {
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.JANK_PERCENT))

        val verdict = thresholds.verdictOf(jankUnder(BudgetClass.OwnDeadlines), run(jankPercent = 9f, budgetMs = null))

        assertIs<GateVerdict.Fail>(verdict)
    }

    @Test
    fun `a failure names the phase that grew most`() {
        val baseline = steadyP95(10f).copy(phases = mapOf(FramePhase.LAYOUT to steady(4f), FramePhase.DRAW to steady(2f)))

        val verdict = P95_ONLY.verdictOf(baseline, run(p95FrameMs = 14f, phases = PhaseAverages.of(layoutMs = 7f, drawMs = 3f)))

        assertContains(assertIs<GateVerdict.Fail>(verdict).message, "Layout grew the most, 4.0 → 7.0 ms")
    }

    @Test
    fun `a tainted metric is inconclusive`() {
        val verdict = P95_ONLY.verdictOf(steadyP95(10f), run(p95FrameMs = 12f, issues = THROTTLED))

        assertContains(assertIs<GateVerdict.Inconclusive>(verdict).message, "thermal throttling")
    }

    @Test
    fun `a tainted metric is inconclusive even when the rest pass`() {
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.P95_MS, BaselineMetric.P99_MS))
        val baseline = BaselineEntry(
            metrics = mapOf(BaselineMetric.P95_MS to steady(10f), BaselineMetric.P99_MS to steady(20f)),
        )

        val verdict = thresholds.verdictOf(baseline, run(p95FrameMs = 10f, issues = SHORT_FOR_P99))

        assertContains(assertIs<GateVerdict.Inconclusive>(verdict).message, "only 200 frame(s) collected")
    }

    @Test
    fun `a refresh rate change does not taint the comparison`() {
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.JANK_PERCENT))
        val baseline = jankUnder(BudgetClass.OwnDeadlines)

        assertIs<GateVerdict.Pass>(thresholds.verdictOf(baseline, run(jankPercent = 5f, issues = RATE_CHANGED)))
        assertIs<GateVerdict.Fail>(thresholds.verdictOf(baseline, run(jankPercent = 9f, issues = RATE_CHANGED)))
    }

    @Test
    fun `an issue elsewhere does not soften a clean regression`() {
        assertIs<GateVerdict.Fail>(P95_ONLY.verdictOf(steadyP95(10f), run(p95FrameMs = 12f, issues = SHORT_FOR_P99)))
    }

    @Test
    fun `a baseline from another device is inconclusive`() {
        val comparison = BaselineComparison.OtherEnvironment.of(recorded = ENVIRONMENT, current = OTHER_ENVIRONMENT)

        val verdict = P95_ONLY.verdict(TAG, comparison, run())

        assertContains(assertIs<GateVerdict.Inconclusive>(verdict).message, "Google Pixel 8, API 34")
    }

    @Test
    fun `an interval new to the baseline has nothing to compare`() {
        val verdict = P95_ONLY.verdictOf(steadyP95(10f), run(id = SCROLL, p95FrameMs = 90f))

        assertContains(assertIs<GateVerdict.NothingToCompare>(verdict).message, "mark scroll")
    }

    @Test
    fun `the baseline judges the interval it is given`() {
        val baseline = Baseline(ENVIRONMENT, mapOf(IntervalId.Session to steadyP95(30f), SCROLL to steadyP95(10f)))
        val session = run(p95FrameMs = 20f)
        val scroll = run(id = SCROLL, p95FrameMs = 20f)
        val comparison = baseline.compare(ENVIRONMENT, listOf(session, scroll))

        assertIs<GateVerdict.Pass>(P95_ONLY.verdict(TAG, comparison, session))
        assertIs<GateVerdict.Fail>(P95_ONLY.verdict(TAG, comparison, scroll))
    }

    @Test
    fun `an interval that was never measured fails with the names that were`() {
        val measured = listOf(run(), run(id = IntervalId.Screen("cart")))

        val failure = assertFailsWith<AssertionError> { measured.judged(SCROLL, TAG) }

        assertContains(failure.message.orEmpty(), "mark scroll was never measured, this run has session, screen cart")
    }

    @Test
    fun `an interval without frames fails`() {
        assertFailsWith<AssertionError> { listOf(run(), run(id = SCROLL, frames = 0)).judged(SCROLL, TAG) }
    }

    @Test
    fun `an invalid limit is rejected`() {
        assertFailsWith<IllegalArgumentException> { BaselineThresholds(maxRelativeIncreasePercent = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { BaselineThresholds(maxRelativeIncreasePercent = -1f) }
        assertFailsWith<IllegalArgumentException> { BaselineThresholds(minBaselineRuns = 0) }
        assertFailsWith<IllegalArgumentException> { BaselineThresholds(minBaselineRuns = 11) }
        assertFailsWith<IllegalArgumentException> { BaselineThresholds(metrics = emptySet()) }
    }

    private fun BaselineThresholds.verdictOf(baseline: BaselineEntry, run: IntervalReport): GateVerdict = verdict(
        tag = TAG,
        comparison = Baseline(ENVIRONMENT, mapOf(IntervalId.Session to baseline)).compare(ENVIRONMENT, listOf(run)),
        report = run,
    )

    private fun steady(value: Float) = BaselineValues(List(BaselineThresholds().minBaselineRuns) { value })

    private fun steadyP95(p95FrameMs: Float) = BaselineEntry(metrics = mapOf(BaselineMetric.P95_MS to steady(p95FrameMs)))

    private fun p95Of(vararg p95FrameMs: Float) =
        BaselineEntry(metrics = mapOf(BaselineMetric.P95_MS to BaselineValues(p95FrameMs.toList())))

    private fun jankUnder(budget: BudgetClass) =
        BaselineEntry(budgetMetrics = mapOf(budget to mapOf(BaselineMetric.JANK_PERCENT to steady(5f))))

    private fun run(
        id: IntervalId = IntervalId.Session,
        frames: Int = 500,
        p95FrameMs: Float = 0f,
        jankPercent: Float = 0f,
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
            frozenFrames = frozenFrames,
            phases = phases,
            confidence = MeasurementConfidence.of(issues),
        ),
        frameBudgetMs = budgetMs,
    )

    private companion object {
        const val TAG = "sample test"

        val SCROLL = IntervalId.Mark("scroll")

        val P95_ONLY = BaselineThresholds(metrics = setOf(BaselineMetric.P95_MS))

        val THROTTLED = listOf(ConfidenceIssue.ThermalThrottling.of(ThermalLevel.SEVERE))

        val SHORT_FOR_P99 = listOf(ConfidenceIssue.ShortSample.of(200))

        val RATE_CHANGED = listOf(ConfidenceIssue.RefreshRateChanged.of(setOf(60, 120)))

        val ENVIRONMENT = BaselineEnvironment(manufacturer = "Google", model = "Pixel 8", apiLevel = 34)

        val OTHER_ENVIRONMENT = ENVIRONMENT.copy(model = "Pixel 5")
    }
}
