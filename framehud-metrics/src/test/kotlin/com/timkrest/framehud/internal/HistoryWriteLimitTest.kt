// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.internal.HistoryWriteLimit.Companion.MIN_INTERVAL_BETWEEN_SWITCH_WRITES_MS
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HistoryWriteLimitTest {

    private val clock = TestMetricsClock()
    private val limit = HistoryWriteLimit(clock)

    @Test
    fun `the first switch writes at once and the next one after the limit`() {
        assertTrue(switchWrites())

        clock.elapsedMs += MIN_INTERVAL_BETWEEN_SWITCH_WRITES_MS - 1
        assertFalse(switchWrites())

        clock.elapsedMs += 1
        assertTrue(switchWrites())
    }

    @Test
    fun `leaving the app always writes`() {
        switchWrites()

        assertTrue(leavingWrites())
        assertTrue(leavingWrites())
    }

    @Test
    fun `a switch right after coming back does not write`() {
        leavingWrites()

        assertFalse(switchWrites())
    }

    @Test
    fun `the first switch after a reset writes at once`() {
        switchWrites(runId = "0a1b2c3d:0")

        assertTrue(switchWrites(runId = "0a1b2c3d:1"))
    }

    private fun switchWrites(runId: String = RUN_ID) = limit.allowsWrite(runId, isLeavingApp = false)

    private fun leavingWrites() = limit.allowsWrite(RUN_ID, isLeavingApp = true)

    private companion object {
        const val RUN_ID = "0a1b2c3d:0"
    }
}
