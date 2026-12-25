// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.shared

import android.app.Activity
import androidx.test.core.app.ActivityScenario
import com.timkrest.framehud.FrameHud
import kotlin.test.fail

internal fun ActivityScenario<out Activity>.drawRunWithoutDroppedReports(frames: Int) {
    repeat(MAX_RUNS) {
        FrameHud.reset()
        drawFrames(frames)
        if (await { FrameHud.sessionStats() }?.droppedReports == 0) return
    }
    fail("the system dropped FrameMetrics reports in $MAX_RUNS runs in a row")
}

private const val MAX_RUNS = 5
