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
        val session = SessionAccumulator()
        session.addFrame(totalMs = 10f, isJanky = true)
        session.addFrame(totalMs = 10f, isJanky = false)
        session.addFrame(totalMs = 10f, isJanky = true)
        session.addFrame(totalMs = 10f, isJanky = false)
        assertEquals(50f, session.stats(atNs = 0L).jankPercent, TOLERANCE)
    }

    @Test
    fun `a frame is frozen only above the threshold`() {
        val session = SessionAccumulator()
        session.addFrame(totalMs = IntervalStats.FROZEN_FRAME_MS, isJanky = true)
        assertEquals(0, session.stats(atNs = 0L).frozenFrames)

        session.addFrame(totalMs = IntervalStats.FROZEN_FRAME_MS + 1f, isJanky = true)
        assertEquals(1, session.stats(atNs = 0L).frozenFrames)
    }

    @Test
    fun `the longest jank streak is kept`() {
        val session = SessionAccumulator()
        listOf(true, true, false, true).forEach { session.addFrame(totalMs = 10f, isJanky = it) }
        assertEquals(2, session.stats(atNs = 0L).maxJankStreak)
    }

    @Test
    fun `under 300 frames is a short sample`() {
        val short = SessionAccumulator()
        repeat(299) { short.addFrame(totalMs = 10f, isJanky = false) }
        assertIs<ConfidenceIssue.ShortSample>(short.stats(atNs = 0L).confidence.issues.single())

        val full = SessionAccumulator()
        repeat(300) { full.addFrame(totalMs = 10f, isJanky = false) }
        assertTrue(full.stats(atNs = 0L).confidence.issues.isEmpty())
    }

    @Test
    fun `the main budget covers at least 95 percent of frames`() {
        val session = SessionAccumulator()
        repeat(29) { session.addFrame(totalMs = 10f, isJanky = false) }
        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 120f)
        assertEquals(MS_PER_SECOND / DEFAULT_REFRESH_RATE_HZ, assertNotNull(session.frameBudgetMs()), TOLERANCE)

        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 120f)
        assertNull(session.frameBudgetMs())
    }

    @Test
    fun `close budgets are averaged`() {
        val session = SessionAccumulator()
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
        val session = SessionAccumulator()
        repeat(300) { session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 59.94f) }
        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 60f)
        assertTrue(session.stats(atNs = 0L).confidence.issues.none { it is ConfidenceIssue.RefreshRateChanged })
    }

    @Test
    fun `every refresh rate is reported`() {
        val session = SessionAccumulator()
        val ratesHz = listOf(60f, 90f, 120f, 144f, 165f, 240f)
        repeat(300) { session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 60f) }
        ratesHz.forEach { session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = it) }

        val issue = session.stats(atNs = 0L).confidence.issues.filterIsInstance<ConfidenceIssue.RefreshRateChanged>().single()
        assertEquals(ratesHz.map { it.toInt() }.toSet(), issue.ratesHz)
    }

    @Test
    fun `dropped reports are an issue`() {
        val session = SessionAccumulator()
        session.addDroppedReports(3)
        val issue = session.stats(atNs = 0L).confidence.issues.filterIsInstance<ConfidenceIssue.DroppedReports>().single()
        assertEquals(3, issue.count)
    }

    @Test
    fun `the worst throttling level is reported`() {
        val session = SessionAccumulator()
        session.addThermalLevel(ThermalLevel.LIGHT)
        assertTrue(
            session.stats(atNs = 0L).confidence.issues.none { it is ConfidenceIssue.ThermalThrottling },
            "light is not throttling",
        )

        session.addThermalLevel(ThermalLevel.MODERATE)
        session.addThermalLevel(ThermalLevel.SEVERE)
        session.addThermalLevel(ThermalLevel.MODERATE)
        val issue = session.stats(atNs = 0L).confidence.issues.filterIsInstance<ConfidenceIssue.ThermalThrottling>().single()
        assertEquals(ThermalLevel.SEVERE, issue.worstLevel)
    }

    @Test
    fun `low battery means power save or 15 percent and less`() {
        val powerSave = SessionAccumulator()
        powerSave.addBattery(BatterySample(powerSaveMode = true, levelPercent = 80))
        assertTrue(powerSave.stats(atNs = 0L).confidence.issues.any { it is ConfidenceIssue.LowBattery })

        val healthy = SessionAccumulator()
        healthy.addBattery(BatterySample(powerSaveMode = false, levelPercent = 16))
        assertTrue(healthy.stats(atNs = 0L).confidence.issues.none { it is ConfidenceIssue.LowBattery })

        val lowLevel = SessionAccumulator()
        lowLevel.addBattery(BatterySample(powerSaveMode = false, levelPercent = 15))
        val issue = lowLevel.stats(atNs = 0L).confidence.issues.filterIsInstance<ConfidenceIssue.LowBattery>().single()
        assertEquals(15, issue.levelPercent)
    }

    @Test
    fun `an emulator is always reported`() {
        val session = SessionAccumulator(isEmulator = true)
        assertTrue(session.stats(atNs = 0L).confidence.issues.contains(ConfidenceIssue.Emulator))
    }

    @Test
    fun `clear leaves only the short sample issue`() {
        val session = SessionAccumulator()
        session.addDroppedReports(1)
        session.addThermalLevel(ThermalLevel.SEVERE)
        session.addBattery(BatterySample(powerSaveMode = true, levelPercent = 5))
        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 60f)
        session.addFrame(totalMs = 10f, isJanky = false, refreshRateHz = 120f)

        session.clear(atNs = 0L)

        val issue = assertIs<ConfidenceIssue.ShortSample>(session.stats(atNs = 0L).confidence.issues.single())
        assertEquals(0, issue.frames)
    }

    @Test
    fun `lost time sums only late frames`() {
        val session = SessionAccumulator()
        session.addFrame(totalMs = 20f, isJanky = true, overrunMs = 3.5f)
        session.addFrame(totalMs = 8f, isJanky = false, overrunMs = -8.3f)
        session.addFrame(totalMs = 30f, isJanky = true, overrunMs = 13.5f)
        assertEquals(17f, session.stats(atNs = 0L).lostTimeMs, TOLERANCE)

        session.clear(atNs = 0L)
        assertEquals(0f, session.stats(atNs = 0L).lostTimeMs, TOLERANCE)
    }

    @Test
    fun `clear restarts the phase averages`() {
        val session = SessionAccumulator()
        session.addFrame(totalMs = 10f, isJanky = false, layoutMs = 2f)
        session.addFrame(totalMs = 10f, isJanky = false, layoutMs = 4f)
        assertEquals(3f, session.stats(atNs = 0L).phases.layout, TOLERANCE)

        session.clear(atNs = 0L)
        session.addFrame(totalMs = 10f, isJanky = false, layoutMs = 8f)
        assertEquals(8f, session.stats(atNs = 0L).phases.layout, TOLERANCE)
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
