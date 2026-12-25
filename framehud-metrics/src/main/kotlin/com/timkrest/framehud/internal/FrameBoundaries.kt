// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread

@WorkerThread
internal class FrameBoundaries(
    private val reportsMayCome: () -> Boolean,
    private val runAfterGrace: (action: () -> Unit) -> Unit,
) {

    private class Boundary(val atNs: Long, val action: (atNs: Long) -> Unit)

    private val pending = ArrayDeque<Boundary>()

    fun add(atNs: Long, action: (atNs: Long) -> Unit) {
        val boundary = Boundary(atNs, action)
        pending.addLast(boundary)
        if (reportsMayCome()) runAfterGrace { runThrough(boundary) } else runThrough(boundary)
    }

    fun beforeFrame(drawStartNs: Long) {
        while (true) {
            val next = pending.firstOrNull() ?: return
            if (next.atNs > drawStartNs) return
            runFirst()
        }
    }

    private fun runThrough(last: Boundary) {
        while (last in pending) runFirst()
    }

    private fun runFirst() {
        val boundary = pending.removeFirst()
        guarded("running a metrics task") { boundary.action(boundary.atNs) }
    }
}
