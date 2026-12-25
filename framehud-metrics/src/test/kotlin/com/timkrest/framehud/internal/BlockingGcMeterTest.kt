// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals

class BlockingGcMeterTest {

    private val clock = TestMetricsClock()
    private var sinceProcessStart = BlockingGc(count = 7, timeMs = 900L)
    private val meter = BlockingGcMeter(clock) { sinceProcessStart }

    @Test
    fun `a reset while paused leaves no share behind`() {
        meter.startCollecting()
        collect(timeMs = 500L)
        passQuietly(TICK_MS)
        meter.stopCollecting()

        meter.reset()

        assertEquals(BlockingGc.NONE, meter.sample())
        assertEquals(0f, meter.recentPercent)
    }

    @Test
    fun `a burst late in a long session is seen`() {
        meter.startCollecting()
        passQuietly(TEN_MINUTES_MS)

        collect(timeMs = 500L)
        passQuietly(TICK_MS)

        assertEquals(10f, meter.recentPercent)
    }

    @Test
    fun `a burst is forgotten once the recent time is over`() {
        meter.startCollecting()
        collect(timeMs = 500L)
        passQuietly(TICK_MS)

        passQuietly(BlockingGcMeter.RECENT_MS)

        assertEquals(0f, meter.recentPercent)
        assertEquals(BlockingGc(count = 1, timeMs = 500L), meter.sample())
    }

    @Test
    fun `a short collection right after the start is not a large share`() {
        meter.startCollecting()
        collect(timeMs = 10L)
        passQuietly(TICK_MS)

        assertEquals(0.2f, meter.recentPercent)
    }

    @Test
    fun `samples further apart than the recent time cover the time between them`() {
        meter.startCollecting()
        meter.sample()
        collect(timeMs = 1_000L)
        clock.elapsedMs += 20_000L
        meter.sample()

        assertEquals(5f, meter.recentPercent)
    }

    @Test
    fun `a collection longer than the recent time is the whole of it`() {
        meter.startCollecting()
        collect(timeMs = BlockingGcMeter.RECENT_MS * 2)
        passQuietly(TICK_MS)

        assertEquals(100f, meter.recentPercent)
    }

    @Test
    fun `collections between two screens do not count`() {
        meter.startCollecting()
        collect(timeMs = 20L)
        meter.stopCollecting()
        collect(timeMs = 3_000L)
        meter.startCollecting()

        assertEquals(BlockingGc(count = 1, timeMs = 20L), meter.sample())
        assertEquals(0f, meter.recentPercent)
    }

    @Test
    fun `a reset forgets the collections before it`() {
        meter.startCollecting()
        collect(timeMs = 500L)
        meter.sample()

        meter.reset()

        assertEquals(BlockingGc.NONE, meter.sample())
        assertEquals(0f, meter.recentPercent)
    }

    private fun collect(timeMs: Long) {
        sinceProcessStart += BlockingGc(count = 1, timeMs = timeMs)
    }

    private fun passQuietly(durationMs: Long) {
        repeat((durationMs / TICK_MS).toInt()) {
            clock.elapsedMs += TICK_MS
            meter.sample()
        }
    }

    private companion object {
        const val TICK_MS = 250L
        const val TEN_MINUTES_MS = 600_000L
    }
}
