// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable

@Immutable
@ConsistentCopyVisibility
public data class FrameWindowStats private constructor(
    val fps: Int,
    val lateFrames: Int,
    val jankPercent: Float,
    val p95FrameMs: Float,
    val worstFrameMs: Float,
    val frameBudgetMs: Float,
    val lateFramePhases: PhaseAverages,
    val history: FrameHistory,
) {
    init {
        require(frameBudgetMs > 0f) { "frameBudgetMs must be positive, was $frameBudgetMs" }
    }

    public companion object {
        public val EMPTY: FrameWindowStats = of()

        @InternalFrameHudApi
        public fun of(
            fps: Int = 0,
            lateFrames: Int = 0,
            jankPercent: Float = 0f,
            p95FrameMs: Float = 0f,
            worstFrameMs: Float = 0f,
            frameBudgetMs: Float = DisplayInfo.DEFAULT.frameBudgetMs,
            lateFramePhases: PhaseAverages = PhaseAverages.EMPTY,
            history: FrameHistory = FrameHistory.EMPTY,
        ): FrameWindowStats = FrameWindowStats(
            fps = fps,
            lateFrames = lateFrames,
            jankPercent = jankPercent,
            p95FrameMs = p95FrameMs,
            worstFrameMs = worstFrameMs,
            frameBudgetMs = frameBudgetMs,
            lateFramePhases = lateFramePhases,
            history = history,
        )
    }
}
