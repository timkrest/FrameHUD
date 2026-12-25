// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Window
import androidx.annotation.AnyThread
import androidx.annotation.MainThread

@AnyThread
internal class MetricsSampler(
    private val listener: Window.OnFrameMetricsAvailableListener,
    private val tickIntervalMs: Long,
    private val onTick: () -> Unit,
) {

    private val thread = HandlerThread(METRICS_THREAD_NAME, Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val handler = Handler(thread.looper)

    private var tickGeneration = 0

    fun startTicking() {
        handler.post { postTick(++tickGeneration) }
    }

    fun stopTicking() {
        handler.post { tickGeneration++ }
    }

    @MainThread
    fun bind(window: Window) {
        window.addOnFrameMetricsAvailableListener(listener, handler)
    }

    @MainThread
    fun unbind(window: Window) {
        guarded("removing the frame metrics listener") { window.removeOnFrameMetricsAvailableListener(listener) }
    }

    fun post(action: () -> Unit) {
        handler.post { guarded("running a metrics task", action) }
    }

    fun postDelayed(delayMs: Long, action: () -> Unit) {
        handler.postDelayed({ guarded("running a metrics task", action) }, delayMs)
    }

    private fun postTick(generation: Int) {
        handler.postDelayed(
            {
                if (generation != tickGeneration) return@postDelayed
                guarded("sampling metrics", onTick)
                postTick(generation)
            },
            tickIntervalMs,
        )
    }

    companion object {
        const val METRICS_THREAD_NAME = "framehud-metrics"
    }
}
