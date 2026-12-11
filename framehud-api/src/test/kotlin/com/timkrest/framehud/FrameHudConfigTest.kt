// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import org.junit.Test
import kotlin.test.assertFailsWith

class FrameHudConfigTest {

    @Test
    fun `an empty frame window is rejected`() {
        assertFailsWith<IllegalArgumentException> { FrameHudConfig(metricsSampleWindowFrames = 0) }
        assertFailsWith<IllegalArgumentException> { FrameHudConfig(metricsSampleWindowFrames = -1) }
    }

    @Test
    fun `a negative throttle is rejected, zero means every reading`() {
        assertFailsWith<IllegalArgumentException> { FrameHudConfig(metricsThrottleIntervalMs = -1L) }
        FrameHudConfig(metricsThrottleIntervalMs = 0L)
    }

    @Test
    fun `a zero or negative frame budget is rejected`() {
        listOf(0f, -8f, Float.NaN, Float.POSITIVE_INFINITY).forEach { budget ->
            assertFailsWith<IllegalArgumentException>("accepted $budget ms") {
                FrameHudConfig(frameBudgetsMs = mapOf(IntervalId.Screen("feed") to budget))
            }
        }
    }

    @Test
    fun `an invalid fallback refresh rate is rejected`() {
        listOf(0f, -60f, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN).forEach { rate ->
            assertFailsWith<IllegalArgumentException>("accepted $rate Hz") {
                FrameHudConfig(fallbackRefreshRateHz = rate)
            }
        }
    }
}
