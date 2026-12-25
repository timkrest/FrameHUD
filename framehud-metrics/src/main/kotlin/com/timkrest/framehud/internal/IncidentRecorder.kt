// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread
import com.timkrest.framehud.CounterReading
import com.timkrest.framehud.FrameHudEvent
import com.timkrest.framehud.Incident
import com.timkrest.framehud.IncidentWindow
import com.timkrest.framehud.JankCause
import com.timkrest.framehud.MainThreadBlock
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats

@WorkerThread
internal class IncidentRecorder(
    private val clock: MetricsClock,
    private val isEmulator: Boolean,
    framesBeforeTrigger: Int,
    private val framesAfterTrigger: Int,
    private val keptIncidents: Int,
) {

    private val frames = FrameLog(framesBeforeTrigger + framesAfterTrigger)

    private var cases = emptyMap<IncidentKey, Case>()

    private var droppedReportsBeforeNextFrame = 0

    private var pending: PendingIncident? = null

    fun addFrame(
        durationsMs: FloatArray,
        overrunMs: Float,
        refreshRateHz: Float,
        frameBudgetMs: Float,
        endNs: Long,
    ) {
        frames.add(
            durationsMs = durationsMs,
            overrunMs = overrunMs,
            refreshRateHz = refreshRateHz,
            frameBudgetMs = frameBudgetMs,
            endNs = endNs,
            droppedReports = droppedReportsBeforeNextFrame,
        )
        droppedReportsBeforeNextFrame = 0
        val pending = pending ?: return
        pending.framesAfterTrigger++
        if (pending.framesAfterTrigger >= framesAfterTrigger) close(pending)
    }

    fun addDroppedReports(count: Int) {
        droppedReportsBeforeNextFrame += count
    }

    fun arm(trigger: FrameHudEvent.IncidentTrigger, readings: IncidentReadings) {
        if (pending != null) return
        pending = PendingIncident(
            trigger = trigger,
            triggeredAtEpochMs = clock.epochMs(),
            armedAtMs = clock.elapsedRealtimeMs(),
            readings = readings,
        )
    }

    fun onTick() {
        val pending = pending ?: return
        if (clock.elapsedRealtimeMs() - pending.armedAtMs >= WAIT_FOR_TRAILING_FRAMES_MS) close(pending)
    }

    fun incidents(): List<Incident> {
        val casesSoFar = pending?.let { cases.with(windowOf(it)) } ?: cases
        return casesSoFar.values.map { it.toIncident() }.sortedByDescending { it.worst.stats.lostTimeMs }
    }

    fun endScreen() {
        pending?.let(::close)
        frames.clear()
    }

    fun clear() {
        pending = null
        cases = emptyMap()
        frames.clear()
        droppedReportsBeforeNextFrame = 0
    }

    private fun close(pending: PendingIncident) {
        this.pending = null
        cases = cases.with(windowOf(pending))
    }

    private fun windowOf(pending: PendingIncident): IncidentWindow {
        val readings = pending.readings
        val measured = SessionAccumulator(clock, isEmulator)
        measured.addThermalLevel(readings.thermal.level)
        measured.addBattery(readings.battery)
        frames.replayInto(measured)
        return IncidentWindow.of(
            trigger = pending.trigger,
            triggeredAtEpochMs = pending.triggeredAtEpochMs,
            stats = measured.stats(durationMs = frames.durationMs()),
            frames = frames.history(),
            framesBeforeTrigger = frames.size - pending.framesAfterTrigger,
            memory = readings.memory,
            thermal = readings.thermal,
            process = readings.process,
            counters = readings.counters,
            mainThreadBlock = readings.mainThreadBlock,
        )
    }

    private fun Map<IncidentKey, Case>.with(window: IncidentWindow): Map<IncidentKey, Case> {
        val key = window.trigger.groupKey()
        val known = this[key]
        if (known != null) return this + (key to known.with(window))
        if (size < keptIncidents) return this + (key to Case(window))
        val mildest = entries.minBy { it.value.worst.stats.lostTimeMs }
        if (window.stats.lostTimeMs <= mildest.value.worst.stats.lostTimeMs) return this
        return this - mildest.key + (key to Case(window))
    }

    private class Case(
        val worst: IncidentWindow,
        private val occurrences: Int = 1,
        private val firstAtEpochMs: Long = worst.triggeredAtEpochMs,
        private val lastAtEpochMs: Long = worst.triggeredAtEpochMs,
    ) {
        fun with(window: IncidentWindow) = Case(
            worst = if (window.stats.lostTimeMs > worst.stats.lostTimeMs) window else worst,
            occurrences = occurrences + 1,
            firstAtEpochMs = firstAtEpochMs,
            lastAtEpochMs = window.triggeredAtEpochMs,
        )

        fun toIncident() = Incident.of(
            occurrences = occurrences,
            firstAtEpochMs = firstAtEpochMs,
            lastAtEpochMs = lastAtEpochMs,
            worst = worst,
        )
    }

    private class PendingIncident(
        val trigger: FrameHudEvent.IncidentTrigger,
        val triggeredAtEpochMs: Long,
        val armedAtMs: Long,
        val readings: IncidentReadings,
    ) {
        var framesAfterTrigger = 0
    }

    private companion object {
        const val WAIT_FOR_TRAILING_FRAMES_MS = 1_000L
    }
}

internal class IncidentReadings(
    val memory: MemoryStats,
    val thermal: ThermalStats,
    val process: ProcessStats,
    val battery: BatterySample,
    val counters: List<CounterReading>,
    val mainThreadBlock: MainThreadBlock,
)

private data class IncidentKey(
    val screen: String?,
    val mark: String?,
    val context: Map<String, String>,
    val cause: JankCause?,
)

private fun FrameHudEvent.IncidentTrigger.groupKey() = IncidentKey(
    screen = screen,
    mark = mark,
    context = context,
    cause = when (this) {
        is FrameHudEvent.FrozenFrames -> null
        is FrameHudEvent.JankBurst -> diagnosis.cause.withoutReadings()
    },
)

private fun JankCause.withoutReadings(): JankCause = when (this) {
    JankCause.None, is JankCause.Thermal -> this
    is JankCause.Gc -> JankCause.Gc.of(recentTimePercent = 0f)
    is JankCause.VsyncStarvation -> JankCause.VsyncStarvation.of(ticksPerSecond = 0, refreshRateHz = 0f)
    is JankCause.LateStart -> JankCause.LateStart.of(delayMs = 0f)
    is JankCause.Stage -> JankCause.Stage.of(stage = stage, averageMs = 0f)
}
