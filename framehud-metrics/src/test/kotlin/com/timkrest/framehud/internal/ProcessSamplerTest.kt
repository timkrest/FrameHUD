// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ProcessSamplerTest {

    private val clock = TestMetricsClock()
    private val probe = FakeProcessProbe()
    private val sampler = ProcessSampler(clock, probe, INTERVAL_MS)

    @Test
    fun `the first sample is due at once and has no cpu value`() {
        assertEquals(0L, sampler.msUntilDue(ProcessSample.NONE))
        assertNull(sampleAfter(ProcessSample.NONE).stats.cpuPercent)
    }

    @Test
    fun `cpu is the share of one core since the last sample`() {
        val first = sampleAfter(ProcessSample.NONE)
        clock.elapsedMs += INTERVAL_MS
        probe.cpuTimeMs = 2_100L

        assertEquals(42f, sampleAfter(first).stats.cpuPercent)
    }

    @Test
    fun `a new screen waits for the rest of the interval`() {
        val first = sampleAfter(ProcessSample.NONE)
        clock.elapsedMs += 1_200L

        assertEquals(3_800L, sampler.msUntilDue(first))
    }

    @Test
    fun `an early sample is refused`() {
        val first = sampleAfter(ProcessSample.NONE)
        clock.elapsedMs += 5L

        assertFailsWith<IllegalArgumentException> { sampleAfter(first) }
    }

    @Test
    fun `cpu is not averaged over a pause`() {
        val beforeThePause = sampleAfter(ProcessSample.NONE)
        clock.elapsedMs += 600_000L
        probe.cpuTimeMs = 2_100L

        val resumed = sampler.sample(beforeThePause, isResuming = true)
        assertNull(resumed.stats.cpuPercent)

        clock.elapsedMs += INTERVAL_MS
        probe.cpuTimeMs = 4_600L
        assertEquals(50f, sampleAfter(resumed).stats.cpuPercent)
    }

    @Test
    fun `peaks keep the highest values`() {
        probe.pssMb = 210
        val first = sampleAfter(ProcessSample.NONE)
        clock.elapsedMs += INTERVAL_MS
        probe.pssMb = 180

        val stats = sampleAfter(first).stats
        assertEquals(180, stats.pssMb)
        assertEquals(210, stats.peakPssMb)
    }

    @Test
    fun `a missing value stays null with its peak`() {
        val stats = sampleAfter(ProcessSample.NONE).stats

        assertNull(stats.openFiles)
        assertNull(stats.peakOpenFiles)
    }

    @Test
    fun `a reset clears the peaks and the cpu start but not the cadence`() {
        probe.pssMb = 210
        val reset = sampleAfter(ProcessSample.NONE).afterReset()
        assertEquals(INTERVAL_MS, sampler.msUntilDue(reset))

        clock.elapsedMs += INTERVAL_MS
        probe.cpuTimeMs = 420L
        probe.pssMb = 180
        val stats = sampleAfter(reset).stats

        assertEquals(180, stats.peakPssMb)
        assertNull(stats.cpuPercent)
    }

    private fun sampleAfter(previous: ProcessSample): ProcessSample = sampler.sample(previous, isResuming = false)

    private class FakeProcessProbe : ProcessProbe {
        var cpuTimeMs: Long? = 0L
        var pssMb: Int? = null
        var threads: Int? = null
        var openFiles: Int? = null

        override fun cpuTimeMs(): Long? = cpuTimeMs
        override fun pssMb(): Int? = pssMb
        override fun threads(): Int? = threads
        override fun openFiles(): Int? = openFiles
    }

    private companion object {
        const val INTERVAL_MS = 5_000L
    }
}
