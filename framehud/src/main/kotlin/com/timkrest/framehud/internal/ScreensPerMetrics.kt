// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.PerformanceMetrics

internal class ScreensPerMetrics(private val read: suspend () -> List<IntervalReport>) {

    private class Reading(val metrics: PerformanceMetrics, val screens: List<IntervalReport>)

    @Volatile
    private var last: Reading? = null

    suspend fun at(metrics: PerformanceMetrics): List<IntervalReport> {
        last?.takeIf { it.metrics === metrics }?.let { return it.screens }
        return read().also { last = Reading(metrics, it) }
    }
}
