// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.BaselineValues

public data class BaselineThresholds(
    val maxRelativeIncreasePercent: Float = 10f,
    val minBaselineRuns: Int = 5,
    val metrics: Set<BaselineMetric> = setOf(
        BaselineMetric.P95_MS,
        BaselineMetric.JANK_PERCENT,
        BaselineMetric.LOST_TIME_MS_PER_FRAME,
    ),
) {
    init {
        require(maxRelativeIncreasePercent >= 0f) {
            "maxRelativeIncreasePercent must be zero or more, got $maxRelativeIncreasePercent"
        }
        require(minBaselineRuns in 1..BaselineValues.MAX_RUNS) {
            "A baseline remembers ${BaselineValues.MAX_RUNS} runs, so minBaselineRuns is 1..${BaselineValues.MAX_RUNS}, " +
                "got $minBaselineRuns"
        }
        require(metrics.isNotEmpty()) { "A baseline check needs a metric to compare" }
    }
}
