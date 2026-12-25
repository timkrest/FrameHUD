// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.instrumentation

import android.util.Log
import com.timkrest.framehud.FrameHud
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.LogcatEventListener
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

public object JankAssertions {

    @JvmStatic
    @JvmOverloads
    public fun assertNoJank(
        tag: String,
        thresholds: JankThresholds = JankThresholds(),
        onInconclusive: OnInconclusive = OnInconclusive.FAIL,
        interval: IntervalId = IntervalId.Session,
    ) {
        val gate = runBlocking { withTimeoutOrNull(STATS_TIMEOUT_MS) { FrameHud.gateStats() } }
            ?: throw AssertionError("$tag: the metrics thread did not answer within $STATS_TIMEOUT_MS ms")
        if (!gate.isCollecting) {
            throw AssertionError("$tag: FrameHud is not collecting. Enable it and resume an activity first.")
        }
        val judged = gate.intervals.judged(interval, tag)
        val caption = if (interval == IntervalId.Session) tag else "$tag (${interval.label})"

        thresholds.verdict(caption, judged.stats).throwOrWarn(onInconclusive, ::warn)

        val baseline = thresholds.baseline ?: return
        baseline.verdict(caption, gate.comparison, judged).throwOrWarn(onInconclusive, ::warn)
    }

    private fun warn(message: String) = Log.w(LogcatEventListener.TAG, message)

    private const val STATS_TIMEOUT_MS = 5_000L
}

internal fun List<IntervalReport>.judged(interval: IntervalId, tag: String): IntervalReport {
    val report = firstOrNull { it.id == interval }
        ?: throw AssertionError("$tag: ${interval.label} was never measured, this run has ${joinToString { it.id.label }}")
    if (report.stats.frames == 0) {
        throw AssertionError("$tag: no frames were collected in ${interval.label} - did the screen draw anything?")
    }
    return report
}
