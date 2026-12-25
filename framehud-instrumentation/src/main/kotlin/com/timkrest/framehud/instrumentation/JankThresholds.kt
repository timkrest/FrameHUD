// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import com.timkrest.framehud.JankSeverity

public data class JankThresholds(
    val maxJankPercent: Float = JankSeverity.WARNING_JANK_PERCENT,
    val maxFrozenFrames: Int = 0,
    val maxP95FrameMs: Float = Float.POSITIVE_INFINITY,
    val maxLostTimeMsPerFrame: Float = Float.POSITIVE_INFINITY,
    val baseline: BaselineThresholds? = null,
) {
    init {
        require(maxJankPercent >= 0f) { "maxJankPercent must be zero or more, got $maxJankPercent" }
        require(maxFrozenFrames >= 0) { "maxFrozenFrames must be zero or more, got $maxFrozenFrames" }
        require(maxP95FrameMs >= 0f) { "maxP95FrameMs must be zero or more, got $maxP95FrameMs" }
        require(maxLostTimeMsPerFrame >= 0f) { "maxLostTimeMsPerFrame must be zero or more, got $maxLostTimeMsPerFrame" }
    }

    public companion object {

        @JvmStatic
        @JvmOverloads
        public fun baselineOnly(baseline: BaselineThresholds = BaselineThresholds()): JankThresholds = JankThresholds(
            maxJankPercent = Float.POSITIVE_INFINITY,
            maxFrozenFrames = Int.MAX_VALUE,
            baseline = baseline,
        )
    }
}
