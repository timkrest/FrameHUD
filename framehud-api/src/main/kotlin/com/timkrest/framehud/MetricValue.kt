// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable
import kotlin.math.max

@Immutable
@ConsistentCopyVisibility
public data class MetricValue private constructor(
    val currentMs: Float,
    val averageMs: Float,
    val peakMs: Float?,
) {
    public companion object {
        public val ZERO: MetricValue = of()

        @InternalFrameHudApi
        public fun of(currentMs: Float = 0f, averageMs: Float = 0f, peakMs: Float? = null): MetricValue =
            MetricValue(currentMs = currentMs, averageMs = averageMs, peakMs = peakMs)
    }
}

internal operator fun MetricValue.plus(other: MetricValue): MetricValue = MetricValue.of(
    currentMs = currentMs + other.currentMs,
    averageMs = averageMs + other.averageMs,
    peakMs = null,
)

internal operator fun MetricValue.minus(other: MetricValue): MetricValue = MetricValue.of(
    currentMs = (currentMs - other.currentMs).coerceAtLeast(0f),
    averageMs = (averageMs - other.averageMs).coerceAtLeast(0f),
    peakMs = null,
)

internal fun longerOf(first: MetricValue, second: MetricValue): MetricValue = MetricValue.of(
    currentMs = max(first.currentMs, second.currentMs),
    averageMs = max(first.averageMs, second.averageMs),
    peakMs = null,
)
