// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import com.timkrest.framehud.ConfidenceIssue
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MeasurementConfidence
import org.junit.AssumptionViolatedException
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class JankThresholdsTest {

    @Test
    fun `an invalid limit is rejected`() {
        assertFailsWith<IllegalArgumentException> { JankThresholds(maxJankPercent = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { JankThresholds(maxP95FrameMs = -1f) }
    }

    @Test
    fun `a clean session passes`() {
        val verdict = JankThresholds().verdict(TAG, session(jankPercent = 2f, p95FrameMs = 40f))
        assertIs<GateVerdict.Pass>(verdict)
    }

    @Test
    fun `a clean violation fails`() {
        val verdict = JankThresholds().verdict(TAG, session(jankPercent = 12f, frozenFrames = 1))
        val failed = assertIs<GateVerdict.Fail>(verdict)
        assertContains(failed.message, "jank")
        assertContains(failed.message, "frozen")
    }

    @Test
    fun `p95 is checked only with a limit, and a short sample taints it`() {
        val stats = session(p95FrameMs = 30f)
        assertIs<GateVerdict.Pass>(JankThresholds().verdict(TAG, stats))
        assertIs<GateVerdict.Fail>(JankThresholds(maxP95FrameMs = 20f).verdict(TAG, stats))

        val short = session(p95FrameMs = 30f, issues = listOf(ConfidenceIssue.ShortSample.of(30)))
        assertIs<GateVerdict.Inconclusive>(JankThresholds(maxP95FrameMs = 20f).verdict(TAG, short))
    }

    @Test
    fun `a tainted violation is inconclusive and still named`() {
        val stats = session(jankPercent = 12f, issues = listOf(ConfidenceIssue.DroppedReports.of(3)))
        val verdict = JankThresholds().verdict(TAG, stats)
        val inconclusive = assertIs<GateVerdict.Inconclusive>(verdict)
        assertContains(inconclusive.message, "jank 12.0% over")
        assertContains(inconclusive.message, "dropped")
    }

    @Test
    fun `lost time is checked only with a limit, and a rate change taints it`() {
        val stats = session(lostTimeMs = 800f)
        assertIs<GateVerdict.Pass>(JankThresholds().verdict(TAG, stats))
        assertIs<GateVerdict.Fail>(JankThresholds(maxLostTimeMsPerFrame = 1f).verdict(TAG, stats))

        val rateChanged = session(lostTimeMs = 800f, issues = listOf(ConfidenceIssue.RefreshRateChanged.of(setOf(60, 120))))
        assertIs<GateVerdict.Inconclusive>(JankThresholds(maxLostTimeMsPerFrame = 1f).verdict(TAG, rateChanged))
    }

    @Test
    fun `an issue taints only the metrics it names`() {
        val emulator = listOf(ConfidenceIssue.Emulator)
        assertIs<GateVerdict.Fail>(JankThresholds().verdict(TAG, session(jankPercent = 12f, issues = emulator)))

        val rateChanged = listOf(ConfidenceIssue.RefreshRateChanged.of(setOf(60, 120)))
        assertIs<GateVerdict.Fail>(JankThresholds().verdict(TAG, session(frozenFrames = 1, issues = rateChanged)))
        assertIs<GateVerdict.Fail>(
            JankThresholds(maxP95FrameMs = 20f).verdict(TAG, session(p95FrameMs = 30f, issues = rateChanged)),
        )
        assertIs<GateVerdict.Inconclusive>(
            JankThresholds().verdict(TAG, session(jankPercent = 12f, issues = rateChanged)),
        )
    }

    @Test
    fun `a check turned off does nothing`() {
        val stats = session(frozenFrames = 3, issues = listOf(ConfidenceIssue.DroppedReports.of(1)))
        val thresholds = JankThresholds(maxJankPercent = Float.POSITIVE_INFINITY, maxFrozenFrames = Int.MAX_VALUE)

        assertIs<GateVerdict.Pass>(thresholds.verdict(TAG, stats))
    }

    @Test
    fun `a tainted pass is inconclusive`() {
        val stats = session(jankPercent = 1f, issues = listOf(ConfidenceIssue.DroppedReports.of(1)))
        assertIs<GateVerdict.Inconclusive>(JankThresholds().verdict(TAG, stats))
    }

    @Test
    fun `a clean violation fails in every mode`() {
        val verdict = assertIs<GateVerdict.Fail>(JankThresholds().verdict(TAG, session(jankPercent = 12f)))
        OnInconclusive.entries.forEach { mode ->
            assertFailsWith<AssertionError> { listOf(verdict).throwOrWarn(mode) { error("should not warn") } }
        }
    }

    @Test
    fun `an inconclusive result fails, warns or skips by mode`() {
        val verdict = GateVerdict.Inconclusive("boom")

        assertFailsWith<AssertionError> { listOf(verdict).throwOrWarn(OnInconclusive.FAIL) { error("should not warn") } }

        var logged: String? = null
        listOf(verdict).throwOrWarn(OnInconclusive.WARN) { logged = it }
        assertEquals("boom", logged)

        val skipped = assertFailsWith<AssumptionViolatedException> {
            listOf(verdict).throwOrWarn(OnInconclusive.SKIP) { error("should not warn") }
        }
        assertEquals("boom", skipped.message)
    }

    @Test
    fun `a clean failure is thrown even when another verdict is inconclusive`() {
        val verdicts = listOf(GateVerdict.Inconclusive("doubt"), GateVerdict.Fail("regression"))

        OnInconclusive.entries.forEach { mode ->
            val failure = assertFailsWith<AssertionError> { verdicts.throwOrWarn(mode) { error("should not warn") } }
            assertEquals("regression", failure.message)
        }
    }

    @Test
    fun `every doubt is named when nothing failed`() {
        val verdicts = listOf(GateVerdict.Inconclusive("limits"), GateVerdict.Inconclusive("baseline"))

        val failure = assertFailsWith<AssertionError> { verdicts.throwOrWarn(OnInconclusive.FAIL) { error("should not warn") } }

        assertEquals("limits\nbaseline", failure.message)
    }

    private fun session(
        jankPercent: Float = 0f,
        frozenFrames: Int = 0,
        p95FrameMs: Float = 0f,
        lostTimeMs: Float = 0f,
        issues: List<ConfidenceIssue> = emptyList(),
    ) = IntervalStats.of(
        frames = 500,
        jankPercent = jankPercent,
        frozenFrames = frozenFrames,
        p95FrameMs = p95FrameMs,
        lostTimeMs = lostTimeMs,
        confidence = MeasurementConfidence.of(issues),
    )

    private companion object {
        const val TAG = "sample test"
    }
}
