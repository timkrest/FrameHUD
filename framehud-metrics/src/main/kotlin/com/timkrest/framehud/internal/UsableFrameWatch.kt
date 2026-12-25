// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.WorkerThread

@WorkerThread
internal class UsableFrameWatch<W : Any> {

    data class UsableFrame(val timeToUsableMs: Float, val screen: String?)

    private sealed class State<W>(val window: W)

    private class Waiting<W>(window: W, val screen: String?, val start: ScreenStart) : State<W>(window)

    private class Armed<W>(window: W, val screen: String?, val start: ScreenStart, val reportedAtNs: Long) :
        State<W>(window)

    private class Measured<W>(window: W) : State<W>(window)

    private var state: State<W>? = null

    fun expectScreen(window: W, screen: String?, start: ScreenStart) {
        state = Waiting(window, screen, start)
    }

    fun restartScreen(screen: String?, atNs: Long) {
        val current = state ?: return
        state = Waiting(current.window, screen, ScreenStart(atNs))
    }

    fun forgetScreen() {
        state = null
    }

    fun reportUsable(atNs: Long, start: ScreenStart? = null) {
        val current = state as? Waiting ?: return
        if (start != null && current.start !== start) return
        state = Armed(current.window, current.screen, current.start, reportedAtNs = atNs)
    }

    fun onFrame(window: W, drawStartNs: Long, frameEndNs: Long): UsableFrame? {
        val current = state as? Armed ?: return null
        if (current.window !== window || drawStartNs < current.reportedAtNs) return null
        state = Measured(current.window)
        val timeToUsableMs = current.start.elapsedMs(frameEndNs) ?: return null
        return UsableFrame(timeToUsableMs = timeToUsableMs, screen = current.screen)
    }
}
