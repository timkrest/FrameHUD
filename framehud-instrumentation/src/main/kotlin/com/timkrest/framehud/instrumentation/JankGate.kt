// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import com.timkrest.framehud.IntervalFigure
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.MeasurementConfidence
import com.timkrest.framehud.internal.formatInvariant
import org.junit.AssumptionViolatedException

public enum class OnInconclusive {
    FAIL,
    WARN,
    SKIP,
}

internal sealed interface GateVerdict {
    data object Pass : GateVerdict
    data class Fail(val message: String) : GateVerdict
    data class Inconclusive(val message: String) : GateVerdict
    data class NothingToCompare(val message: String) : GateVerdict
}

internal fun List<GateVerdict>.throwOrWarn(onInconclusive: OnInconclusive, warn: (String) -> Unit) {
    val failures = filterIsInstance<GateVerdict.Fail>()
    if (failures.isNotEmpty()) throw AssertionError(failures.joinToString("\n") { it.message })
    val inconclusiveLast = sortedBy { it is GateVerdict.Inconclusive }
    inconclusiveLast.forEach { it.throwOrWarn(onInconclusive, warn) }
}

private fun GateVerdict.throwOrWarn(onInconclusive: OnInconclusive, warn: (String) -> Unit) {
    when (this) {
        GateVerdict.Pass -> Unit
        is GateVerdict.NothingToCompare -> warn(message)
        is GateVerdict.Fail -> throw AssertionError(message)
        is GateVerdict.Inconclusive -> when (onInconclusive) {
            OnInconclusive.FAIL -> throw AssertionError(message)
            OnInconclusive.WARN -> warn(message)
            OnInconclusive.SKIP -> throw AssumptionViolatedException(message)
        }
    }
}

internal fun JankThresholds.verdict(tag: String, stats: IntervalStats): GateVerdict = gateVerdict(
    tag = tag,
    checks = thresholdChecks(stats),
    confidence = stats.confidence,
    tail = "over ${stats.frames} frames",
)

internal sealed interface GateCheck {

    val figure: IntervalFigure

    data class Measured(override val figure: IntervalFigure, val violationMessage: String?) : GateCheck

    data class TooFewRuns(override val figure: IntervalFigure, val reason: String) : GateCheck
}

internal fun gateVerdict(
    tag: String,
    checks: List<GateCheck>,
    confidence: MeasurementConfidence,
    tail: String,
): GateVerdict {
    val (tainted, trusted) = checks.filterIsInstance<GateCheck.Measured>()
        .partition { confidence.issuesAffecting(it.figure).isNotEmpty() }

    val tooFewRuns = checks.filterIsInstance<GateCheck.TooFewRuns>().joinToString("; ") { it.reason }
    val notJudged = if (tooFewRuns.isEmpty()) "" else "; not judged: $tooFewRuns"

    val trustedViolations = trusted.mapNotNull { it.violationMessage }
    if (trustedViolations.isNotEmpty()) {
        return GateVerdict.Fail("$tag: ${trustedViolations.joinToString("; ")} $tail$notJudged")
    }

    val doubts = tainted.flatMap { confidence.issuesAffecting(it.figure) }.distinct().map { it.summary }
    if (doubts.isEmpty()) {
        return if (tooFewRuns.isEmpty()) GateVerdict.Pass else GateVerdict.NothingToCompare("$tag: $tooFewRuns")
    }

    val taintedViolations = tainted.mapNotNull { it.violationMessage }
    val doubted = doubts.joinToString("; ")
    val reason = if (taintedViolations.isEmpty()) doubted else "${taintedViolations.joinToString("; ")}, but $doubted"
    return GateVerdict.Inconclusive("$tag: inconclusive - $reason $tail$notJudged")
}

private fun JankThresholds.thresholdChecks(stats: IntervalStats): List<GateCheck> = listOfNotNull(
    limitCheck(IntervalFigure.JANK_PERCENT, stats.jankPercent, maxJankPercent, "jank %.1f%% over %.1f%%"),
    frozenFramesCheck(stats.frozenFrames),
    limitCheck(IntervalFigure.P95, stats.p95FrameMs, maxP95FrameMs, "p95 %.1f ms over %.1f ms"),
    limitCheck(IntervalFigure.LOST_TIME, stats.lostTimeMs, maxLostTimeMs, "lost time %.1f ms over %.1f ms"),
)

private fun JankThresholds.frozenFramesCheck(frozenFrames: Int): GateCheck.Measured? {
    if (maxFrozenFrames == Int.MAX_VALUE) return null
    return GateCheck.Measured(
        figure = IntervalFigure.FROZEN_FRAMES,
        violationMessage = "$frozenFrames frozen frame(s), allowed $maxFrozenFrames"
            .takeIf { frozenFrames > maxFrozenFrames },
    )
}

private fun limitCheck(figure: IntervalFigure, value: Float, limit: Float, violation: String): GateCheck.Measured? {
    if (!limit.isFinite()) return null
    return GateCheck.Measured(figure, formatInvariant(violation, value, limit).takeIf { value > limit })
}
