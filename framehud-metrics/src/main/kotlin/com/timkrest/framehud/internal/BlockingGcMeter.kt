// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread
import kotlin.math.max

internal data class BlockingGc(val count: Int, val timeMs: Long) {

    operator fun plus(other: BlockingGc) = BlockingGc(count + other.count, timeMs + other.timeMs)

    operator fun minus(other: BlockingGc) = BlockingGc(count - other.count, timeMs - other.timeMs)

    companion object {
        val NONE = BlockingGc(count = 0, timeMs = 0L)
    }
}

@WorkerThread
internal class BlockingGcMeter(private val clock: MetricsClock, private val sinceProcessStart: () -> BlockingGc) {

    private class Reading(val atMs: Long, val collectedMs: Long)

    private var collectingSince: BlockingGc? = null
    private var collectedBefore = BlockingGc.NONE
    private val recent = ArrayDeque<Reading>()

    var recentPercent = 0f
        private set

    fun startCollecting() {
        if (collectingSince == null) beginStretch()
    }

    fun stopCollecting() {
        collectedBefore = collected()
        collectingSince = null
    }

    fun sample(): BlockingGc {
        val collected = collected()
        recentPercent = percentOfRecentTime(Reading(clock.elapsedRealtimeMs(), collected.timeMs))
        return collected
    }

    fun reset() {
        collectedBefore = BlockingGc.NONE
        recentPercent = 0f
        recent.clear()
        if (collectingSince != null) beginStretch()
    }

    private fun beginStretch() {
        collectingSince = sinceProcessStart()
        recent.clear()
        recent.addLast(Reading(clock.elapsedRealtimeMs(), collectedBefore.timeMs))
    }

    private fun collected(): BlockingGc {
        val since = collectingSince ?: return collectedBefore
        return collectedBefore + (sinceProcessStart() - since)
    }

    private fun percentOfRecentTime(latest: Reading): Float {
        recent.addLast(latest)
        while (recent.size > 2 && latest.atMs - recent[1].atMs >= RECENT_MS) recent.removeFirst()
        val oldest = recent.first()
        val coveredMs = max(latest.atMs - oldest.atMs, RECENT_MS)
        return ((latest.collectedMs - oldest.collectedMs) * PERCENT / coveredMs).coerceAtMost(PERCENT)
    }

    companion object {
        const val RECENT_MS = 5_000L
    }
}
