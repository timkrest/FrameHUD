// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable

@Immutable
@ConsistentCopyVisibility
public data class MemoryStats private constructor(
    val usedHeapMb: Int,
    val maxHeapMb: Int,
    val nativeHeapMb: Int,
    val peakUsedHeapMb: Int,
    val peakNativeHeapMb: Int,
    val blockingGcCount: Int,
    val blockingGcTimeMs: Long,
    val recentBlockingGcPercent: Float,
) {
    public companion object {
        public val EMPTY: MemoryStats = of()

        @InternalFrameHudApi
        public fun of(
            usedHeapMb: Int = 0,
            maxHeapMb: Int = 0,
            nativeHeapMb: Int = 0,
            peakUsedHeapMb: Int = 0,
            peakNativeHeapMb: Int = 0,
            blockingGcCount: Int = 0,
            blockingGcTimeMs: Long = 0L,
            recentBlockingGcPercent: Float = 0f,
        ): MemoryStats = MemoryStats(
            usedHeapMb = usedHeapMb,
            maxHeapMb = maxHeapMb,
            nativeHeapMb = nativeHeapMb,
            peakUsedHeapMb = peakUsedHeapMb,
            peakNativeHeapMb = peakNativeHeapMb,
            blockingGcCount = blockingGcCount,
            blockingGcTimeMs = blockingGcTimeMs,
            recentBlockingGcPercent = recentBlockingGcPercent,
        )
    }
}
