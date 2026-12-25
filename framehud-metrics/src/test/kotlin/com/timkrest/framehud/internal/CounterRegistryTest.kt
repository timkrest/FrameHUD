// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.CounterReading
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CounterRegistryTest {

    private val registry = CounterRegistry(FreezeSwitch())

    @Test
    fun `the same name returns the same counter`() {
        registry.counter("decode queue").add(3)
        registry.counter("decode queue").add(4)
        registry.sample()

        assertEquals(listOf(CounterReading.of("decode queue", value = 7, peakSinceReset = 7)), registry.liveCounters)
    }

    @Test
    fun `the peak stays when the value drops`() {
        val queue = registry.counter("decode queue")
        queue.set(31)
        queue.set(4)
        registry.sample()

        val reading = registry.liveCounters.single()
        assertEquals(4, reading.value)
        assertEquals(31, reading.peakSinceReset)
    }

    @Test
    fun `a reset sets the peak to the current value`() {
        val queue = registry.counter("decode queue")
        queue.set(31)
        queue.set(4)

        registry.reset()

        assertEquals(4, registry.liveCounters.single().peakSinceReset)
    }

    @Test
    fun `counters over the limit are dropped`() {
        repeat(20) { registry.counter("counter-$it").add(1) }
        registry.sample()

        val readings = registry.liveCounters
        assertEquals(16, readings.size)
        assertNull(readings.firstOrNull { it.name == "counter-16" })
    }

    @Test
    fun `an invalid name is rejected`() {
        assertFailsWith<IllegalArgumentException> { registry.counter("q".repeat(MAX_TRACE_NAME_LENGTH + 1)) }
    }
}
