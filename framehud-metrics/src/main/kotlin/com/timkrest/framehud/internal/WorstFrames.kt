// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread

@WorkerThread
internal class WorstFrames(private val capacity: Int) {

    private val worstFirst = ArrayList<Frame>(capacity)

    fun add(totalMs: Float, endedAtEpochMs: Long) {
        if (worstFirst.size == capacity) {
            if (totalMs <= worstFirst.last().totalMs) return
            worstFirst.removeAt(worstFirst.lastIndex)
        }
        val milder = worstFirst.indexOfFirst { it.totalMs < totalMs }
        worstFirst.add(if (milder == -1) worstFirst.size else milder, Frame(totalMs, endedAtEpochMs))
    }

    fun snapshot(): List<Frame> = worstFirst.toList()

    fun clear() = worstFirst.clear()

    data class Frame(val totalMs: Float, val endedAtEpochMs: Long)
}
