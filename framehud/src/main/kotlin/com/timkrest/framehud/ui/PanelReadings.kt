// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats

internal class PanelReadings(
    val metrics: PerformanceMetrics,
    val memory: MemoryStats,
    val thermal: ThermalStats,
    val process: ProcessStats,
    val counters: List<CounterReading>,
)
