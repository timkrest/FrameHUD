// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals

class LatencyHistogramTest {

    @Test
    fun `empty histogram returns zero`() {
        assertEquals(0f, LatencyHistogram().percentile(50f), TOLERANCE)
    }

    @Test
    fun `a percentile is the upper bound of its bucket`() {
        val histogram = LatencyHistogram()
        repeat(99) { histogram.add(10f) }
        histogram.add(100f)
        assertEquals(10.25f, histogram.percentile(50f), TOLERANCE)
    }

    @Test
    fun `a percentile is never above the max`() {
        val histogram = LatencyHistogram()
        repeat(99) { histogram.add(10f) }
        histogram.add(100f)
        assertEquals(100f, histogram.percentile(100f), TOLERANCE)
    }

    @Test
    fun `a value past the last bucket still counts`() {
        val histogram = LatencyHistogram()
        repeat(9) { histogram.add(10f) }
        histogram.add(OUTSIDE_HISTOGRAM_RANGE_MS)

        assertEquals(10, histogram.count)
        assertEquals(10.25f, histogram.percentile(50f), TOLERANCE)
        assertEquals(OUTSIDE_HISTOGRAM_RANGE_MS, histogram.percentile(100f), TOLERANCE)
    }

    @Test
    fun `clear empties every bucket`() {
        val histogram = LatencyHistogram()
        listOf(5f, 80f).forEach(histogram::add)
        histogram.clear()
        assertEquals(0, histogram.count)
        assertEquals(0f, histogram.percentile(50f), TOLERANCE)
        assertEquals(0f, histogram.percentile(99f), TOLERANCE)
    }

    private companion object {
        const val TOLERANCE = 0.0001f

        const val OUTSIDE_HISTOGRAM_RANGE_MS = 5_000_000f
    }
}
