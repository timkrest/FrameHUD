// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.view.Window
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread

@AnyThread
internal class MetricsThread(
    private val listener: Window.OnFrameMetricsAvailableListener,
    private val clock: MetricsClock,
    private val onTick: () -> Unit,
    reportsMayCome: () -> Boolean,
) {

    private val lock = Any()

    @Volatile
    private var sampler: MetricsSampler? = null

    private val boundaries = FrameBoundaries(
        reportsMayCome = reportsMayCome,
        runAfterGrace = { action -> sampler?.postDelayed(REPORT_GRACE_MS, action) },
    )

    val started: MetricsSampler? get() = sampler

    fun start(): MetricsSampler = synchronized(lock) {
        sampler ?: MetricsSampler(listener, TICK_INTERVAL_MS, onTick).also { sampler = it }
    }

    fun atBoundary(action: (atNs: Long) -> Unit) {
        synchronized(lock) { addBoundary(start(), action) }
    }

    fun atBoundaryIfStarted(action: (atNs: Long) -> Unit): Boolean = synchronized(lock) {
        val running = sampler ?: return false
        addBoundary(running, action)
        true
    }

    fun atBoundaryOrHere(action: (atNs: Long) -> Unit) {
        synchronized(lock) {
            val running = sampler ?: return action(clock.nanoTime())
            addBoundary(running, action)
        }
    }

    @WorkerThread
    fun runBoundariesBefore(drawStartNs: Long) = boundaries.beforeFrame(drawStartNs)

    private fun addBoundary(running: MetricsSampler, action: (atNs: Long) -> Unit) {
        val boundary = FrameBoundaries.Boundary(clock.nanoTime(), action)
        boundaries.add(boundary)
        running.post { boundaries.settle(boundary) }
    }

    private companion object {
        const val TICK_INTERVAL_MS = 250L
        const val REPORT_GRACE_MS = FirstFrameWatch.REPORT_FOLLOWS_COMMIT_WITHIN_NS / NS_PER_MS_LONG
    }
}
