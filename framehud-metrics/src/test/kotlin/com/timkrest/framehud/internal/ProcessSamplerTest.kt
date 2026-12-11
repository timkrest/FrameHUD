// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProcessSamplerTest {

    private val clock = TestMetricsClock()
    private val probe = FakeProcessProbe()
    private val sampler = ProcessSampler(clock, probe)

    @Test
    fun `the first sample has no cpu value`() {
        probe.cpuTimeMs = 100L

        assertNull(sampler.sample().cpuPercent)
    }

    @Test
    fun `cpu is the share of one core since the last sample`() {
        sampler.sample()
        clock.elapsedMs += 1_000L
        probe.cpuTimeMs = 420L

        assertEquals(42f, sampler.sample().cpuPercent)
    }

    @Test
    fun `peaks keep the highest values`() {
        probe.pssMb = 210
        sampler.sample()
        probe.pssMb = 180

        val stats = sampler.sample()
        assertEquals(180, stats.pssMb)
        assertEquals(210, stats.peakPssMb)
    }

    @Test
    fun `a missing value stays null with its peak`() {
        val stats = sampler.sample()

        assertNull(stats.openFiles)
        assertNull(stats.peakOpenFiles)
    }

    @Test
    fun `a reset clears the peaks and the cpu start`() {
        probe.pssMb = 210
        sampler.sample()
        clock.elapsedMs += 1_000L
        probe.cpuTimeMs = 420L
        sampler.sample()

        sampler.reset()
        probe.pssMb = 180
        val stats = sampler.sample()

        assertEquals(180, stats.peakPssMb)
        assertNull(stats.cpuPercent)
    }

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
}
