// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.PerformanceMetrics
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ScreensPerMetricsTest {

    private var measuredFrames = 0

    private val screens = ScreensPerMetrics {
        listOf(IntervalReport.of(id = IntervalId.Screen("cart"), stats = IntervalStats.of(frames = measuredFrames)))
    }

    @Test
    fun `frozen metrics keep their screens`() = runTest {
        val frozen = PerformanceMetrics.of()
        measuredFrames = 10
        assertEquals(10, framesListedAt(frozen))

        measuredFrames = 20

        assertEquals(10, framesListedAt(frozen))
    }

    @Test
    fun `new metrics bring new screens`() = runTest {
        measuredFrames = 10
        framesListedAt(PerformanceMetrics.of())

        measuredFrames = 20

        assertEquals(20, framesListedAt(PerformanceMetrics.of()))
    }

    private suspend fun framesListedAt(metrics: PerformanceMetrics): Int = screens.at(metrics).single().stats.frames
}
