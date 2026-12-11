// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.JankDiagnosis
import com.timkrest.framehud.JankSeverity
import kotlinx.coroutines.flow.StateFlow

@WorkerThread
internal class JankWatch(
    private val config: () -> FrameHudConfig,
    private val aggregator: FrameAggregator,
    private val eventDispatcher: EventDispatcher,
    private val flightRecorder: FlightRecorder,
    private val tracer: FrameHudTracer,
) {

    private val diagnosisReadings = FreezableReading(JankDiagnosis.HEALTHY)

    @get:AnyThread
    val diagnosis: StateFlow<JankDiagnosis> = diagnosisReadings.published

    val flightRecording: FlightRecording? get() = flightRecorder.recordingFor(config().perfettoTrigger)

    fun onSample(readings: IncidentReadings, choreographerTicksPerSecond: Int, origin: EventOrigin) {
        val metrics = aggregator.liveMetrics
        val diagnosis = JankDiagnosis.of(
            metrics = metrics,
            memory = readings.memory,
            thermal = readings.thermal,
            choreographerTicksPerSecond = choreographerTicksPerSecond,
        )
        diagnosisReadings.update(diagnosis)
        val trigger = eventDispatcher.onSample(
            diagnosis = diagnosis,
            isJankBurst = isJankBurst(metrics.window),
            frozenFrames = metrics.session.frozenFrames,
            thermalLevel = readings.thermal.level,
            origin = origin,
        )
        if (trigger != null) {
            aggregator.armIncident(trigger, readings)
            retainTrace()
        }
        tracer.jankBurstChanged(eventDispatcher.isInBurst)
        tracer.publishCounters(metrics = metrics, memory = readings.memory, counters = readings.counters)
    }

    fun retainTrace() {
        config().perfettoTrigger?.let(flightRecorder::retainTrace)
    }

    private fun isJankBurst(window: FrameWindowStats): Boolean {
        val lateFrames = window.jankPercent * window.frames.size
        val jankPercentOfFullWindow = lateFrames / config().metricsSampleWindowFrames
        return JankSeverity.of(jankPercentOfFullWindow) != JankSeverity.NONE
    }

    fun onScreenEnded() {
        eventDispatcher.endBurst()
        diagnosisReadings.update(JankDiagnosis.HEALTHY)
        tracer.jankBurstChanged(false)
    }

    @AnyThread
    fun setFrozen(frozen: Boolean) {
        diagnosisReadings.setFrozen(frozen)
    }

    fun reset() {
        flightRecorder.reset()
        diagnosisReadings.reset(JankDiagnosis.HEALTHY)
    }
}
