// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread

@WorkerThread
internal class FrameBoundaries(
    private val clock: MetricsClock,
    private val reportsMayCome: () -> Boolean,
    private val runAfterGrace: (action: () -> Unit) -> Unit,
) {

    class Boundary(val atNs: Long, val action: (atNs: Long) -> Unit)

    private val pending = ArrayDeque<Boundary>()

    @AnyThread
    fun add(action: (atNs: Long) -> Unit): Boundary = synchronized(pending) {
        Boundary(clock.nanoTime(), action).also(pending::addLast)
    }

    fun settle(boundary: Boundary) {
        if (reportsMayCome()) runAfterGrace { runThrough(boundary) } else runThrough(boundary)
    }

    fun beforeFrame(drawStartNs: Long) = runFirstWhile { first -> first.atNs <= drawStartNs }

    private fun runThrough(last: Boundary) = runFirstWhile { last in pending }

    private inline fun runFirstWhile(isDue: (first: Boundary) -> Boolean) {
        while (true) {
            val boundary = synchronized(pending) {
                val first = pending.firstOrNull() ?: return
                if (!isDue(first)) return
                pending.removeFirst()
            }
            guarded("running a metrics task") { boundary.action(boundary.atNs) }
        }
    }
}
