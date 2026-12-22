// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.ConfidenceIssue
import com.timkrest.framehud.ExitReason
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.ThermalLevel
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class HistoryJsonTest {

    @Test
    fun `a run survives a round trip`() {
        val runs = listOf(
            storedRun(
                recordedAtEpochMs = 1_700_000_000_000L,
                intervals = listOf(
                    recordedInterval(IntervalId.Session, recordedStats(p95FrameMs = 12.5f)),
                    recordedInterval(IntervalId.Screen("product/{id}"), recordedStats(p95FrameMs = 20f), frameBudgetMs = 8.3f),
                    recordedInterval(IntervalId.Mark("scroll"), recordedStats(p95FrameMs = 30f)),
                ),
            ),
            storedRun(recordedAtEpochMs = 1_600_000_000_000L, appVersionName = null),
        )

        assertEquals(runs, parsedRuns(runs.toHistoryJson()))
    }

    @Test
    fun `a process exit survives a round trip`() {
        val runs = listOf(
            storedRun(runId = "a:1", exit = processExit(mainThreadStack = listOf("Cart.load(Cart.kt:42)", "- waiting to lock <0x1>"))),
            storedRun(runId = "a:2", exit = processExit(reason = ExitReason.LOW_MEMORY, screen = null, mark = null)),
        )

        assertEquals(runs, parsedRuns(runs.toHistoryJson()))
    }

    @Test
    fun `an unknown exit reason reads as unknown`() {
        val json = listOf(storedRun(exit = processExit())).toHistoryJson().replace(""""reason":"ANR"""", """"reason":"HIBERNATED"""")

        assertEquals(ExitReason.UNKNOWN, parsedRuns(json)?.single()?.run?.exit?.reason)
    }

    @Test
    fun `every confidence issue survives a round trip`() {
        val issues = listOf(
            ConfidenceIssue.DroppedReports.of(count = 4),
            ConfidenceIssue.ThermalThrottling.of(worstLevel = ThermalLevel.SEVERE),
            ConfidenceIssue.LowBattery.of(powerSaveMode = true, levelPercent = 12),
            ConfidenceIssue.LowBattery.of(powerSaveMode = false, levelPercent = null),
            ConfidenceIssue.RefreshRateChanged.of(ratesHz = setOf(60, 120)),
            ConfidenceIssue.Emulator,
            ConfidenceIssue.ShortSample.of(frames = 7),
        )
        val runs = listOf(storedRun(intervals = listOf(recordedInterval(IntervalId.Session, recordedStats(issues = issues)))))

        assertEquals(issues, parsedRuns(runs.toHistoryJson())?.single()?.run?.interval(IntervalId.Session)?.stats?.confidence?.issues)
    }

    @Test
    fun `a slow listener an earlier version recorded does not cost the history`() {
        val issues = listOf(ConfidenceIssue.DroppedReports.of(count = 4))
        val json = listOf(storedRun(intervals = listOf(recordedInterval(IntervalId.Session, recordedStats(issues = issues)))))
            .toHistoryJson()
            .replace(""""issues":[""", """"issues":[{"type":"slowListener","longestCallMs":80.0,"affected":[]},""")

        assertEquals(issues, parsedRuns(json)?.single()?.run?.interval(IntervalId.Session)?.stats?.confidence?.issues)
    }

    @Test
    fun `a file with the previous schema still reads`() {
        val runs = listOf(storedRun(intervals = listOf(recordedInterval(IntervalId.Session, frameBudgetMs = 17f))))
        val json = runs.toHistoryJson()
            .replace(""""schema":$HISTORY_SCHEMA_VERSION""", """"schema":${HISTORY_SCHEMA_VERSION - 1}""")
            .replace(""""frameBudgetMs":17.0""", """"frameBudgetMs":17""")

        assertEquals(runs, parsedRuns(json))
    }

    @Test
    fun `a file with a newer schema is kept`() {
        val json = listOf(storedRun()).toHistoryJson()
            .replace(""""schema":$HISTORY_SCHEMA_VERSION""", """"schema":${HISTORY_SCHEMA_VERSION + 1}""")

        assertIs<Parsed.Unreadable>(parseHistory(json))
    }

    @Test
    fun `a file without a schema is rejected`() {
        assertIs<Parsed.Rejected>(parseHistory("""{"runs":[]}"""))
    }

    @Test
    fun `a missing value rejects the file`() {
        val json = listOf(storedRun()).toHistoryJson().replace(""""jankPercent":""", """"wasJankPercent":""")

        assertIs<Parsed.Rejected>(parseHistory(json))
    }

    @Test
    fun `an unknown interval rejects the file`() {
        val marked = listOf(recordedInterval(IntervalId.Session), recordedInterval(IntervalId.Mark("fling")))
        val json = listOf(storedRun(intervals = marked))
            .toHistoryJson()
            .replace(""""interval":"mark:fling"""", """"interval":"gesture:fling"""")

        assertIs<Parsed.Rejected>(parseHistory(json))
    }
}

internal fun parsedRuns(json: String): List<StoredRun>? = (parseHistory(json) as? Parsed.Read)?.value
