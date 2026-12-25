// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread

@WorkerThread
internal class WorstFrames(private val capacity: Int) {

    private val frames = ArrayList<Frame>(capacity)

    private var entryBarMs = Float.MAX_VALUE

    fun add(totalMs: Float, endedAtEpochMs: Long) {
        if (frames.size < capacity) {
            frames += Frame(totalMs = totalMs, endedAtEpochMs = endedAtEpochMs)
            if (frames.size == capacity) entryBarMs = weakestMs()
            return
        }
        if (totalMs <= entryBarMs) return
        frames[weakestIndex()] = Frame(totalMs = totalMs, endedAtEpochMs = endedAtEpochMs)
        entryBarMs = weakestMs()
    }

    fun snapshot(): List<Frame> = frames.sortedByDescending { it.totalMs }

    fun clear() {
        frames.clear()
        entryBarMs = Float.MAX_VALUE
    }

    private fun weakestIndex(): Int = frames.indices.minBy { frames[it].totalMs }

    private fun weakestMs(): Float = frames[weakestIndex()].totalMs

    data class Frame(val totalMs: Float, val endedAtEpochMs: Long)
}
