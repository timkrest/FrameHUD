// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.FramePhase

internal fun phaseDurationsMs(totalMs: Float, layoutMs: Float = 0f, unknownDelayMs: Float = 0f): FloatArray =
    FloatArray(FramePhase.entries.size).also {
        it[FramePhase.TOTAL.ordinal] = totalMs
        it[FramePhase.LAYOUT.ordinal] = layoutMs
        it[FramePhase.UNKNOWN_DELAY.ordinal] = unknownDelayMs
    }
