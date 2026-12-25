// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.MetricValue

internal class PhaseRings(capacity: Int) {

    private val rings = Array(FramePhase.entries.size) { RingBuffer(capacity) }

    operator fun get(phase: FramePhase): RingBuffer = rings[phase.ordinal]

    fun add(durationsMs: FloatArray) {
        for (index in rings.indices) {
            rings[index].add(durationsMs[index])
        }
    }

    fun resizeTo(capacity: Int) {
        rings.forEach { it.resizeTo(capacity) }
    }

    fun clearKeepingPeaks() {
        rings.forEach(RingBuffer::clearKeepingPeak)
    }

    fun clear() {
        rings.forEach(RingBuffer::clear)
    }
}

internal fun RingBuffer.toMetricValue(): MetricValue = MetricValue.of(
    currentMs = last(),
    averageMs = average(),
    peakSinceResetMs = peakSinceClear,
)
