// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.Baseline
import com.timkrest.framehud.BaselineComparison
import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import org.junit.Test
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SavedBaselineTest {

    private var stored: Baseline? = null

    private var isReadable = true

    private var writesFail = false

    private val baseline = SavedBaseline(
        read = { if (isReadable) stored else throw IOException("a newer schema") },
        write = { _, written ->
            if (writesFail) throw IOException("no room on the device")
            stored = written
        },
    )

    @Test
    fun `an unreadable baseline is not overwritten`() {
        isReadable = false

        assertFailsWith<IOException> { baseline.add(statsOf(runNumber = 1), FILE) }

        assertNull(stored)
    }

    @Test
    fun `a run can be saved again after a failed write`() {
        baseline.add(statsOf(runNumber = 1), FILE)
        writesFail = true
        assertFailsWith<IOException> { baseline.add(statsOf(runNumber = 2), FILE) }
        writesFail = false

        val saved = baseline.add(statsOf(runNumber = 2), FILE)

        assertEquals(2, saved?.entries?.getValue(IntervalId.Session)?.mostRuns)
    }

    @Test
    fun `a run saved too early can be saved again and erases nothing`() {
        baseline.add(statsOf(runNumber = 1), FILE)
        val glimpse = IntervalReport.of(IntervalId.Session, IntervalStats.of(frames = 3))

        assertNull(baseline.add(statsOf(runNumber = 2, interval = glimpse), FILE))
        val saved = baseline.add(statsOf(runNumber = 2), FILE)

        assertEquals(2, saved?.entries?.getValue(IntervalId.Session)?.mostRuns)
    }

    @Test
    fun `every run counts once whatever order the saves come in`() {
        baseline.add(statsOf(runNumber = 2), FILE)
        baseline.add(statsOf(runNumber = 1), FILE)

        assertNull(baseline.add(statsOf(runNumber = 2), FILE))

        assertEquals(2, stored?.entries?.getValue(IntervalId.Session)?.mostRuns)
    }

    @Test
    fun `a session under jumping deadlines records and compares its jank`() {
        val saved = assertNotNull(baseline.add(statsOf(runNumber = 1, interval = adaptiveDisplaySession(jankyFrames = 30)), FILE))

        val compared = saved.compare(RECORDED_ENVIRONMENT, listOf(adaptiveDisplaySession(jankyFrames = 60)))

        val jank = assertIs<BaselineComparison.Compared>(compared)
            .interval(IntervalId.Session)
            ?.delta(BaselineMetric.JANK_PERCENT)
        assertEquals(10f, jank?.baselineMedian)
        assertEquals(20f, jank?.current)
    }

    private fun adaptiveDisplaySession(jankyFrames: Int): IntervalReport {
        val session = SessionAccumulator()
        repeat(300) { frame ->
            session.addFrame(
                durationsMs = phaseDurationsMs(totalMs = if (frame < jankyFrames) 40f else 5f, layoutMs = 4f),
                frameBudgetMs = JUMPING_DEADLINES_MS[frame % JUMPING_DEADLINES_MS.size],
                judgingDisplayRateHz = if (frame % 2 == 0) 60f else 120f,
            )
        }
        return IntervalReport.of(IntervalId.Session, session.stats(atNs = 0L), session.frameBudgetMs())
    }

    private fun statsOf(runNumber: Int, interval: IntervalReport = recordedInterval(IntervalId.Session)) = RunStats(
        runId = "0a1b2c3d:$runNumber",
        environment = RECORDED_ENVIRONMENT,
        intervals = listOf(interval),
    )

    private companion object {
        val FILE = File("baseline.json")
        val JUMPING_DEADLINES_MS = listOf(8.3f, 16.6f, 33.3f)
    }
}
