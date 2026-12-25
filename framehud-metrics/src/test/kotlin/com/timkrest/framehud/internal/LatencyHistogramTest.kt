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
    fun `equal frames report their own time`() {
        listOf(16.55f, 8.31f, 97.3f, OUTSIDE_HISTOGRAM_RANGE_MS).forEach { frameMs ->
            val histogram = LatencyHistogram()
            repeat(300) { histogram.add(frameMs) }

            assertEquals(frameMs, histogram.percentile(50f))
            assertEquals(frameMs, histogram.percentile(95f))
            assertEquals(frameMs, histogram.percentile(99f))
        }
    }

    @Test
    fun `frames that share a bucket report their mean`() {
        val histogram = LatencyHistogram()
        listOf(16.52f, 16.54f, 16.62f).forEach(histogram::add)
        assertEquals(16.56f, histogram.percentile(95f), TOLERANCE)
    }

    @Test
    fun `a higher percentile is never shorter`() {
        val histogram = LatencyHistogram()
        (1..2_000).forEach { histogram.add(it * 0.37f) }

        val percentiles = (1..100).map { histogram.percentile(it.toFloat()) }

        assertEquals(percentiles.sorted(), percentiles)
    }

    @Test
    fun `the slowest frame decides only the percentiles it reaches`() {
        val histogram = LatencyHistogram()
        repeat(99) { histogram.add(10f) }
        histogram.add(100f)
        assertEquals(10f, histogram.percentile(99f), TOLERANCE)
        assertEquals(100f, histogram.percentile(100f), TOLERANCE)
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
