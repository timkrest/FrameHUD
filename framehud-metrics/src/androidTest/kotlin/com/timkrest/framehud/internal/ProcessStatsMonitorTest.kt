// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.timkrest.framehud.shared.awaitUntil
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class ProcessStatsMonitorTest {

    private val probe = CountingProbe()

    private val monitor = ProcessStatsMonitor(SystemMetricsClock, sampleIntervalMs = INTERVAL_MS, probe = probe)

    @After
    fun stopMonitor() {
        monitor.stop()
    }

    @Test
    fun movingBetweenScreensTakesNoSample() {
        monitor.startCollecting()
        assertTrue(awaitUntil { monitor.liveStats.pssMb == PSS_MB }, "the first sample never came")

        repeat(SCREENS) {
            monitor.stopCollecting()
            monitor.startCollecting()
        }
        SystemClock.sleep(SETTLE_MS)

        assertEquals(1, probe.pssReads.get())
    }

    private class CountingProbe : ProcessProbe {

        val pssReads = AtomicInteger()

        override fun cpuTimeMs(): Long = 0L

        override fun pssMb(): Int {
            pssReads.incrementAndGet()
            return PSS_MB
        }

        override fun threads(): Int = 1

        override fun openFiles(): Int = 1
    }

    private companion object {
        const val INTERVAL_MS = 60_000L
        const val PSS_MB = 210
        const val SCREENS = 5
        const val SETTLE_MS = 500L
    }
}
