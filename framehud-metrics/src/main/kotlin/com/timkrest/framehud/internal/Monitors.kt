// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.content.Context
import androidx.annotation.WorkerThread
import com.timkrest.framehud.MainThreadBlock

@WorkerThread
internal class Monitors(clock: MetricsClock, freezeSwitch: FreezeSwitch) {

    val memory = MemoryStatsMonitor(clock, freezeSwitch)
    val thermal = ThermalMonitor(clock, freezeSwitch)
    val battery = BatteryMonitor(clock)
    val process = ProcessStatsMonitor(clock, PROCESS_SAMPLE_INTERVAL_MS, freezeSwitch)
    val counterRegistry = CounterRegistry(freezeSwitch)

    fun bind(context: Context) {
        thermal.bind(context)
        battery.bind(context)
    }

    fun startCollecting() {
        memory.startCollecting()
        process.startCollecting()
    }

    fun stopCollecting() {
        memory.stopCollecting()
        process.stopCollecting()
    }

    fun sample() {
        memory.sample()
        thermal.sample()
        battery.sample()
        counterRegistry.sample()
    }

    fun readings(mainThreadBlock: MainThreadBlock) = IncidentReadings(
        memory = memory.liveStats,
        thermal = thermal.liveStats,
        process = process.liveStats,
        battery = battery.sample,
        counters = counterRegistry.liveCounters,
        mainThreadBlock = mainThreadBlock,
    )

    fun reset() {
        memory.reset()
        process.reset()
        counterRegistry.reset()
    }

    private companion object {
        const val PROCESS_SAMPLE_INTERVAL_MS = 5_000L
    }
}
