// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.ProcessStats
import kotlinx.coroutines.flow.StateFlow

@AnyThread
internal class ProcessStatsMonitor(
    clock: MetricsClock,
    private val sampleIntervalMs: Long,
    probe: ProcessProbe = SystemProcessProbe,
) {

    private val readings = FreezableReading(ProcessStats.EMPTY)

    private val sampler = ProcessSampler(clock, probe, sampleIntervalMs)

    private val poller = PollingThread(PROCESS_THREAD_NAME)

    @Volatile
    private var latest = ProcessSample.NONE

    val stats: StateFlow<ProcessStats> = readings.published

    val liveStats: ProcessStats get() = readings.live

    fun startCollecting() {
        poller.startPolling(::sampleWhenDue)
    }

    fun stopCollecting() {
        poller.stopPolling()
    }

    fun stop() {
        poller.quit()
    }

    fun setFrozen(frozen: Boolean) {
        readings.setFrozen(frozen)
    }

    fun reset() = poller.discardPollInFlight {
        latest = latest.afterReset()
        readings.reset(ProcessStats.EMPTY)
    }

    @WorkerThread
    private fun sampleWhenDue(poll: PollingThread.Poll): Long {
        val previous = latest
        val dueInMs = sampler.msUntilDue(previous)
        if (dueInMs > 0L) return dueInMs
        guarded("sampling process stats") {
            val sampled = sampler.sample(previous, isResuming = poll.isFirst)
            poll.publish {
                latest = sampled
                readings.update(sampled.stats)
            }
        }
        return sampleIntervalMs
    }

    private companion object {
        const val PROCESS_THREAD_NAME = "framehud-process"
    }
}
