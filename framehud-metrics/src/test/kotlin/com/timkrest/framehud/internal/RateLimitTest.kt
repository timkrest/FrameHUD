// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RateLimitTest {

    private val clock = TestMetricsClock()
    private val limit = RateLimit(clock, INTERVAL_MS)

    @Test
    fun `the first call is allowed`() {
        assertTrue(limit.tryTake())
    }

    @Test
    fun `a refused call does not delay the next one`() {
        limit.tryTake()

        clock.elapsedMs += INTERVAL_MS - 1
        assertFalse(limit.tryTake())

        clock.elapsedMs += 1
        assertTrue(limit.tryTake())
    }

    @Test
    fun `a call right after clear is allowed`() {
        limit.tryTake()

        limit.clear()

        assertTrue(limit.tryTake())
    }

    private companion object {
        const val INTERVAL_MS = 1_000L
    }
}
