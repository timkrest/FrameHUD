// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread

@WorkerThread
internal class HistoryWriteLimit(clock: MetricsClock) {

    private val switchLimit = RateLimit(clock, MIN_INTERVAL_BETWEEN_SWITCH_WRITES_MS)

    private var lastRunId: String? = null

    fun allowsWrite(runId: String, isLeavingApp: Boolean): Boolean {
        if (isLeavingApp || runId != lastRunId) switchLimit.clear()
        lastRunId = runId
        return switchLimit.tryTake()
    }

    companion object {
        const val MIN_INTERVAL_BETWEEN_SWITCH_WRITES_MS = 30_000L
    }
}
