// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.Baseline
import com.timkrest.framehud.BaselineEntry
import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.BaselineValues
import com.timkrest.framehud.IntervalId
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BaselineStoreTest {

    @Test
    fun `a baseline over the size limit drops its least measured intervals`() {
        val baseline = Baseline(
            environment = RECORDED_ENVIRONMENT,
            entries = buildMap {
                put(IntervalId.Session, entry(runs = RUNS_A_LONG_HISTORY))
                put(IntervalId.Screen(WELL_MEASURED), entry(runs = RUNS_A_LONG_HISTORY))
                repeat(SEEN_ONCE) { index -> put(IntervalId.Screen("product/$index"), entry(runs = 1)) }
            },
        )

        val written = assertNotNull(parsedBaseline(assertNotNull(baseline.fittingJson()).decodeToString()))

        assertTrue(written.entries.size < baseline.entries.size, "nothing was dropped")
        assertEquals(
            setOf(IntervalId.Session, IntervalId.Screen(WELL_MEASURED)),
            written.entries.filterValues { it.mostRuns == RUNS_A_LONG_HISTORY }.keys,
        )
    }

    private fun entry(runs: Int): BaselineEntry =
        BaselineEntry(metrics = mapOf(BaselineMetric.P95_MS to BaselineValues(List(runs) { 10f })))

    private companion object {
        const val WELL_MEASURED = "checkout"
        const val RUNS_A_LONG_HISTORY = 9
        const val SEEN_ONCE = 7_500
    }
}
