// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals

class FreezableReadingTest {

    private val reading = FreezableReading("first")

    @Test
    fun `freezing holds only the published value`() {
        reading.setFrozen(true)

        reading.update("second")

        assertEquals("first", reading.published.value)
        assertEquals("second", reading.live)
    }

    @Test
    fun `unfreezing publishes the latest value`() {
        reading.setFrozen(true)
        reading.update("second")

        reading.setFrozen(false)

        assertEquals("second", reading.published.value)
    }

    @Test
    fun `a reset clears both values while frozen`() {
        reading.setFrozen(true)
        reading.update("second")

        reading.reset("empty")

        assertEquals("empty", reading.published.value)
        assertEquals("empty", reading.live)
    }
}
