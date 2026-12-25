// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BaselineTest {

    @Test
    fun `lost time and frozen frames are counted per frame`() {
        val entry = BaselineEntry.of(
            IntervalStats.of(frames = 200, lostTimeMs = 50f, frozenFrames = 2),
        )

        assertEquals(0.25f, entry.lostTimeMsPerFrame)
        assertEquals(1f, entry.frozenPercent)
    }

    @Test
    fun `an interval with no frames reports zero`() {
        val entry = BaselineEntry.of(IntervalStats.of(lostTimeMs = 4f, frozenFrames = 1))

        assertEquals(0f, entry.lostTimeMsPerFrame)
        assertEquals(0f, entry.frozenPercent)
    }

    @Test
    fun `the second run counts for half`() {
        val baseline = baselineOf(p95FrameMs = 10f)

        val updated = baseline.updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 20f)))

        val session = updated.entries.getValue(IntervalId.Session)
        assertEquals(15f, session.p95FrameMs)
        assertEquals(2, session.runs)
    }

    @Test
    fun `an old baseline still moves with new runs`() {
        val baseline = baselineOf(p95FrameMs = 10f, runs = 50)

        val updated = baseline.updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 20f)))

        assertEquals(11f, updated.entries.getValue(IntervalId.Session).p95FrameMs)
    }

    @Test
    fun `another environment starts a new baseline`() {
        val baseline = baselineOf(p95FrameMs = 10f, runs = 4)

        val updated = baseline.updatedWith(OTHER_ENVIRONMENT, listOf(sessionOf(p95FrameMs = 20f)))

        val session = updated.entries.getValue(IntervalId.Session)
        assertEquals(20f, session.p95FrameMs)
        assertEquals(1, session.runs)
        assertEquals(OTHER_ENVIRONMENT, updated.environment)
    }

    @Test
    fun `an interval missing from the run keeps its baseline`() {
        val baseline = Baseline(
            environment = ENVIRONMENT,
            entries = mapOf(IntervalId.Screen("Checkout") to BaselineEntry.of(statsOf(p95FrameMs = 30f))),
        )

        val updated = baseline.updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 10f)))

        assertEquals(30f, updated.entries.getValue(IntervalId.Screen("Checkout")).p95FrameMs)
        assertEquals(10f, updated.entries.getValue(IntervalId.Session).p95FrameMs)
    }

    @Test
    fun `a baseline from another device is not compared`() {
        val comparison = baselineOf(p95FrameMs = 10f).compare(OTHER_ENVIRONMENT, listOf(sessionOf(p95FrameMs = 20f)))

        val other = assertIs<BaselineComparison.OtherEnvironment>(comparison)
        assertEquals(ENVIRONMENT, other.recorded)
        assertEquals(OTHER_ENVIRONMENT, other.current)
    }

    @Test
    fun `an interval without a baseline entry is left out`() {
        val comparison = baselineOf(p95FrameMs = 10f).compare(
            ENVIRONMENT,
            listOf(IntervalReport.of(IntervalId.Mark("scroll"), statsOf(p95FrameMs = 20f))),
        )

        assertEquals(emptyList(), assertIs<BaselineComparison.Compared>(comparison).intervals)
    }

    @Test
    fun `a delta is the change from the baseline`() {
        val comparison = baselineOf(p95FrameMs = 10f).compare(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 12f)))

        val delta = assertIs<BaselineComparison.Compared>(comparison)
            .interval(IntervalId.Session)
            ?.delta(BaselineMetric.P95_MS)
        assertEquals(2f, delta?.change)
        assertEquals(20f, delta?.changePercent)
    }

    @Test
    fun `a zero baseline gives no percentage`() {
        val comparison = baselineOf(p95FrameMs = 0f).compare(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 5f)))

        val delta = assertIs<BaselineComparison.Compared>(comparison)
            .interval(IntervalId.Session)
            ?.delta(BaselineMetric.P95_MS)
        assertEquals(5f, delta?.change)
        assertNull(delta?.changePercent)
    }

    @Test
    fun `phases are sorted by growth`() {
        val baseline = Baseline(
            environment = ENVIRONMENT,
            entries = mapOf(
                IntervalId.Session to BaselineEntry.of(
                    statsOf(phases = PhaseAverages.of(layoutMs = 4f, drawMs = 2f, inputMs = 1f)),
                ),
            ),
        )

        val comparison = baseline.compare(
            ENVIRONMENT,
            listOf(IntervalReport.of(IntervalId.Session, statsOf(phases = PhaseAverages.of(layoutMs = 7f, drawMs = 3f, inputMs = 1f)))),
        )

        val grown = assertIs<BaselineComparison.Compared>(comparison).interval(IntervalId.Session)?.grownPhases
        assertEquals(listOf(FramePhase.LAYOUT, FramePhase.DRAW), grown?.map { it.phase })
        assertEquals(3f, grown?.first()?.changeMs)
    }

    @Test
    fun `an unchanged run has no grown phases`() {
        val comparison = baselineOf(p95FrameMs = 10f).compare(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 10f)))

        val interval = assertIs<BaselineComparison.Compared>(comparison).interval(IntervalId.Session)
        assertTrue(interval?.grownPhases.orEmpty().isEmpty())
    }

    @Test
    fun `a delta summary names the metric, both figures and the change`() {
        val delta = MetricDelta.of(metric = BaselineMetric.P95_MS, baseline = 10f, current = 12f, baselineRuns = 3)

        assertEquals("p95 10.0 ms → 12.0 ms (+20%) from 3 baseline run(s)", delta.summary)
    }

    @Test
    fun `an interval with no frames is neither saved nor compared`() {
        val empty = listOf(IntervalReport.of(IntervalId.Session, IntervalStats.EMPTY))

        assertEquals(emptyMap(), Baseline(ENVIRONMENT, emptyMap()).updatedWith(ENVIRONMENT, empty).entries)
        assertEquals(
            emptyList(),
            assertIs<BaselineComparison.Compared>(baselineOf(p95FrameMs = 10f).compare(ENVIRONMENT, empty)).intervals,
        )
    }

    @Test
    fun `a tainted metric is not compared`() {
        val comparison = baselineOf(p95FrameMs = 10f)
            .compare(ENVIRONMENT, listOf(taintedSessionOf(p95FrameMs = 30f)))

        val compared = assertIs<BaselineComparison.Compared>(comparison)
        assertNull(compared.interval(IntervalId.Session)?.delta(BaselineMetric.P95_MS))
    }

    @Test
    fun `a delta counts only clean runs`() {
        val baseline = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 10f)))
            .updatedWith(ENVIRONMENT, listOf(taintedSessionOf(p95FrameMs = 90f)))

        val comparison = assertIs<BaselineComparison.Compared>(
            baseline.compare(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 12f))),
        )

        assertEquals(2, baseline.entries.getValue(IntervalId.Session).runs)
        assertEquals(1, comparison.interval(IntervalId.Session)?.delta(BaselineMetric.P95_MS)?.baselineRuns)
    }

    @Test
    fun `a tainted run does not change a clean metric`() {
        val baseline = baselineOf(p95FrameMs = 10f)

        val updated = baseline.updatedWith(ENVIRONMENT, listOf(taintedSessionOf(p95FrameMs = 30f)))

        assertEquals(10f, updated.entries.getValue(IntervalId.Session).p95FrameMs)
    }

    @Test
    fun `a tainted baseline metric waits for a clean run`() {
        val seeded = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(taintedSessionOf(p95FrameMs = 30f)))

        val before = assertIs<BaselineComparison.Compared>(
            seeded.compare(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 12f))),
        )
        assertNull(before.interval(IntervalId.Session)?.delta(BaselineMetric.P95_MS))

        val cleaned = seeded.updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 10f)))
        assertEquals(10f, cleaned.entries.getValue(IntervalId.Session).p95FrameMs)

        val after = assertIs<BaselineComparison.Compared>(
            cleaned.compare(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 12f))),
        )
        assertEquals(2f, after.interval(IntervalId.Session)?.delta(BaselineMetric.P95_MS)?.change)
    }

    @Test
    fun `a tainted run does not slow the clean average down`() {
        val baseline = baselineOf(p95FrameMs = 10f)
            .updatedWith(ENVIRONMENT, listOf(taintedSessionOf(p95FrameMs = 90f)))

        val updated = baseline.updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 20f)))

        assertEquals(15f, updated.entries.getValue(IntervalId.Session).p95FrameMs)
    }

    @Test
    fun `a metric with only tainted runs is never compared`() {
        val baseline = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(taintedSessionOf(p95FrameMs = 30f)))
            .updatedWith(ENVIRONMENT, listOf(taintedSessionOf(p95FrameMs = 20f)))

        assertEquals(25f, baseline.entries.getValue(IntervalId.Session).p95FrameMs)
        val comparison = assertIs<BaselineComparison.Compared>(
            baseline.compare(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 12f))),
        )
        assertNull(comparison.interval(IntervalId.Session)?.delta(BaselineMetric.P95_MS))
    }

    @Test
    fun `another frame budget does not change or compare budget metrics`() {
        val baseline = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 17f, jankPercent = 10f, p95FrameMs = 10f)))

        val updated = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f, p95FrameMs = 20f)))

        val session = updated.entries.getValue(IntervalId.Session)
        assertEquals(10f, session.jankPercent)
        assertEquals(15f, session.p95FrameMs)
        val comparison = assertIs<BaselineComparison.Compared>(
            updated.compare(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f, p95FrameMs = 20f))),
        )
        assertNull(comparison.interval(IntervalId.Session)?.delta(BaselineMetric.JANK_PERCENT))
        assertEquals(5f, comparison.interval(IntervalId.Session)?.delta(BaselineMetric.P95_MS)?.change)
    }

    @Test
    fun `three runs under a new budget restart budget metrics`() {
        var baseline = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 17f, jankPercent = 10f)))

        repeat(3) {
            baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))
        }

        val session = baseline.entries.getValue(IntervalId.Session)
        assertEquals(30f, session.jankPercent)
        assertEquals(8f, session.frameBudgetMs)
        val comparison = assertIs<BaselineComparison.Compared>(
            baseline.compare(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f))),
        )
        assertEquals(0f, comparison.interval(IntervalId.Session)?.delta(BaselineMetric.JANK_PERCENT)?.change)
    }

    @Test
    fun `budgets equal to the millisecond are the same`() {
        val baseline = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 16.67f, jankPercent = 10f)))

        val comparison = assertIs<BaselineComparison.Compared>(
            baseline.compare(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 16.6f, jankPercent = 10f))),
        )
        assertEquals(0f, comparison.interval(IntervalId.Session)?.delta(BaselineMetric.JANK_PERCENT)?.change)
    }

    @Test
    fun `runs under different new budgets do not add up`() {
        var baseline = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 17f, jankPercent = 10f)))

        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))
        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 11f, jankPercent = 30f)))
        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))

        val session = baseline.entries.getValue(IntervalId.Session)
        assertEquals(17f, session.frameBudgetMs)
        assertEquals(10f, session.jankPercent)
    }

    @Test
    fun `a run under the old budget resets the count`() {
        var baseline = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 17f, jankPercent = 10f)))

        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))
        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))
        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 17f, jankPercent = 12f)))
        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))

        val session = baseline.entries.getValue(IntervalId.Session)
        assertEquals(17f, session.frameBudgetMs)
        assertEquals(11f, session.jankPercent)
    }

    @Test
    fun `a clean run replaces tainted budget metrics under any budget`() {
        val mixed = IntervalReport.of(
            id = IntervalId.Session,
            stats = IntervalStats.of(
                frames = 100,
                jankPercent = 50f,
                confidence = MeasurementConfidence.of(listOf(ConfidenceIssue.RefreshRateChanged.of(setOf(60, 120)))),
            ),
            frameBudgetMs = null,
        )
        val seeded = Baseline(ENVIRONMENT, emptyMap()).updatedWith(ENVIRONMENT, listOf(mixed))

        val cleaned = seeded.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 20f)))

        val session = cleaned.entries.getValue(IntervalId.Session)
        assertEquals(20f, session.jankPercent)
        assertEquals(8f, session.frameBudgetMs)
    }

    @Test
    fun `a run with mixed budgets does not change the count`() {
        var baseline = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 17f, jankPercent = 10f)))

        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))
        baseline = baseline.updatedWith(ENVIRONMENT, listOf(mixedSession(jankPercent = 30f)))
        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))
        assertEquals(17f, baseline.entries.getValue(IntervalId.Session).frameBudgetMs)

        baseline = baseline.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 30f)))
        val session = baseline.entries.getValue(IntervalId.Session)
        assertEquals(8f, session.frameBudgetMs)
        assertEquals(30f, session.jankPercent)
    }

    @Test
    fun `a run with mixed budgets does not set budget metrics`() {
        val seeded = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(mixedSession(jankPercent = 50f)))

        val cleaned = seeded.updatedWith(ENVIRONMENT, listOf(sessionUnderBudget(budgetMs = 8f, jankPercent = 20f)))

        val session = cleaned.entries.getValue(IntervalId.Session)
        assertEquals(20f, session.jankPercent)
        assertEquals(8f, session.frameBudgetMs)
    }

    @Test
    fun `a tainted run cannot move the baseline phases`() {
        val baseline = Baseline(
            environment = ENVIRONMENT,
            entries = mapOf(
                IntervalId.Session to BaselineEntry.of(statsOf(phases = PhaseAverages.of(layoutMs = 4f, totalMs = 12f))),
            ),
        )

        val tainted = droppedReportsSessionOf(PhaseAverages.of(layoutMs = 100f, totalMs = 300f))
        val updated = baseline.updatedWith(ENVIRONMENT, listOf(tainted))

        val phases = updated.entries.getValue(IntervalId.Session).phases
        assertEquals(4f, phases.layoutMs)
        assertEquals(12f, phases.totalMs)
    }

    @Test
    fun `a tainted phase is dropped when a clean run has no value`() {
        val seeded = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(droppedReportsSessionOf(PhaseAverages.of(gpuMs = 40f))))

        val cleaned = seeded.updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 10f)))

        assertNull(cleaned.entries.getValue(IntervalId.Session).phases.gpuMs)
    }

    @Test
    fun `tainted phases are not compared`() {
        val baseline = Baseline(
            environment = ENVIRONMENT,
            entries = mapOf(
                IntervalId.Session to BaselineEntry.of(
                    statsOf(phases = PhaseAverages.of(layoutMs = 4f, swapBuffersMs = 2f)),
                ),
            ),
        )
        val emulator = IntervalReport.of(
            IntervalId.Session,
            IntervalStats.of(
                frames = 100,
                phases = PhaseAverages.of(layoutMs = 5f, swapBuffersMs = 10f),
                confidence = MeasurementConfidence.of(listOf(ConfidenceIssue.Emulator)),
            ),
        )

        val compared = assertIs<BaselineComparison.Compared>(baseline.compare(ENVIRONMENT, listOf(emulator)))

        val grown = compared.interval(IntervalId.Session)?.grownPhases.orEmpty()
        assertEquals(listOf(FramePhase.LAYOUT), grown.map { it.phase })
    }

    @Test
    fun `tainted baseline phases wait for a clean run`() {
        val seeded = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(droppedReportsSessionOf(PhaseAverages.of(layoutMs = 100f))))

        val current = IntervalReport.of(IntervalId.Session, statsOf(phases = PhaseAverages.of(layoutMs = 7f)))
        val before = assertIs<BaselineComparison.Compared>(seeded.compare(ENVIRONMENT, listOf(current)))
        assertTrue(before.interval(IntervalId.Session)?.phases.orEmpty().isEmpty())

        val cleaned = seeded.updatedWith(ENVIRONMENT, listOf(current))
        assertEquals(7f, cleaned.entries.getValue(IntervalId.Session).phases.layoutMs)
    }

    @Test
    fun `a phase is averaged over the runs that have it`() {
        val seeded = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 10f)))
            .updatedWith(ENVIRONMENT, listOf(gpuSessionOf(gpuMs = 10f)))

        val averaged = seeded.updatedWith(ENVIRONMENT, listOf(gpuSessionOf(gpuMs = 20f)))

        assertEquals(15f, averaged.entries.getValue(IntervalId.Session).phases.gpuMs)
    }

    @Test
    fun `a tainted run does not count in a phase average`() {
        val seeded = Baseline(ENVIRONMENT, emptyMap())
            .updatedWith(ENVIRONMENT, listOf(gpuSessionOf(gpuMs = 10f)))
            .updatedWith(ENVIRONMENT, listOf(emulatorGpuSessionOf(gpuMs = 100f)))
            .updatedWith(ENVIRONMENT, listOf(sessionOf(p95FrameMs = 10f)))

        val averaged = seeded.updatedWith(ENVIRONMENT, listOf(gpuSessionOf(gpuMs = 20f)))

        assertEquals(15f, averaged.entries.getValue(IntervalId.Session).phases.gpuMs)
    }

    private fun gpuSessionOf(gpuMs: Float) =
        IntervalReport.of(IntervalId.Session, statsOf(phases = PhaseAverages.of(gpuMs = gpuMs)))

    private fun emulatorGpuSessionOf(gpuMs: Float) = IntervalReport.of(
        IntervalId.Session,
        statsOf(
            phases = PhaseAverages.of(gpuMs = gpuMs),
            confidence = MeasurementConfidence.of(listOf(ConfidenceIssue.Emulator)),
        ),
    )

    private fun mixedSession(jankPercent: Float) = IntervalReport.of(
        id = IntervalId.Session,
        stats = IntervalStats.of(frames = 100, jankPercent = jankPercent),
        frameBudgetMs = null,
    )

    private fun droppedReportsSessionOf(phases: PhaseAverages) = IntervalReport.of(
        IntervalId.Session,
        IntervalStats.of(
            frames = 100,
            phases = phases,
            confidence = MeasurementConfidence.of(listOf(ConfidenceIssue.DroppedReports.of(3))),
        ),
    )

    private fun sessionUnderBudget(budgetMs: Float, jankPercent: Float = 0f, p95FrameMs: Float = 0f) = IntervalReport.of(
        id = IntervalId.Session,
        stats = IntervalStats.of(frames = 100, jankPercent = jankPercent, p95FrameMs = p95FrameMs),
        frameBudgetMs = budgetMs,
    )

    private fun taintedSessionOf(p95FrameMs: Float) = IntervalReport.of(
        IntervalId.Session,
        IntervalStats.of(
            frames = 30,
            p95FrameMs = p95FrameMs,
            confidence = MeasurementConfidence.of(listOf(ConfidenceIssue.ShortSample.of(30))),
        ),
    )

    private fun baselineOf(p95FrameMs: Float, runs: Int = 1) = Baseline(
        environment = ENVIRONMENT,
        entries = mapOf(IntervalId.Session to BaselineEntry.of(statsOf(p95FrameMs = p95FrameMs)).copy(runs = runs)),
    )

    private fun sessionOf(p95FrameMs: Float) = IntervalReport.of(IntervalId.Session, statsOf(p95FrameMs = p95FrameMs))

    private fun statsOf(
        p95FrameMs: Float = 0f,
        phases: PhaseAverages = PhaseAverages.EMPTY,
        confidence: MeasurementConfidence = MeasurementConfidence.CLEAN,
    ) = IntervalStats.of(frames = 100, p95FrameMs = p95FrameMs, phases = phases, confidence = confidence)

    private companion object {
        val ENVIRONMENT = BaselineEnvironment(
            manufacturer = "Google",
            model = "Pixel 8",
            apiLevel = 34,
        )

        val OTHER_ENVIRONMENT = ENVIRONMENT.copy(model = "Pixel 5")
    }
}
