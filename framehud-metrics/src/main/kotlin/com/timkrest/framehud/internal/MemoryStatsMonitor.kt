// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.Debug
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.MemoryStats
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.max

@WorkerThread
internal class MemoryStatsMonitor(clock: MetricsClock) {

    private val readings = FreezableReading(MemoryStats.EMPTY)

    private val gcMeter = BlockingGcMeter(clock, ::blockingGcSinceProcessStart)

    @get:AnyThread
    val stats: StateFlow<MemoryStats> = readings.published

    val liveStats: MemoryStats get() = readings.live

    fun startCollecting() {
        gcMeter.startCollecting()
    }

    fun stopCollecting() {
        gcMeter.stopCollecting()
    }

    fun sample() = readings.update(read(peaks = readings.live))

    private fun read(peaks: MemoryStats): MemoryStats {
        val gc = gcMeter.sample()
        val runtime = Runtime.getRuntime()
        val usedHeapMb = ((runtime.totalMemory() - runtime.freeMemory()) / BYTES_PER_MB).toInt()
        val nativeHeapMb = (Debug.getNativeHeapAllocatedSize() / BYTES_PER_MB).toInt()
        return MemoryStats.of(
            usedHeapMb = usedHeapMb,
            maxHeapMb = (runtime.maxMemory() / BYTES_PER_MB).toInt(),
            nativeHeapMb = nativeHeapMb,
            peakUsedHeapMb = max(peaks.peakUsedHeapMb, usedHeapMb),
            peakNativeHeapMb = max(peaks.peakNativeHeapMb, nativeHeapMb),
            blockingGcCount = gc.count,
            blockingGcTimeMs = gc.timeMs,
            recentBlockingGcPercent = gcMeter.recentPercent,
        )
    }

    @AnyThread
    fun setFrozen(frozen: Boolean) {
        readings.setFrozen(frozen)
    }

    fun reset() {
        gcMeter.reset()
        readings.reset(read(peaks = MemoryStats.EMPTY))
    }

    private fun blockingGcSinceProcessStart() = BlockingGc(
        count = Debug.getRuntimeStat(STAT_BLOCKING_GC_COUNT)?.toIntOrNull() ?: 0,
        timeMs = Debug.getRuntimeStat(STAT_BLOCKING_GC_TIME_MS)?.toLongOrNull() ?: 0L,
    )

    private companion object {
        const val BYTES_PER_MB = 1024L * 1024L
        const val STAT_BLOCKING_GC_COUNT = "art.gc.blocking-gc-count"
        const val STAT_BLOCKING_GC_TIME_MS = "art.gc.blocking-gc-time"
    }
}
