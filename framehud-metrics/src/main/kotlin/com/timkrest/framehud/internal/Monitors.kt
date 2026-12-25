// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.content.Context
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.MainThreadBlock

@WorkerThread
internal class Monitors(clock: MetricsClock) {

    val memory = MemoryStatsMonitor(clock)
    val thermal = ThermalMonitor(clock)
    val battery = BatteryMonitor(clock)
    val process = ProcessStatsMonitor(clock, PROCESS_SAMPLE_INTERVAL_MS)
    val counterRegistry = CounterRegistry()

    fun bind(context: Context) {
        thermal.bind(context)
        battery.bind(context)
    }

    fun unbind() {
        thermal.unbind()
        battery.unbind()
        process.stop()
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

    @AnyThread
    fun setFrozen(frozen: Boolean) {
        memory.setFrozen(frozen)
        thermal.setFrozen(frozen)
        process.setFrozen(frozen)
        counterRegistry.setFrozen(frozen)
    }

    fun reset() {
        memory.reset()
        process.reset()
        counterRegistry.reset()
    }

    private companion object {
        const val PROCESS_SAMPLE_INTERVAL_MS = 5_000L
    }
}
