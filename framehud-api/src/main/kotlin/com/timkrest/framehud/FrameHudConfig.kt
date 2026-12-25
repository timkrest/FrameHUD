// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

public data class FrameHudConfig(
    val enabled: Boolean = true,
    val overlayMode: OverlayMode = OverlayMode.PREFER_SYSTEM,
    val eventListeners: List<FrameHudEventListener> = listOf(LogcatEventListener),
    val metricsSampleWindowFrames: Int = DEFAULT_METRICS_SAMPLE_WINDOW_FRAMES,
    val metricsThrottleIntervalMs: Long = DEFAULT_METRICS_THROTTLE_INTERVAL_MS,
    val fallbackRefreshRateHz: Float = DisplayInfo.DEFAULT_REFRESH_RATE_HZ,
    val metricsThreadName: String = DEFAULT_METRICS_THREAD_NAME,
    val frameBudgetsMs: Map<IntervalId, Float> = emptyMap(),
    val perfettoTrigger: String? = null,
    val keptRuns: Int = 0,
    val nameScreensByFragment: Boolean = true,
) {
    init {
        require(metricsSampleWindowFrames > 0) {
            "metricsSampleWindowFrames must be positive, was $metricsSampleWindowFrames"
        }
        require(metricsThrottleIntervalMs >= 0L) {
            "metricsThrottleIntervalMs must not be negative, was $metricsThrottleIntervalMs"
        }
        require(fallbackRefreshRateHz.isFinite() && fallbackRefreshRateHz > 0f) {
            "fallbackRefreshRateHz must be finite and positive, was $fallbackRefreshRateHz"
        }
        require(frameBudgetsMs.values.all { it.isFinite() && it > 0f }) {
            "A frame budget must be positive, got $frameBudgetsMs"
        }
        require(perfettoTrigger == null || perfettoTrigger.isNotBlank()) {
            "A Perfetto trigger must be named, or left null"
        }
        require(keptRuns >= 0) { "keptRuns must not be negative, was $keptRuns" }
    }

    public companion object {
        public const val DEFAULT_METRICS_THREAD_NAME: String = "framehud-metrics"
        public const val DEFAULT_METRICS_SAMPLE_WINDOW_FRAMES: Int = 120
        public const val DEFAULT_METRICS_THROTTLE_INTERVAL_MS: Long = 400L
    }
}

public enum class OverlayMode {
    PREFER_SYSTEM,
    APP_WINDOW,
    NONE,
}
