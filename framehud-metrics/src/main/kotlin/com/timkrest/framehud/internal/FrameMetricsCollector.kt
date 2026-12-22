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
    private val windows: MeasuredWindows,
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

    private val usableWatch = UsableFrameWatch<Window>(clock)

    @MainThread
    fun expectScreen(window: Window, screen: String?, start: ScreenStart?) {
        firstFrameWatch.forget()
        if (start != null && start.precedesCreation) expectFirstFrame(window, creation = start)
        usableWatch.expectScreen(window = window, screen = screen, start = start ?: ScreenStart(clock.nanoTime()))
    }

    private fun expectFirstFrame(window: Window, creation: ScreenStart) {
        firstFrameWatch.expect(window, creation)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        window.decorView.viewTreeObserver.registerFrameCommitCallback {
            firstFrameWatch.onFrameCommitted(creation, originOnScreen())
        }
    }

    @AnyThread
    fun restartScreen(screen: String?) {
        usableWatch.restartScreen(screen)
    }

    @AnyThread
    fun committedFirstFrame(): FirstFrame? = firstFrameWatch.committed()

    @AnyThread
    fun forgetScreen() {
        firstFrameWatch.forget()
        usableWatch.forgetScreen()
    }

    @AnyThread
    fun reportUsable(start: ScreenStart?) {
        usableWatch.reportUsable(start)
    }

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
            val screen = measured.screen
            aggregator.addDroppedReports(screen = screen, count = dropCountSinceLastInvocation)
            val frameEndNs = frameEndTimestampNs(frameMetrics)
            val isFirstDraw = frameMetrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 0L
            if (isFirstDraw) firstFrameWatch.reported(window, frameEndNs)?.let(onFirstFrame)
            val usable = usableWatch.onFrame(window = window, frameEndNs = frameEndNs)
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

    private fun refreshRateHzOf(measured: MeasuredWindows.Measured): Float {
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
