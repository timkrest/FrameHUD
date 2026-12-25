// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.FrameHistory
import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.FramePhases
import com.timkrest.framehud.MetricValue
import com.timkrest.framehud.PhaseAverages

internal class FrameWindow(size: Int) {

    private val phaseRings = PhaseRings(size)
    private val budgets = RingBuffer(size)
    private val overruns = RingBuffer(size)
    private val timestamps = FrameTimestamps(capacity = MAX_TRACKED_REFRESH_RATE_HZ)
    private var hasReportedGpuDuration = false

    val isEmpty: Boolean get() = overruns.size == 0

    fun add(durationsMs: FloatArray, frameBudgetMs: Float, frameEndNs: Long) {
        hasReportedGpuDuration = hasReportedGpuDuration || durationsMs[FramePhase.GPU.ordinal] > 0f
        phaseRings.add(durationsMs)
        budgets.add(frameBudgetMs)
        overruns.add(durationsMs[FramePhase.TOTAL.ordinal] - frameBudgetMs)
        timestamps.add(frameEndNs)
    }

    private fun metricValue(phase: FramePhase): MetricValue = phaseRings[phase].toMetricValue()

    fun phases(): FramePhases = FramePhases.of(
        unknownDelay = metricValue(FramePhase.UNKNOWN_DELAY),
        input = metricValue(FramePhase.INPUT),
        animation = metricValue(FramePhase.ANIMATION),
        layout = metricValue(FramePhase.LAYOUT),
        draw = metricValue(FramePhase.DRAW),
        sync = metricValue(FramePhase.SYNC),
        commandIssue = metricValue(FramePhase.COMMAND_ISSUE),
        swapBuffers = metricValue(FramePhase.SWAP_BUFFERS),
        gpu = if (hasReportedGpuDuration) metricValue(FramePhase.GPU) else null,
        total = metricValue(FramePhase.TOTAL),
        overrun = overruns.toMetricValue(),
    )

    fun lateFrames(): Int = (0 until overruns.size).count(::isLate)

    fun jankPercent(): Float = if (isEmpty) 0f else lateFrames() * PERCENT / overruns.size

    fun lateFramePhases(): PhaseAverages {
        val late = (0 until overruns.size).filter(::isLate)
        if (late.isEmpty()) return PhaseAverages.EMPTY
        return PhaseAverages.of { phase ->
            if (phase == FramePhase.GPU && !hasReportedGpuDuration) {
                null
            } else {
                (late.sumOf { phaseRings[phase][it].toDouble() } / late.size).toFloat()
            }
        }
    }

    private fun isLate(index: Int): Boolean = overruns[index] > 0f

    fun fps(nowNs: Long): Int = timestamps.countSince(nowNs - NS_PER_SECOND)

    fun totalPercentile(percent: Float): Float = phaseRings[FramePhase.TOTAL].percentile(percent)

    fun worstTotalMs(): Float = phaseRings[FramePhase.TOTAL].windowMax()

    fun history(): FrameHistory =
        FrameHistory.of(totalsMs = phaseRings[FramePhase.TOTAL].snapshot(), budgetsMs = budgets.snapshot())

    fun resizeTo(size: Int) {
        phaseRings.resizeTo(size)
        budgets.resizeTo(size)
        overruns.resizeTo(size)
        timestamps.clear()
    }

    fun startOverKeepingPeaks() {
        phaseRings.clearKeepingPeaks()
        budgets.clearKeepingPeak()
        overruns.clearKeepingPeak()
    }

    fun clear() {
        phaseRings.clear()
        budgets.clear()
        overruns.clear()
        timestamps.clear()
    }

    private companion object {
        const val MAX_TRACKED_REFRESH_RATE_HZ = 360
    }
}
