// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.BaselineEnvironment
import com.timkrest.framehud.IntervalReport

internal class RunStats(
    val runId: String,
    val environment: BaselineEnvironment,
    val intervals: List<IntervalReport>,
) {
    val hasFrames: Boolean get() = intervals.any { it.stats.frames > 0 }
}
