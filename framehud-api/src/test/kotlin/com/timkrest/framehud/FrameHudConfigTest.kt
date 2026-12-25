// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import org.junit.Test
import kotlin.test.assertFailsWith

class FrameHudConfigTest {

    @Test
    fun `a value no frame can be judged by is rejected`() {
        listOf(0f, -8f, Float.NaN, Float.POSITIVE_INFINITY).forEach { value ->
            assertFailsWith<IllegalArgumentException>("accepted a budget of $value ms") {
                FrameHudConfig(frameBudgetsMs = mapOf(IntervalId.Screen("feed") to value))
            }
            assertFailsWith<IllegalArgumentException>("accepted $value Hz") { FrameHudConfig(fallbackRefreshRateHz = value) }
        }
        assertFailsWith<IllegalArgumentException> { FrameHudConfig(metricsSampleWindowFrames = 0) }
        assertFailsWith<IllegalArgumentException> { FrameHudConfig(metricsThrottleIntervalMs = -1L) }
    }
}
