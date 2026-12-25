// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import android.os.Build
import androidx.compose.runtime.Immutable
import com.timkrest.framehud.internal.PERCENT
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
public data class BaselineEnvironment(
    val manufacturer: String,
    val model: String,
    val apiLevel: Int,
) {
    init {
        require(apiLevel >= 1) { "An API level must be positive, got $apiLevel" }
    }

    public val label: String get() = "$manufacturer $model, API $apiLevel"

    public companion object {
        public fun current(): BaselineEnvironment = BaselineEnvironment(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            apiLevel = Build.VERSION.SDK_INT,
        )
    }
}

public sealed interface BudgetClass {

    @ConsistentCopyVisibility
    public data class SharedBudget internal constructor(val roundedMs: Int) : BudgetClass {
        init {
            require(roundedMs >= 0) { "A frame budget must not be negative, got $roundedMs ms" }
        }
    }

    public data object OwnDeadlines : BudgetClass

    public companion object {
        public fun of(frameBudgetMs: Float?): BudgetClass =
            if (frameBudgetMs == null) OwnDeadlines else SharedBudget(frameBudgetMs.roundToInt())
    }
}

@Immutable
public data class BaselineValues(val oldestFirst: List<Float>) {

    public constructor(vararg oldestFirst: Float) : this(oldestFirst.toList())

    init {
        require(oldestFirst.size in 1..MAX_RUNS) {
            "A baseline remembers from 1 to $MAX_RUNS runs, got ${oldestFirst.size}"
        }
        require(oldestFirst.all { it.isFinite() && it >= 0f }) {
            "A baseline holds finite values of zero or more, got $oldestFirst"
        }
    }

    public val runs: Int get() = oldestFirst.size

    public val median: Float = oldestFirst.median()

    public val noise: Float = NORMAL_DEVIATIONS_PER_MEDIAN_DEVIATION * oldestFirst.map { abs(it - median) }.median()

    internal fun followedBy(value: Float): BaselineValues = BaselineValues((oldestFirst + value).takeLast(MAX_RUNS))

    public companion object {
        public const val MAX_RUNS: Int = 10
    }
}

@Immutable
public data class BaselineEntry(
    val metrics: Map<BaselineMetric, BaselineValues> = emptyMap(),
    val budgetMetrics: Map<BudgetClass, Map<BaselineMetric, BaselineValues>> = emptyMap(),
    val phases: Map<FramePhase, BaselineValues> = emptyMap(),
) {
    init {
        require(metrics.keys.none { it.isJudgedByBudget }) {
            "Jank and lost time belong to the budget that judged them, got ${metrics.keys}"
        }
        require(budgetMetrics.values.all { judged -> judged.keys.all { it.isJudgedByBudget } }) {
            "Only jank and lost time depend on a budget, got ${budgetMetrics.values.flatMap { it.keys }}"
        }
    }

    public val mostRuns: Int
        get() = (budgetMetrics.values.flatMap { it.values } + metrics.values + phases.values).maxOfOrNull { it.runs } ?: 0

    public operator fun get(metric: BaselineMetric, budget: BudgetClass): BaselineValues? =
        if (metric.isJudgedByBudget) budgetMetrics[budget]?.get(metric) else metrics[metric]

    internal fun followedBy(run: IntervalReport): BaselineEntry {
        val (budgeted, independent) = BaselineMetric.entries.partition { it.isJudgedByBudget }
        val budget = run.budgetClass
        val judged = budgetMetrics[budget].orEmpty().followedBy(budgeted, run::cleanValue)
        return BaselineEntry(
            metrics = metrics.followedBy(independent, run::cleanValue),
            budgetMetrics = if (judged.isEmpty()) budgetMetrics else budgetMetrics + (budget to judged),
            phases = phases.followedBy(FramePhase.entries, run::cleanPhaseMs),
        )
    }

    internal fun compareWith(run: IntervalReport): IntervalComparison {
        val deltas = mutableListOf<MetricDelta>()
        val gaps = mutableListOf<UncomparedMetric>()
        for (metric in BaselineMetric.entries) {
            val baseline = this[metric, run.budgetClass]
            val current = run.cleanValue(metric)
            when {
                baseline == null -> gaps += UncomparedMetric.of(metric, gapWithoutValues(metric), baselineRuns = 0)
                current == null -> gaps += UncomparedMetric.of(metric, ComparisonGap.RUN_UNTRUSTED, baseline.runs)
                else -> deltas += MetricDelta.of(metric = metric, baseline = baseline, current = current)
            }
        }
        return IntervalComparison.of(
            id = run.id,
            currentFrames = run.stats.frames,
            metrics = deltas,
            uncompared = gaps,
            phases = FramePhase.entries.mapNotNull { phase ->
                val baseline = phases[phase] ?: return@mapNotNull null
                val current = run.cleanPhaseMs(phase) ?: return@mapNotNull null
                PhaseDelta.of(phase = phase, baseline = baseline, currentMs = current)
            },
        )
    }

    private fun gapWithoutValues(metric: BaselineMetric): ComparisonGap =
        if (budgetMetrics.values.any { metric in it }) {
            ComparisonGap.OTHER_FRAME_BUDGET
        } else {
            ComparisonGap.BASELINE_HAS_NONE
        }
}

