// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import java.util.concurrent.atomic.AtomicReference

internal class FirstFrame(val timeToDisplayMs: Float, val originAtCommit: EventOrigin?)

internal class FirstFrameWatch<W : Any>(private val clock: MetricsClock) {

    private class Commit(val atNs: Long, val origin: EventOrigin)

    private class Expected<W>(val window: W, val creation: ScreenStart) {
        @Volatile
        var commit: Commit? = null
    }

    private val expected = AtomicReference<Expected<W>?>()

    @AnyThread
    fun expect(window: W, creation: ScreenStart) {
        expected.set(Expected(window, creation))
    }

    @AnyThread
    fun forget() {
        expected.set(null)
    }

    @AnyThread
    fun onFrameCommitted(creation: ScreenStart, origin: EventOrigin) {
        val waiting = expected.get() ?: return
        if (waiting.creation === creation) waiting.commit = Commit(clock.nanoTime(), origin)
    }

    @WorkerThread
    fun reported(window: W, frameEndNs: Long): FirstFrame? {
        val waiting = expected.get() ?: return null
        if (waiting.window !== window) return null
        return finish(waiting, displayedAtNs = frameEndNs)
    }

    @WorkerThread
    fun committedWithoutReport(): FirstFrame? {
        val waiting = expected.get() ?: return null
        val commit = waiting.commit ?: return null
        val reportMayStillCome = clock.nanoTime() - commit.atNs < REPORT_FOLLOWS_COMMIT_WITHIN_NS
        return if (reportMayStillCome) null else finish(waiting, displayedAtNs = commit.atNs)
    }

    @AnyThread
    fun committed(): FirstFrame? {
        val waiting = expected.get() ?: return null
        val commit = waiting.commit ?: return null
        return finish(waiting, displayedAtNs = commit.atNs)
    }

    private fun finish(waiting: Expected<W>, displayedAtNs: Long): FirstFrame? {
        if (!expected.compareAndSet(waiting, null)) return null
        val timeToDisplayMs = waiting.creation.elapsedMs(displayedAtNs) ?: return null
        return FirstFrame(timeToDisplayMs, originAtCommit = waiting.commit?.origin)
    }

    companion object {
        const val REPORT_FOLLOWS_COMMIT_WITHIN_NS = 500_000_000L
    }
}
