// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.Incident
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats

internal class ExportStats(
    val session: IntervalStats,
    val screen: IntervalStats,
    val intervals: List<IntervalReport>,
    val metrics: PerformanceMetrics,
    val memory: MemoryStats,
    val thermal: ThermalStats,
    val process: ProcessStats,
    val counters: List<CounterReading>,
    val worstFrames: List<WorstFrames.Frame>,
    val incidents: List<Incident>,
    val screenName: String?,
    val mark: String?,
    val context: Map<String, String>,
    val flightRecording: FlightRecording?,
)
