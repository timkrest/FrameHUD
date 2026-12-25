// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import kotlin.math.ceil
import kotlin.math.ln

internal class LatencyHistogram {

    private val counts = IntArray(BUCKET_COUNT)
    private val meansMs = FloatArray(BUCKET_COUNT)

    var count = 0
        private set

    fun add(valueMs: Float) {
        count++
        val bucket = bucketOf(valueMs)
        counts[bucket]++
        meansMs[bucket] += (valueMs - meansMs[bucket]) / counts[bucket]
    }

    fun percentile(percent: Float): Float {
        if (count == 0) return 0f
        val rank = nearestRank(percent, count)
        var bucket = 0
        var cumulative = counts[bucket]
        while (cumulative < rank) cumulative += counts[++bucket]
        return meansMs[bucket]
    }

    fun clear() {
        counts.fill(0)
        meansMs.fill(0f)
        count = 0
    }

    private fun bucketOf(valueMs: Float): Int {
        if (valueMs < FINE_RANGE_MS) return (valueMs / FINE_BUCKET_WIDTH_MS).toInt()
        val tailBucket = (ln(valueMs / FINE_RANGE_MS) / LN_TAIL_RATIO).toInt()
        return (FINE_BUCKET_COUNT + tailBucket).coerceAtMost(BUCKET_COUNT - 1)
    }

    private companion object {
        const val FINE_BUCKET_WIDTH_MS = 0.25f
        const val FINE_BUCKET_COUNT = 256
        const val FINE_RANGE_MS = FINE_BUCKET_COUNT * FINE_BUCKET_WIDTH_MS
        const val TAIL_RATIO = 1.05f
        const val TAIL_MAX_MS = 10f * 60f * MS_PER_SECOND

        val LN_TAIL_RATIO = ln(TAIL_RATIO)
        val BUCKET_COUNT = FINE_BUCKET_COUNT + ceil(ln(TAIL_MAX_MS / FINE_RANGE_MS) / LN_TAIL_RATIO).toInt()
    }
}
