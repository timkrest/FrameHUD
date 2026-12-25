// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread
import com.timkrest.framehud.ProcessStats

internal class ProcessSample(val stats: ProcessStats, val takenAtMs: Long?, val cpuTimeMs: Long?) {

    fun afterReset() = ProcessSample(stats = ProcessStats.EMPTY, takenAtMs = takenAtMs, cpuTimeMs = null)

    companion object {
        val NONE = ProcessSample(stats = ProcessStats.EMPTY, takenAtMs = null, cpuTimeMs = null)
    }
}

@WorkerThread
internal class ProcessSampler(
    private val clock: MetricsClock,
    private val probe: ProcessProbe,
    private val intervalMs: Long,
) {

    fun msUntilDue(previous: ProcessSample): Long {
        val takenAtMs = previous.takenAtMs ?: return 0L
        return (takenAtMs + intervalMs - clock.elapsedRealtimeMs()).coerceAtLeast(0L)
    }

    fun sample(previous: ProcessSample, isResuming: Boolean): ProcessSample {
        val earlyMs = msUntilDue(previous)
        require(earlyMs == 0L) { "A CPU share needs $intervalMs ms between samples, this one is $earlyMs ms early" }

        val atMs = clock.elapsedRealtimeMs()
        val cpuTimeMs = probe.cpuTimeMs()
        val cpuPercent = if (isResuming) null else cpuPercentSince(previous, cpuTimeMs, atMs)
        val pssMb = probe.pssMb()
        val threads = probe.threads()
        val openFiles = probe.openFiles()
        val stats = ProcessStats.of(
            cpuPercent = cpuPercent,
            peakCpuPercent = higher(previous.stats.peakCpuPercent, cpuPercent),
            pssMb = pssMb,
            peakPssMb = higher(previous.stats.peakPssMb, pssMb),
            threads = threads,
            peakThreads = higher(previous.stats.peakThreads, threads),
            openFiles = openFiles,
            peakOpenFiles = higher(previous.stats.peakOpenFiles, openFiles),
        )
        return ProcessSample(stats = stats, takenAtMs = atMs, cpuTimeMs = cpuTimeMs)
    }

    private fun cpuPercentSince(previous: ProcessSample, cpuTimeMs: Long?, atMs: Long): Float? {
        val previousAtMs = previous.takenAtMs ?: return null
        val previousCpuTimeMs = previous.cpuTimeMs ?: return null
        if (cpuTimeMs == null) return null
        return (cpuTimeMs - previousCpuTimeMs) * PERCENT / (atMs - previousAtMs)
    }
}

private fun <T : Comparable<T>> higher(peak: T?, value: T?): T? = listOfNotNull(peak, value).maxOrNull()
