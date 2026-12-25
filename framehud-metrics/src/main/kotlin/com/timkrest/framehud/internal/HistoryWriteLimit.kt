// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread

internal enum class RunWrite {
    SCREEN_LEFT,
    APP_LEFT,
}

@WorkerThread
internal class HistoryWriteLimit(clock: MetricsClock) {

    private val switchLimit = RateLimit(clock, MIN_INTERVAL_BETWEEN_SWITCH_WRITES_MS)

    private var lastRunId: String? = null

    fun allows(write: RunWrite, runId: String): Boolean {
        if (write == RunWrite.APP_LEFT || runId != lastRunId) switchLimit.clear()
        lastRunId = runId
        return switchLimit.tryTake()
    }

    companion object {
        const val MIN_INTERVAL_BETWEEN_SWITCH_WRITES_MS = 30_000L
    }
}
