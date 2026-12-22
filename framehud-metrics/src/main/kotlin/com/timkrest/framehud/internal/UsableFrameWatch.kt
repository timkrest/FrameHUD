// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import java.util.concurrent.atomic.AtomicReference

internal class UsableFrameWatch<W : Any>(private val clock: MetricsClock) {

    data class UsableFrame(val timeToUsableMs: Float, val screen: String?)

    private sealed class State<W>(val window: W)

    private class Waiting<W>(window: W, val screen: String?, val start: ScreenStart) : State<W>(window)

    private class Armed<W>(window: W, val screen: String?, val start: ScreenStart, val reportedAtNs: Long) :
        State<W>(window)

    private class Measured<W>(window: W) : State<W>(window)

    private val state = AtomicReference<State<W>?>(null)

    @AnyThread
    fun expectScreen(window: W, screen: String?, start: ScreenStart) {
        state.set(Waiting(window, screen, start))
    }

    @AnyThread
    fun restartScreen(screen: String?) {
        update { current -> Waiting(current.window, screen, ScreenStart(clock.nanoTime())) }
    }

    @AnyThread
    fun forgetScreen() {
        state.set(null)
    }

    @AnyThread
    fun reportUsable(start: ScreenStart? = null) {
        update { current ->
            if (current !is Waiting) return
            if (start != null && current.start !== start) return
            Armed(current.window, current.screen, current.start, reportedAtNs = clock.nanoTime())
        }
    }

    @AnyThread
    fun onFrame(window: W, frameEndNs: Long): UsableFrame? {
        val current = state.get()
        if (current !is Armed || current.window !== window) return null
        val displayedBeforeTheReport = frameEndNs < current.reportedAtNs
        if (displayedBeforeTheReport) return null
        if (!state.compareAndSet(current, Measured(current.window))) return null
        val timeToUsableMs = current.start.elapsedMs(frameEndNs) ?: return null
        return UsableFrame(timeToUsableMs = timeToUsableMs, screen = current.screen)
    }

    private inline fun update(next: (State<W>) -> State<W>) {
        while (true) {
            val current = state.get() ?: return
            if (state.compareAndSet(current, next(current))) return
        }
    }
}
