// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import com.timkrest.framehud.Baseline
import com.timkrest.framehud.BaselineComparison
import com.timkrest.framehud.BaselineEntry
import com.timkrest.framehud.BaselineEnvironment
import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.ConfidenceIssue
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
    fun `a run that matches its baseline passes`() {
        val verdict = BaselineThresholds().verdict(TAG, comparisonOf(baseline = 10f, current = 10f), session())

        assertIs<GateVerdict.Pass>(verdict)
    }

    @Test
    fun `growth over the limit fails and shows both values`() {
        val verdict = BaselineThresholds().verdict(TAG, comparisonOf(baseline = 10f, current = 12f), session())

        val failed = assertIs<GateVerdict.Fail>(verdict)
        assertContains(failed.message, "p95 10.0 ms → 12.0 ms (+20%) from 4 baseline run(s)")
    }

    @Test
    fun `growth under the limit passes`() {
        val verdict = BaselineThresholds().verdict(TAG, comparisonOf(baseline = 10f, current = 10.9f), session())

        assertIs<GateVerdict.Pass>(verdict)
    }

    @Test
    fun `a change under half a millisecond is noise`() {
        val verdict = BaselineThresholds().verdict(TAG, comparisonOf(baseline = 0.4f, current = 0.8f), session())

        assertIs<GateVerdict.Pass>(verdict)
    }

    @Test
    fun `growth from zero fails`() {
        val verdict = BaselineThresholds().verdict(TAG, comparisonOf(baseline = 0f, current = 4f), session())

        assertIs<GateVerdict.Fail>(verdict)
    }

    @Test
    fun `a failure names the phase that grew most`() {
        val comparison = comparisonOf(
            baseline = 10f,
            current = 14f,
            baselinePhases = PhaseAverages.of(layoutMs = 4f, drawMs = 2f),
            currentPhases = PhaseAverages.of(layoutMs = 7f, drawMs = 3f),
        )

        val failed = assertIs<GateVerdict.Fail>(BaselineThresholds().verdict(TAG, comparison, session()))
        assertContains(failed.message, "Layout grew the most, 4.0 → 7.0 ms")
    }

    @Test
    fun `a tainted regression is inconclusive`() {
        val tainted = session(issues = listOf(ConfidenceIssue.ThermalThrottling.of(ThermalLevel.SEVERE)))

        val verdict = BaselineThresholds().verdict(TAG, comparisonOf(baseline = 10f, current = 12f), tainted)

        val inconclusive = assertIs<GateVerdict.Inconclusive>(verdict)
        assertContains(inconclusive.message, "thermal throttling")
    }

    @Test
    fun `a clean regression fails in every mode`() {
        val issues = listOf(ConfidenceIssue.RefreshRateChanged.of(setOf(60, 120)))
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.P95_MS))
        val comparison = comparisonOf(baseline = 10f, current = 12f, currentIssues = issues)

        val verdict = assertIs<GateVerdict.Fail>(thresholds.verdict(TAG, comparison, session(issues)))

        OnInconclusive.entries.forEach { mode ->
            assertFailsWith<AssertionError> { verdict.throwOrWarn(mode) { error("should not warn") } }
        }
    }

    @Test
    fun `a baseline from another device is inconclusive`() {
        val comparison = BaselineComparison.OtherEnvironment.of(recorded = ENVIRONMENT, current = OTHER_ENVIRONMENT)

        val verdict = BaselineThresholds().verdict(TAG, comparison, session())

        assertContains(assertIs<GateVerdict.Inconclusive>(verdict).message, "Google Pixel 8, API 34")
    }

    @Test
    fun `a baseline without a session is inconclusive`() {
        val verdict = BaselineThresholds().verdict(TAG, BaselineComparison.Compared.of(emptyList()), session())

        assertContains(assertIs<GateVerdict.Inconclusive>(verdict).message, "no session")
    }

    @Test
    fun `a metric that was not compared is inconclusive`() {
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.P95_MS, BaselineMetric.JANK_PERCENT))
        val comparison = comparisonOf(baseline = 10f, current = 10f, currentBudgetMs = 8f)

        val verdict = thresholds.verdict(TAG, comparison, session())

        assertContains(
            assertIs<GateVerdict.Inconclusive>(verdict).message,
            "jank was judged under another frame budget",
        )
    }

    @Test
    fun `a tainted metric is inconclusive even when the rest pass`() {
        val issues = listOf(ConfidenceIssue.RefreshRateChanged.of(setOf(60, 120)))
        val thresholds =
            BaselineThresholds(metrics = setOf(BaselineMetric.P95_MS, BaselineMetric.LOST_TIME_MS_PER_FRAME))
        val comparison = comparisonOf(baseline = 10f, current = 10f, currentIssues = issues)

        val verdict = thresholds.verdict(TAG, comparison, session(issues))

        assertContains(
            assertIs<GateVerdict.Inconclusive>(verdict).message,
            "refresh rate changed across 60, 120 Hz",
        )
    }

    @Test
    fun `only the chosen metrics are checked`() {
        val thresholds = BaselineThresholds(metrics = setOf(BaselineMetric.JANK_PERCENT))

        assertIs<GateVerdict.Pass>(thresholds.verdict(TAG, comparisonOf(baseline = 10f, current = 20f), session()))
    }

    @Test
    fun `with nothing to compare the message names each metric`() {
        val thresholds =
            BaselineThresholds(metrics = setOf(BaselineMetric.JANK_PERCENT, BaselineMetric.LOST_TIME_MS_PER_FRAME))
        val comparison = comparisonOf(baseline = 10f, current = 10f, currentBudgetMs = 8f)

        val message = assertIs<GateVerdict.Inconclusive>(thresholds.verdict(TAG, comparison, session())).message

        assertContains(message, "jank was judged under another frame budget")
        assertContains(message, "lost time was judged under another frame budget")
    }

    @Test
    fun `an invalid growth limit is rejected`() {
        assertFailsWith<IllegalArgumentException> { BaselineThresholds(maxRelativeIncreasePercent = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { BaselineThresholds(maxRelativeIncreasePercent = -1f) }
        assertFailsWith<IllegalArgumentException> { BaselineThresholds(metrics = emptySet()) }
    }

    private fun comparisonOf(
        baseline: Float,
        current: Float,
        baselinePhases: PhaseAverages = PhaseAverages.EMPTY,
        currentPhases: PhaseAverages = PhaseAverages.EMPTY,
        currentBudgetMs: Float = BUDGET_MS,
        currentIssues: List<ConfidenceIssue> = emptyList(),
    ): BaselineComparison {
        val recorded = Baseline(
            environment = ENVIRONMENT,
            entries = mapOf(
                IntervalId.Session to BaselineEntry.of(
                    stats = statsOf(p95FrameMs = baseline, phases = baselinePhases),
                    frameBudgetMs = BUDGET_MS,
                    runs = 4,
                ),
            ),
        )
        return recorded.compare(
            ENVIRONMENT,
            listOf(
                IntervalReport.of(
                    id = IntervalId.Session,
                    stats = statsOf(p95FrameMs = current, phases = currentPhases, issues = currentIssues),
                    frameBudgetMs = currentBudgetMs,
                ),
            ),
        )
    }

    private fun statsOf(p95FrameMs: Float, phases: PhaseAverages, issues: List<ConfidenceIssue> = emptyList()) =
        IntervalStats.of(
            frames = 500,
            p95FrameMs = p95FrameMs,
            phases = phases,
            confidence = MeasurementConfidence.of(issues),
        )

    private fun session(issues: List<ConfidenceIssue> = emptyList()) =
        IntervalStats.of(frames = 500, confidence = MeasurementConfidence.of(issues))

    private companion object {
        const val TAG = "sample test"

        const val BUDGET_MS = 16.7f

        val ENVIRONMENT = BaselineEnvironment(
            manufacturer = "Google",
            model = "Pixel 8",
            apiLevel = 34,
        )

        val OTHER_ENVIRONMENT = ENVIRONMENT.copy(model = "Pixel 5")
    }
}
