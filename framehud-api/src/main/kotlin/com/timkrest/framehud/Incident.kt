// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

@ConsistentCopyVisibility
public data class Incident private constructor(
    val occurrences: Int,
    val firstAtEpochMs: Long,
    val lastAtEpochMs: Long,
    val worst: IncidentWindow,
) {
    init {
        require(occurrences > 0) { "An incident happened at least once, was $occurrences" }
    }

    public companion object {
        @InternalFrameHudApi
        public fun of(
            occurrences: Int,
            firstAtEpochMs: Long,
            lastAtEpochMs: Long,
            worst: IncidentWindow,
        ): Incident = Incident(
            occurrences = occurrences,
            firstAtEpochMs = firstAtEpochMs,
            lastAtEpochMs = lastAtEpochMs,
            worst = worst,
        )
    }
}

@ConsistentCopyVisibility
public data class IncidentWindow private constructor(
    val trigger: FrameHudEvent.IncidentTrigger,
    val triggeredAtEpochMs: Long,
    val stats: IntervalStats,
    val history: FrameHistory,
    val framesBeforeTrigger: Int,
    val memory: MemoryStats,
    val thermal: ThermalStats,
    val process: ProcessStats,
    val counters: List<CounterReading>,
    val mainThreadBlock: MainThreadBlock,
) {
    init {
        require(framesBeforeTrigger in 0..history.size) {
            "framesBeforeTrigger must fall within the ${history.size} frame(s), was $framesBeforeTrigger"
        }
    }

    public companion object {
        @InternalFrameHudApi
        public fun of(
            trigger: FrameHudEvent.IncidentTrigger,
            triggeredAtEpochMs: Long,
            stats: IntervalStats,
            history: FrameHistory,
            framesBeforeTrigger: Int,
            memory: MemoryStats,
            thermal: ThermalStats,
            process: ProcessStats,
            counters: List<CounterReading>,
            mainThreadBlock: MainThreadBlock,
        ): IncidentWindow = IncidentWindow(
            trigger = trigger,
            triggeredAtEpochMs = triggeredAtEpochMs,
            stats = stats,
            history = history,
            framesBeforeTrigger = framesBeforeTrigger,
            memory = memory,
            thermal = thermal,
            process = process,
            counters = counters,
            mainThreadBlock = mainThreadBlock,
        )
    }
}
