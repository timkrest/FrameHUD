// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.Build
import android.view.FrameMetrics
import android.view.Window
import androidx.annotation.AnyThread
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.FramePhase

internal class FrameMetricsCollector(
    private val aggregator: FrameAggregator,
    private val clock: MetricsClock,
    private val windows: MeasuredWindows<Window>,
    private val runBoundariesBefore: (drawStartNs: Long) -> Unit,
    private val originOnScreen: () -> EventOrigin,
    private val onFirstFrame: (FirstFrame) -> Unit,
    private val onUsableFrame: (timeToUsableMs: Float, screen: String?) -> Unit,
) : Window.OnFrameMetricsAvailableListener {

    @field:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.O)
    private val hasApi26FrameMetrics = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    @field:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    private val hasApi31FrameMetrics = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private val scratchDurationsMs = FloatArray(FramePhase.entries.size)

    private val firstFrameWatch = FirstFrameWatch<Window>(clock)

    private val usableWatch = UsableFrameWatch<MeasuredWindows.Measured<Window>>()

    @MainThread
    fun expectFirstFrame(window: Window, creation: ScreenStart) {
        firstFrameWatch.expect(window, creation)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        window.decorView.viewTreeObserver.registerFrameCommitCallback {
            firstFrameWatch.onFrameCommitted(creation, originOnScreen())
        }
    }

    @AnyThread
    fun forgetFirstFrame() = firstFrameWatch.forget()

    @AnyThread
    fun committedFirstFrame(): FirstFrame? = firstFrameWatch.committed()

    @WorkerThread
    fun expectUsable(measured: MeasuredWindows.Measured<Window>, screen: String?, start: ScreenStart) =
        usableWatch.expectScreen(measured, screen, start)

    @WorkerThread
    fun restartUsable(screen: String?, atNs: Long) = usableWatch.restartScreen(screen, atNs)

    @WorkerThread
    fun forgetUsable() = usableWatch.forgetScreen()

    @WorkerThread
    fun reportUsable(atNs: Long, start: ScreenStart?) = usableWatch.reportUsable(atNs, start)

    @WorkerThread
    fun onTick() {
        firstFrameWatch.committedWithoutReport()?.let(onFirstFrame)
    }

    @WorkerThread
    override fun onFrameMetricsAvailable(
        window: Window,
        frameMetrics: FrameMetrics,
        dropCountSinceLastInvocation: Int,
    ) {
        guarded("reading frame metrics") {
            val measured = windows[window] ?: return@guarded
            val frameEndNs = frameEndTimestampNs(frameMetrics)
            val frameStartNs = frameEndNs - frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
            val drawStartNs = frameStartNs + frameMetrics.durationBeforeDrawNs()
            runBoundariesBefore(drawStartNs)
            val screen = (measured.countedOn ?: return@guarded).name
            aggregator.addDroppedReports(screen = screen, count = dropCountSinceLastInvocation)
            if (measured.hasReported(frameStartNs)) return@guarded
            val isFirstDraw = frameMetrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 0L
            if (isFirstDraw) firstFrameWatch.reported(window, frameEndNs)?.let(onFirstFrame)
            val usable = usableWatch.onFrame(window = measured, drawStartNs = drawStartNs, frameEndNs = frameEndNs)
            if (usable != null) onUsableFrame(usable.timeToUsableMs, usable.screen)
            if (isFirstDraw) return@guarded

            frameMetrics.readPhaseDurationsMs(scratchDurationsMs)
            aggregator.addFrame(
                screen = screen,
                durationsMs = scratchDurationsMs,
                totalDurationNs = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION),
                deadlineNs = frameDeadlineNs(frameMetrics),
                frameEndNs = frameEndNs,
                refreshRateHz = refreshRateHzOf(measured),
            )
        }
    }

    private fun frameDeadlineNs(frameMetrics: FrameMetrics): Long =
        if (hasApi31FrameMetrics) frameMetrics.getMetric(FrameMetrics.DEADLINE) else NO_DEADLINE_NS

    private fun refreshRateHzOf(measured: MeasuredWindows.Measured<Window>): Float {
        val refreshRateHz = measured.refreshRate.hz
        return if (refreshRateHz.isFinite() && refreshRateHz > 0f) refreshRateHz else UNKNOWN_REFRESH_RATE_HZ
    }

    private fun frameEndTimestampNs(frameMetrics: FrameMetrics): Long = if (hasApi26FrameMetrics) {
        frameMetrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP) +
            frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
    } else {
        clock.nanoTime()
    }
}

private fun FrameMetrics.durationBeforeDrawNs(): Long =
    getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION) +
        getMetric(FrameMetrics.INPUT_HANDLING_DURATION) +
        getMetric(FrameMetrics.ANIMATION_DURATION) +
        getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION)