@Immutable
public data class Baseline(
    val environment: BaselineEnvironment,
    val entries: Map<IntervalId, BaselineEntry>,
) {

    public fun updatedWith(environment: BaselineEnvironment, intervals: List<IntervalReport>): Baseline {
        val kept = if (environment == this.environment) entries else emptyMap()
        val updated = intervals.filter { it.stats.frames >= ConfidenceIssue.ShortSample.MIN_FRAMES_P50 }
            .associate { run -> run.id to (kept[run.id] ?: BaselineEntry()).followedBy(run) }
            .filterValues { it.mostRuns > 0 }
        return Baseline(environment = environment, entries = kept + updated)
    }

    public fun compare(environment: BaselineEnvironment, intervals: List<IntervalReport>): BaselineComparison {
        if (environment != this.environment) {
            return BaselineComparison.OtherEnvironment.of(recorded = this.environment, current = environment)
        }
        return BaselineComparison.Compared.of(
            intervals.filter { it.stats.frames > 0 }.mapNotNull { run -> entries[run.id]?.compareWith(run) },
        )
    }
}

private const val NORMAL_DEVIATIONS_PER_MEDIAN_DEVIATION = 1.4826f

private fun List<Float>.median(): Float {
    val sorted = sorted()
    val middle = size / 2
    return if (size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}

private fun <K> Map<K, BaselineValues>.followedBy(measured: List<K>, valueOf: (K) -> Float?): Map<K, BaselineValues> =
    this + measured.mapNotNull { key ->
        val value = valueOf(key) ?: return@mapNotNull null
        key to (this[key]?.followedBy(value) ?: BaselineValues(value))
    }

private val BaselineMetric.isJudgedByBudget: Boolean
    get() = this == BaselineMetric.JANK_PERCENT || this == BaselineMetric.LOST_TIME_MS_PER_FRAME

private val IntervalReport.budgetClass: BudgetClass get() = BudgetClass.of(frameBudgetMs)

private fun IntervalReport.cleanValue(metric: BaselineMetric): Float? = when (metric) {
    BaselineMetric.P50_MS -> stats.p50FrameMs
    BaselineMetric.P95_MS -> stats.p95FrameMs
    BaselineMetric.P99_MS -> stats.p99FrameMs
    BaselineMetric.JANK_PERCENT -> stats.jankPercent
    BaselineMetric.LOST_TIME_MS_PER_FRAME -> stats.lostTimeMsPerFrame
    BaselineMetric.FROZEN_PERCENT -> stats.frozenFrames * PERCENT / stats.frames
}.takeIf { confidenceAgainstBaseline.issuesAffecting(metric.figure).isEmpty() }

private fun IntervalReport.cleanPhaseMs(phase: FramePhase): Float? {
    val figure = phase.figureUnlessTotal() ?: return null
    return stats.phases[phase]?.takeIf { confidenceAgainstBaseline.issuesAffecting(figure).isEmpty() }
}

@InternalFrameHudApi
public val IntervalReport.confidenceAgainstBaseline: MeasurementConfidence
    get() {
        val budgetClassSeparatesRates = stats.confidence.issues.filterNot { it is ConfidenceIssue.RefreshRateChanged }
        return MeasurementConfidence.of(budgetClassSeparatesRates)
    }

private fun FramePhase.figureUnlessTotal(): IntervalFigure? = when (this) {
    FramePhase.UNKNOWN_DELAY,
    FramePhase.INPUT,
    FramePhase.ANIMATION,
    FramePhase.LAYOUT,
    FramePhase.DRAW,
    -> IntervalFigure.UI_THREAD_PHASES

    FramePhase.SYNC,
    FramePhase.COMMAND_ISSUE,
    FramePhase.SWAP_BUFFERS,
    FramePhase.GPU,
    -> IntervalFigure.RENDER_PHASES

    FramePhase.TOTAL -> null
}
