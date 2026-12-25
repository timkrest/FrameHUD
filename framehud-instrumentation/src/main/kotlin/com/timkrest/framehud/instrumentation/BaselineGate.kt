// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import com.timkrest.framehud.BaselineComparison
import com.timkrest.framehud.BaselineMetric
import com.timkrest.framehud.ComparisonGap
import com.timkrest.framehud.IntervalComparison
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.MetricDelta
import com.timkrest.framehud.confidenceAgainstBaseline
import com.timkrest.framehud.internal.PERCENT
import com.timkrest.framehud.internal.grewTheMost
import com.timkrest.framehud.internal.label

internal fun BaselineThresholds.verdict(
    tag: String,
    comparison: BaselineComparison,
    report: IntervalReport,
): GateVerdict = when (comparison) {
    is BaselineComparison.OtherEnvironment -> GateVerdict.Inconclusive(
        "$tag: inconclusive - the baseline was recorded on ${comparison.recorded.label}, " +
            "this run measured ${comparison.current.label}",
    )

    BaselineComparison.NoBaseline ->
        GateVerdict.NothingToCompare("$tag: no baseline on this device yet, nothing to compare against")

    is BaselineComparison.Compared -> comparison.interval(report.id)
        ?.let { interval -> intervalVerdict(tag, interval, report) }
        ?: GateVerdict.NothingToCompare("$tag: the baseline holds no ${report.id.label} yet, nothing to compare against")
}

private fun BaselineThresholds.intervalVerdict(
    tag: String,
    interval: IntervalComparison,
    report: IntervalReport,
): GateVerdict = gateVerdict(
    tag = tag,
    checks = metrics.map { metric -> checkOf(metric, interval) },
    confidence = report.confidenceAgainstBaseline,
    tail = "over ${interval.currentFrames} frames${interval.blame()}",
)

private fun BaselineThresholds.checkOf(metric: BaselineMetric, interval: IntervalComparison): GateCheck {
    val delta = interval.delta(metric)
    val left = interval.uncompared.firstOrNull { it.metric == metric }
    val runs = delta?.baselineRuns ?: left?.baselineRuns ?: 0
    if (runs < minBaselineRuns) {
        val underThisBudget = if (left?.gap == ComparisonGap.OTHER_FRAME_BUDGET) " under this frame budget" else ""
        return GateCheck.TooFewRuns(
            metric.figure,
            "${metric.label()} has $runs of $minBaselineRuns baseline runs$underThisBudget",
        )
    }
    return GateCheck.Measured(metric.figure, delta?.takeIf { it.isRegression(maxRelativeIncreasePercent) }?.summary)
}

private fun IntervalComparison.blame(): String {
    val grown = grownPhases.firstOrNull() ?: return ""
    return "; ${grown.grewTheMost()}"
}

private fun MetricDelta.isRegression(maxRelativeIncreasePercent: Float): Boolean {
    val allowedShare = baselineMedian * (maxRelativeIncreasePercent / PERCENT)
    return change > maxOf(allowedShare, metric.smallestChangeThatMatters(), noise * NOISE_MULTIPLIER)
}

private fun BaselineMetric.smallestChangeThatMatters(): Float = when (this) {
    BaselineMetric.P50_MS, BaselineMetric.P95_MS, BaselineMetric.P99_MS -> FRAME_TIME_FLOOR_MS
    BaselineMetric.JANK_PERCENT -> JANK_FLOOR_PERCENTAGE_POINTS
    BaselineMetric.LOST_TIME_MS_PER_FRAME -> LOST_TIME_FLOOR_MS_PER_FRAME
    BaselineMetric.FROZEN_PERCENT -> 0f
}

private const val NOISE_MULTIPLIER = 3.5f

private const val FRAME_TIME_FLOOR_MS = 0.5f

private const val JANK_FLOOR_PERCENTAGE_POINTS = 0.5f

private const val LOST_TIME_FLOOR_MS_PER_FRAME = 0.1f
