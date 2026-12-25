// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import kotlin.math.max
import kotlin.math.min

internal class RingBuffer(capacity: Int) {

    private var buffer = FloatArray(capacity)
    private var writePos = 0
    private var runningSum = 0.0

    private var sortScratch: FloatArray? = null

    private var peakValue = 0f
    private var hasPeak = false

    private val capacity: Int get() = buffer.size

    var size = 0
        private set

    val peakSinceClear: Float? get() = if (hasPeak) peakValue else null

    fun add(value: Float) {
        if (size == capacity) {
            runningSum -= buffer[writePos]
        } else {
            size++
        }
        buffer[writePos] = value
        runningSum += value
        writePos = (writePos + 1) % capacity
        if (!hasPeak || value > peakValue) {
            peakValue = value
            hasPeak = true
        }
    }

    fun average(): Float {
        if (size == 0) return 0f
        return (runningSum / size).toFloat()
    }

    fun last(): Float {
        if (size == 0) return 0f
        return buffer[(writePos - 1 + capacity) % capacity]
    }

    operator fun get(indexFromOldest: Int): Float = buffer[(startIndex() + indexFromOldest) % capacity]

    fun windowMax(): Float {
        if (size == 0) return 0f
        var result = this[0]
        for (index in 1 until size) result = max(result, this[index])
        return result
    }

    fun percentile(percent: Float): Float {
        if (size == 0) return 0f
        return sortedSamples()[nearestRank(percent, size) - 1]
    }

    fun snapshot(): FloatArray {
        if (size == 0) return EMPTY_SNAPSHOT
        return FloatArray(size).also(::copySamplesInto)
    }

    fun resizeTo(capacity: Int) {
        if (capacity == buffer.size) return
        buffer = FloatArray(capacity)
        sortScratch = null
        clearKeepingPeak()
    }

    fun clear() {
        clearKeepingPeak()
        peakValue = 0f
        hasPeak = false
    }

    fun clearKeepingPeak() {
        writePos = 0
        size = 0
        runningSum = 0.0
    }

    private fun sortedSamples(): FloatArray {
        val scratch = sortScratch ?: FloatArray(capacity).also { sortScratch = it }
        copySamplesInto(scratch)
        scratch.sort(fromIndex = 0, toIndex = size)
        return scratch
    }

    private fun copySamplesInto(destination: FloatArray) {
        val start = startIndex()
        val untilWrap = min(size, capacity - start)
        buffer.copyInto(destination, destinationOffset = 0, startIndex = start, endIndex = start + untilWrap)
        if (untilWrap < size) {
            buffer.copyInto(destination, destinationOffset = untilWrap, startIndex = 0, endIndex = size - untilWrap)
        }
    }

    private fun startIndex(): Int = (writePos - size + capacity) % capacity

    private companion object {
        val EMPTY_SNAPSHOT = FloatArray(0)
    }
}
