// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.DisplayInfo
import com.timkrest.framehud.FrameHistory
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameHudEvent
import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.Incident
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ThermalLevel
import com.timkrest.framehud.withSession
import kotlinx.coroutines.flow.StateFlow

@WorkerThread
internal class FrameAggregator(
    private var config: FrameHudConfig,
    private val clock: MetricsClock,
    isEmulator: Boolean,
) {

    private val frameWindow = FrameWindow(config.metricsSampleWindowFrames)

    private val accumulators = IntervalAccumulators(isEmulator, config.frameBudgetsMs)

    private val worstFrames = WorstFrames(WORST_FRAME_CAPACITY)

    private val incidents = IncidentRecorder(
        clock = clock,
        isEmulator = isEmulator,
        framesBeforeTrigger = INCIDENT_FRAMES_BEFORE_TRIGGER,
        framesAfterTrigger = INCIDENT_FRAMES_AFTER_TRIGGER,
        keptIncidents = KEPT_INCIDENTS,
    )

    private val metricsReadings = FreezableReading(PerformanceMetrics.EMPTY)

    @get:AnyThread
    val metrics: StateFlow<PerformanceMetrics> = metricsReadings.published

    val liveMetrics: PerformanceMetrics get() = metricsReadings.live

    val screenName: String? get() = accumulators.screenName

    val markName: String? get() = accumulators.markName

    private var lastPublishedMs = 0L
    private var display = DisplayInfo.of(
        refreshRateHz = config.fallbackRefreshRateHz,
        frameBudgetMs = frameBudgetMs(NO_DEADLINE_NS, config.fallbackRefreshRateHz),
    )
    private var isDrainingToIdle = false

    private var hasReportedGpuDuration = false

    fun addFrame(
        screen: String?,
        durationsMs: FloatArray,
        totalDurationNs: Long,
        deadlineNs: Long,
        frameEndNs: Long,
        refreshRateHz: Float,
    ) {
        val frameRefreshRateHz =
            if (refreshRateHz > UNKNOWN_REFRESH_RATE_HZ) refreshRateHz else config.fallbackRefreshRateHz
        val frameBudgetMs = frameBudgetMs(deadlineNs, frameRefreshRateHz)
        val totalMs = durationsMs[FramePhase.TOTAL.ordinal]
        val overrunMs = frameOverrunMs(totalDurationNs, deadlineNs, totalMs, frameBudgetMs)

        accumulators.addFrame(
            fromScreen = screen,
            durationsMs = durationsMs,
            overrunMs = overrunMs,
            refreshRateHz = frameRefreshRateHz,
            frameBudgetMs = frameBudgetMs,
        )
        if (!isMeasuredScreen(screen)) return

        display = displayShowing(refreshRateHz = frameRefreshRateHz, frameBudgetMs = frameBudgetMs)
        val judgedOverrunMs =
            overrunAgainst(accumulators.activeBudgetMs, totalMs = totalMs, displayOverrunMs = overrunMs)
        hasReportedGpuDuration = hasReportedGpuDuration || durationsMs[FramePhase.GPU.ordinal] > 0f
        frameWindow.add(durationsMs = durationsMs, overrunMs = judgedOverrunMs, frameEndNs = frameEndNs)
        worstFrames.add(totalMs = totalMs, endNs = frameEndNs)
        incidents.addFrame(
            durationsMs = durationsMs,
            overrunMs = judgedOverrunMs,
            refreshRateHz = frameRefreshRateHz,
            frameBudgetMs = budgetInForceMs(),
            endNs = frameEndNs,
        )

        isDrainingToIdle = true
        if (isPublishingDue()) publishMetrics()
    }

    fun addDroppedReports(screen: String?, count: Int) {
        accumulators.addDroppedReports(fromScreen = screen, count = count)
        if (isMeasuredScreen(screen)) incidents.addDroppedReports(count)
    }

    fun addThermalLevel(level: ThermalLevel) = accumulators.addThermalLevel(level)

    fun addBattery(sample: BatterySample) = accumulators.addBattery(sample)

    fun onTick() {
        incidents.onTick()
        when {
            !isDrainingToIdle -> refreshLiveSession()
            isPublishingDue() -> publishMetrics()
            else -> metricsReadings.updateLive(currentMetrics())
        }
    }

    private fun refreshLiveSession() {
        metricsReadings.updateLive(metricsReadings.live.withSession(accumulators.sessionStats(clock.nanoTime())))
    }

    @AnyThread
    fun setFrozen(frozen: Boolean) {
        metricsReadings.setFrozen(frozen)
    }

    fun startCollecting(label: String?, atNs: Long) {
        accumulators.startCollecting(label, atNs)
        startWindowOver()
    }

    fun stopCollecting(atNs: Long) {
        accumulators.stopCollecting(atNs)
        incidents.endScreen()
    }

    fun restartScreen(label: String?, atNs: Long): IntervalStats {
        incidents.endScreen()
        val ended = accumulators.restartScreen(label, atNs)
        startWindowOver()
        return ended
    }

    private fun startWindowOver() {
        if (frameWindow.isEmpty) return
        frameWindow.startOverKeepingPeaks()
        publishMetrics()
    }

    fun beginWindow(screen: String, atNs: Long) = accumulators.beginWindow(screen, atNs)

    fun endWindow(screen: String?, atNs: Long) = accumulators.endWindow(screen, atNs)

    fun armIncident(trigger: FrameHudEvent.IncidentTrigger, readings: IncidentReadings) =
        incidents.arm(trigger, readings)

    fun beginMark(name: String, atNs: Long) = accumulators.beginMark(name, atNs)

    fun endMark(atNs: Long): IntervalStats? = accumulators.endMark(atNs)

    fun refreshMetricsIgnoringThrottle(): PerformanceMetrics {
        publishMetrics()
        return liveMetrics
    }

    fun sessionStats(atNs: Long): IntervalStats = accumulators.sessionStats(atNs)

    fun screenStats(atNs: Long): IntervalStats = accumulators.screenStats(atNs)

    fun intervals(atNs: Long): List<IntervalReport> = accumulators.intervals(atNs)

    fun worstFrames(): List<WorstFrames.Frame> = worstFrames.snapshot()

    fun incidents(): List<Incident> = incidents.incidents()

    fun reset(atNs: Long) {
        frameWindow.clear()
        accumulators.clear(atNs)
        worstFrames.clear()
        incidents.clear()
        isDrainingToIdle = false
        lastPublishedMs = 0L
        metricsReadings.reset(
            PerformanceMetrics.of(
                window = FrameWindowStats.of(frameBudgetMs = budgetInForceMs()),
                display = display,
            ),
        )
    }

    fun updateConfig(newConfig: FrameHudConfig) {
        val previousWindowFrames = config.metricsSampleWindowFrames
        config = newConfig
        accumulators.updateBudgets(newConfig.frameBudgetsMs)
        if (newConfig.metricsSampleWindowFrames == previousWindowFrames) return
        frameWindow.resizeTo(newConfig.metricsSampleWindowFrames)
        publishMetrics()
    }

    private fun isPublishingDue(): Boolean =
        clock.elapsedRealtimeMs() - lastPublishedMs >= config.metricsThrottleIntervalMs

    private fun publishMetrics() {
        lastPublishedMs = clock.elapsedRealtimeMs()
        val metrics = currentMetrics()
        metricsReadings.update(metrics)
        if (metrics.window.fps == 0) isDrainingToIdle = false
    }

    private fun currentMetrics(): PerformanceMetrics {
        val nowNs = clock.nanoTime()
        val history = frameWindow.history()
        val judgedBudgetMs = history.latestBudgetMs() ?: budgetInForceMs()
        return PerformanceMetrics.of(
            phases = frameWindow.phases(hasReportedGpuDuration),
            window = FrameWindowStats.of(
                fps = frameWindow.fps(nowNs),
                jankPercent = frameWindow.jankPercent(),
                p95FrameMs = frameWindow.totalPercentile(P95),
                worstFrameMs = frameWindow.worstTotalMs(),
                frameBudgetMs = judgedBudgetMs,
                frames = history,
            ),
            session = accumulators.sessionStats(nowNs),
            display = display,
        )
    }

    private fun budgetInForceMs(): Float = accumulators.activeBudgetMs ?: display.frameBudgetMs

    private fun isMeasuredScreen(screen: String?): Boolean = screen == accumulators.screenName

    private fun frameOverrunMs(
        totalDurationNs: Long,
        deadlineNs: Long,
        totalDurationMs: Float,
        frameBudgetMs: Float,
    ): Float = if (deadlineNs > NO_DEADLINE_NS) {
        (totalDurationNs - deadlineNs) / NS_PER_MS
    } else {
        totalDurationMs - frameBudgetMs
    }

    private fun displayShowing(refreshRateHz: Float, frameBudgetMs: Float): DisplayInfo =
        display.takeIf { it.refreshRateHz == refreshRateHz && it.frameBudgetMs == frameBudgetMs }
            ?: DisplayInfo.of(refreshRateHz = refreshRateHz, frameBudgetMs = frameBudgetMs)
}

private const val WORST_FRAME_CAPACITY = 10

private const val INCIDENT_FRAMES_BEFORE_TRIGGER = 60

private const val INCIDENT_FRAMES_AFTER_TRIGGER = 30

private const val KEPT_INCIDENTS = 20

private fun FrameHistory.latestBudgetMs(): Float? = if (size == 0) null else budgetMsAt(size - 1)
