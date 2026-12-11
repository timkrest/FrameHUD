// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.ConfidenceIssue
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.ThermalLevel
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionAccumulatorTest {

    @Test
    fun `jank percent is the share of janky frames`() {
        val session = SessionAccumulator(TestMetricsClock())
        session.addFrame(totalMs = 10f, isJanky = true)
        session.addFrame(totalMs = 10f, isJanky = false)
        session.addFrame(totalMs = 10f, isJanky = true)
        session.addFrame(totalMs = 10f, isJanky = false)
        assertEquals(50f, session.stats().jankPercent, TOLERANCE)
    }

    @Test
    fun `a frame is frozen only above the threshold`() {
        val session = SessionAccumulator(TestMetricsClock())
        session.addFrame(totalMs = IntervalStats.FROZEN_FRAME_MS, isJanky = true)
        assertEquals(0, session.stats().frozenFrames)

        session.addFrame(totalMs = IntervalStats.FROZEN_FRAME_MS + 1f, isJanky = true)
        assertEquals(1, session.stats().frozenFrames)
    }

    @Test
    fun `the longest jank streak is kept`() {
        val session = SessionAccumulator(TestMetricsClock())
        listOf(true, true, false, true).forEach { session.addFrame(totalMs = 10f, isJanky = it) }
        assertEquals(2, session.stats().maxJankStreak)
    }

    @Test
    fun `under 300 frames is a short sample`() {
        val short = SessionAccumulator(TestMetricsClock())
        repeat(299) { short.addFrame(totalMs = 10f, isJanky = false) }
        assertIs<ConfidenceIssue.ShortSample>(short.stats().confidence.issues.single())

        val full = SessionAccumulator(TestMetricsClock())
        repeat(300) { full.addFrame(totalMs = 10f, isJanky = false) }
        assertTrue(full.stats().confidence.issues.isEmpty())
    }

    @Test
    fun `the main budget covers at least 95 percent of frames`() {
        val session = SessionAccumulator(TestMetricsClock())
        repeat(29) { session.addFrame(totalMs = 10f, isJanky = false) }
        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 120f)
        assertEquals(MS_PER_SECOND / DEFAULT_REFRESH_RATE_HZ, assertNotNull(session.frameBudgetMs()), TOLERANCE)

        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 120f)
        assertNull(session.frameBudgetMs())
    }

    @Test
    fun `close budgets are averaged`() {
        val session = SessionAccumulator(TestMetricsClock())
        listOf(16.6f, 16.8f).forEach { budgetMs ->
            session.addFrame(
                durationsMs = phaseDurationsMs(10f, 0f),
                overrunMs = -1f,
                refreshRateHz = DEFAULT_REFRESH_RATE_HZ,
                frameBudgetMs = budgetMs,
            )
        }

        assertEquals(16.7f, assertNotNull(session.frameBudgetMs()), TOLERANCE)
    }

    @Test
    fun `a tiny refresh rate drift is not a change`() {
        val session = SessionAccumulator(TestMetricsClock())
        repeat(300) { session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 59.94f) }
        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 60f)
        assertTrue(session.stats().confidence.issues.none { it is ConfidenceIssue.RefreshRateChanged })
    }

    @Test
    fun `every refresh rate is reported`() {
        val session = SessionAccumulator(TestMetricsClock())
        val ratesHz = listOf(60f, 90f, 120f, 144f, 165f, 240f)
        repeat(300) { session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 60f) }
        ratesHz.forEach { session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = it) }

        val issue = session.stats().confidence.issues.filterIsInstance<ConfidenceIssue.RefreshRateChanged>().single()
        assertEquals(ratesHz.map { it.toInt() }.toSet(), issue.ratesHz)
    }

    @Test
    fun `dropped reports are an issue`() {
        val session = SessionAccumulator(TestMetricsClock())
        session.addDroppedReports(3)
        val issue = session.stats().confidence.issues.filterIsInstance<ConfidenceIssue.DroppedReports>().single()
        assertEquals(3, issue.count)
    }

    @Test
    fun `the worst throttling level is reported`() {
        val session = SessionAccumulator(TestMetricsClock())
        session.addThermalLevel(ThermalLevel.LIGHT)
        assertTrue(
            session.stats().confidence.issues.none { it is ConfidenceIssue.ThermalThrottling },
            "light is not throttling",
        )

        session.addThermalLevel(ThermalLevel.MODERATE)
        session.addThermalLevel(ThermalLevel.SEVERE)
        session.addThermalLevel(ThermalLevel.MODERATE)
        val issue = session.stats().confidence.issues.filterIsInstance<ConfidenceIssue.ThermalThrottling>().single()
        assertEquals(ThermalLevel.SEVERE, issue.worstLevel)
    }

    @Test
    fun `the slowest listener call is reported`() {
        val session = SessionAccumulator(TestMetricsClock())
        session.addSlowListener(60f)
        session.addSlowListener(90f)
        session.addSlowListener(70f)
        val issue = session.stats().confidence.issues.filterIsInstance<ConfidenceIssue.SlowListener>().single()
        assertEquals(90f, issue.longestCallMs, TOLERANCE)
    }

    @Test
    fun `low battery means power save or 15 percent and less`() {
        val powerSave = SessionAccumulator(TestMetricsClock())
        powerSave.addBattery(BatterySample(powerSaveMode = true, levelPercent = 80))
        assertTrue(powerSave.stats().confidence.issues.any { it is ConfidenceIssue.LowBattery })

        val healthy = SessionAccumulator(TestMetricsClock())
        healthy.addBattery(BatterySample(powerSaveMode = false, levelPercent = 16))
        assertTrue(healthy.stats().confidence.issues.none { it is ConfidenceIssue.LowBattery })

        val lowLevel = SessionAccumulator(TestMetricsClock())
        lowLevel.addBattery(BatterySample(powerSaveMode = false, levelPercent = 15))
        val issue = lowLevel.stats().confidence.issues.filterIsInstance<ConfidenceIssue.LowBattery>().single()
        assertEquals(15, issue.levelPercent)
    }

    @Test
    fun `an emulator is always reported`() {
        val session = SessionAccumulator(TestMetricsClock(), isEmulator = true)
        assertTrue(session.stats().confidence.issues.contains(ConfidenceIssue.Emulator))
    }

    @Test
    fun `clear leaves only the short sample issue`() {
        val session = SessionAccumulator(TestMetricsClock())
        session.addDroppedReports(1)
        session.addThermalLevel(ThermalLevel.SEVERE)
        session.addSlowListener(90f)
        session.addBattery(BatterySample(powerSaveMode = true, levelPercent = 5))
        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 60f)
        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 120f)

        session.clear()

        val issue = assertIs<ConfidenceIssue.ShortSample>(session.stats().confidence.issues.single())
        assertEquals(0, issue.frames)
    }

    @Test
    fun `lost time sums only late frames`() {
        val session = SessionAccumulator(TestMetricsClock())
        session.addFrame(totalMs = 20f, isJanky = true, overrunMs = 3.5f)
        session.addFrame(totalMs = 8f, isJanky = false, overrunMs = -8.3f)
        session.addFrame(totalMs = 30f, isJanky = true, overrunMs = 13.5f)
        assertEquals(17f, session.stats().lostTimeMs, TOLERANCE)

        session.clear()
        assertEquals(0f, session.stats().lostTimeMs, TOLERANCE)
    }

    @Test
    fun `clear restarts the phase averages`() {
        val session = SessionAccumulator(TestMetricsClock())
        session.addFrame(totalMs = 10f, isJanky = false, layoutMs = 2f)
        session.addFrame(totalMs = 10f, isJanky = false, layoutMs = 4f)
        assertEquals(3f, session.stats().phases.layout, TOLERANCE)

        session.clear()
        session.addFrame(totalMs = 10f, isJanky = false, layoutMs = 8f)
        assertEquals(8f, session.stats().phases.layout, TOLERANCE)
    }

    private fun SessionAccumulator.addFrame(
        totalMs: Float,
        isJanky: Boolean,
        overrunMs: Float = if (isJanky) 1f else -1f,
        refreshRateHz: Float = DEFAULT_REFRESH_RATE_HZ,
        layoutMs: Float = 0f,
    ) {
        addFrame(
            durationsMs = phaseDurationsMs(totalMs, layoutMs),
            overrunMs = overrunMs,
            refreshRateHz = refreshRateHz,
            frameBudgetMs = MS_PER_SECOND / refreshRateHz,
        )
    }

    private companion object {
        const val TOLERANCE = 0.001f
        const val DEFAULT_REFRESH_RATE_HZ = 60f
    }
}
