// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.IntervalReport

internal fun JsonObjectScope.putIntervalReport(report: IntervalReport) {
    put(INTERVAL, report.id.key())
    report.frameBudgetMs?.let { put(FRAME_BUDGET_MS, it) }
    putIntervalStats(report.stats)
}

internal fun JsonValue.intervalReport(): IntervalReport? = readOrNull {
    IntervalReport.of(
        id = string(INTERVAL)?.let(::intervalId) ?: return@readOrNull null,
        stats = intervalStats() ?: return@readOrNull null,
        frameBudgetMs = when (member(FRAME_BUDGET_MS)) {
            null -> null
            else -> float(FRAME_BUDGET_MS) ?: return@readOrNull null
        },
    )
}

private const val INTERVAL = "interval"
private const val FRAME_BUDGET_MS = "frameBudgetMs"
