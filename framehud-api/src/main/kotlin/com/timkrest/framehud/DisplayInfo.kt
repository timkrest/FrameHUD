// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable
import com.timkrest.framehud.internal.MS_PER_SECOND
import kotlin.math.min

@Immutable
@ConsistentCopyVisibility
public data class DisplayInfo private constructor(
    val refreshRateHz: Float,
    val frameBudgetMs: Float,
) {
    init {
        require(refreshRateHz > 0f) { "refreshRateHz must be positive, was $refreshRateHz" }
        require(frameBudgetMs > 0f) { "frameBudgetMs must be positive, was $frameBudgetMs" }
    }

    @InternalFrameHudApi
    public val frameRateAskedOfTheAppHz: Float
        get() = min(refreshRateHz, MS_PER_SECOND / frameBudgetMs)

    public companion object {
        public const val DEFAULT_REFRESH_RATE_HZ: Float = 60f

        public val DEFAULT: DisplayInfo = of()

        @InternalFrameHudApi
        public fun of(
            refreshRateHz: Float = DEFAULT_REFRESH_RATE_HZ,
            frameBudgetMs: Float = MS_PER_SECOND / DEFAULT_REFRESH_RATE_HZ,
        ): DisplayInfo = DisplayInfo(refreshRateHz = refreshRateHz, frameBudgetMs = frameBudgetMs)
    }
}
