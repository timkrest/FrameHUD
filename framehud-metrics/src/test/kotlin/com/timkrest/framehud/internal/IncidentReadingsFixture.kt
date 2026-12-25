// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.MainThreadBlock
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats

internal fun incidentReadings(
    memory: MemoryStats = MemoryStats.EMPTY,
    thermal: ThermalStats = ThermalStats.EMPTY,
    battery: BatterySample = BatterySample.UNKNOWN,
    counters: List<CounterReading> = emptyList(),
    mainThreadBlock: MainThreadBlock = MainThreadBlock.NONE,
): IncidentReadings = IncidentReadings(
    memory = memory,
    thermal = thermal,
    process = ProcessStats.EMPTY,
    battery = battery,
    counters = counters,
    mainThreadBlock = mainThreadBlock,
)
