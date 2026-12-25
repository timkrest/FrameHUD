// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable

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
