// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable
import com.timkrest.framehud.internal.PERCENT
import com.timkrest.framehud.internal.changeSummary
import com.timkrest.framehud.internal.format
import com.timkrest.framehud.internal.label
import com.timkrest.framehud.internal.reason

@Immutable
@ConsistentCopyVisibility
public data class MetricDelta private constructor(
    val metric: BaselineMetric,
    val baselineMedian: Float,
    val noise: Float,
    val baselineRuns: Int,
    val current: Float,
) {
    public val change: Float = current - baselineMedian

    public val changePercent: Float? = if (baselineMedian == 0f) null else change / baselineMedian * PERCENT

    public val summary: String
        get() = "${metric.label()} ${metric.format(current)} against a median of ${metric.format(baselineMedian)}, " +
            "${changeSummary()}, noise ${metric.format(noise)} over $baselineRuns baseline run(s)"

    internal companion object {
        fun of(metric: BaselineMetric, baseline: BaselineValues, current: Float): MetricDelta = MetricDelta(
            metric = metric,
            baselineMedian = baseline.median,
            noise = baseline.noise,
            baselineRuns = baseline.runs,
            current = current,
        )
    }
}

@Immutable
@ConsistentCopyVisibility
public data class PhaseDelta private constructor(
    val phase: FramePhase,
    val baselineMs: Float,
    val currentMs: Float,
) {
    public val changeMs: Float = currentMs - baselineMs

    internal companion object {
        fun of(phase: FramePhase, baselineMs: Float, currentMs: Float): PhaseDelta =
            PhaseDelta(phase = phase, baselineMs = baselineMs, currentMs = currentMs)
    }
}

public enum class ComparisonGap {
    BASELINE_HAS_NONE,
    RUN_UNTRUSTED,
    OTHER_FRAME_BUDGET,
}

@Immutable
@ConsistentCopyVisibility
public data class UncomparedMetric private constructor(
    val metric: BaselineMetric,
    val gap: ComparisonGap,
    val baselineRuns: Int,
) {
    public val summary: String get() = "${metric.label()} ${gap.reason()}"

    internal companion object {
        fun of(metric: BaselineMetric, gap: ComparisonGap, baselineRuns: Int): UncomparedMetric =
            UncomparedMetric(metric = metric, gap = gap, baselineRuns = baselineRuns)
    }
}

@Immutable
@ConsistentCopyVisibility
public data class IntervalComparison private constructor(
    val id: IntervalId,
    val currentFrames: Int,
    val metrics: List<MetricDelta>,
    val uncompared: List<UncomparedMetric>,
    val phases: List<PhaseDelta>,
) {
    public val grownPhases: List<PhaseDelta> =
        phases.filter { it.changeMs > 0f }.sortedByDescending { it.changeMs }

    public fun delta(metric: BaselineMetric): MetricDelta? = metrics.firstOrNull { it.metric == metric }

    public fun gap(metric: BaselineMetric): ComparisonGap? = uncompared.firstOrNull { it.metric == metric }?.gap

    internal companion object {
        fun of(
            id: IntervalId,
            currentFrames: Int,
            metrics: List<MetricDelta>,
            uncompared: List<UncomparedMetric>,
            phases: List<PhaseDelta>,
        ): IntervalComparison = IntervalComparison(
            id = id,
            currentFrames = currentFrames,
            metrics = metrics,
            uncompared = uncompared,
            phases = phases,
        )
    }
}

public sealed interface BaselineComparison {

    @Immutable
    @ConsistentCopyVisibility
    public data class Compared private constructor(val intervals: List<IntervalComparison>) : BaselineComparison {
        public fun interval(id: IntervalId): IntervalComparison? = intervals.firstOrNull { it.id == id }

        public companion object {
            @InternalFrameHudApi
            public fun of(intervals: List<IntervalComparison>): Compared = Compared(intervals = intervals)
        }
    }

    @Immutable
    @ConsistentCopyVisibility
    public data class OtherEnvironment private constructor(
        val recorded: BaselineEnvironment,
        val current: BaselineEnvironment,
    ) : BaselineComparison {
        public companion object {
            @InternalFrameHudApi
            public fun of(recorded: BaselineEnvironment, current: BaselineEnvironment): OtherEnvironment =
                OtherEnvironment(recorded = recorded, current = current)
        }
    }

    public data object NoBaseline : BaselineComparison
}
