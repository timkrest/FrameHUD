// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.MainThreadBlock
import kotlin.math.min

@AnyThread
internal class MainThreadWatchdog(
    private val mainThread: Thread,
    private val lastTickMs: () -> Long,
    private val clock: MetricsClock = SystemMetricsClock,
) {

    private val poller = PollingThread(WATCHDOG_THREAD_NAME)

    @Volatile
    private var latest = MainThreadBlock.NONE

    @Volatile
    private var latestAtMs = 0L

    @Volatile
    private var startedOverAtMs = 0L

    val latestBlock: MainThreadBlock
        get() {
            val explainsSinceMs = maxOf(startedOverAtMs, clock.uptimeMs() - BLOCK_EXPLAINS_JANK_FOR_MS)
            return if (latestAtMs < explainsSinceMs) MainThreadBlock.NONE else latest
        }

    fun startWatching() {
        poller.startPolling(Watch()::pollOnce)
    }

    fun stopWatching() {
        poller.stopPolling()
    }

    fun stop() {
        poller.quit()
    }

    fun reset() {
        startedOverAtMs = clock.uptimeMs()
    }

    private fun explainJankWith(block: MainThreadBlock, endedMs: Long) {
        latest = block
        latestAtMs = endedMs
    }

    private inner class Watch {

        private val sampler = MainThreadSampler()

        private var isBlocked = false

        private var blockedAfterTickMs = 0L

        private var sampleIntervalMs = FIRST_SAMPLE_INTERVAL_MS

        @WorkerThread
        fun pollOnce(poll: PollingThread.Poll): Long {
            if (poll.isFirst) poll.publish { explainJankWith(MainThreadBlock.NONE, endedMs = 0L) }
            val tickMs = lastTickMs()
            val quietMs = clock.uptimeMs() - tickMs
            if (quietMs < BLOCKED_AFTER_MS) {
                endBlock(poll, drewAtMs = tickMs)
                return BLOCKED_AFTER_MS - quietMs
            }
            guarded("sampling the main thread") {
                if (tickMs != blockedAfterTickMs) endBlock(poll, drewAtMs = tickMs)
                if (!isBlocked) {
                    isBlocked = true
                    blockedAfterTickMs = tickMs
                    sampleIntervalMs = FIRST_SAMPLE_INTERVAL_MS
                    sampler.beginBlock(tickMs)
                }
                sampler.sample(mainThread.stackTrace)
                recordBlock(poll, endedMs = clock.uptimeMs())
            }
            val takeNextStackInMs = sampleIntervalMs
            sampleIntervalMs = min(sampleIntervalMs * 2, MAX_SAMPLE_INTERVAL_MS)
            return takeNextStackInMs
        }

        private fun endBlock(poll: PollingThread.Poll, drewAtMs: Long) {
            if (!isBlocked) return
            recordBlock(poll, endedMs = drewAtMs)
            isBlocked = false
        }

        private fun recordBlock(poll: PollingThread.Poll, endedMs: Long) {
            val block = sampler.blockAt(endedMs)
            poll.publish { explainJankWith(block, endedMs) }
        }
    }

    companion object {
        const val WATCHDOG_THREAD_NAME = "framehud-watchdog"
        const val BLOCKED_AFTER_MS = 300L
        const val FIRST_SAMPLE_INTERVAL_MS = 100L
        const val MAX_SAMPLE_INTERVAL_MS = 800L
        const val BLOCK_EXPLAINS_JANK_FOR_MS = 2_000L
    }
}
