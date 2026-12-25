// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import java.lang.ref.WeakReference

@AnyThread
internal class MeasuredWindows<W : Any>(
    private val refreshRateOf: (W) -> RefreshRate,
    private val listen: (W) -> Unit,
    private val stopListening: (W) -> Unit,
) {

    class CountedScreen(val name: String?)

    class Measured<W : Any>(window: W, val refreshRate: RefreshRate) : WeakReference<W>(window) {

        @get:MainThread
        @set:MainThread
        var handedOverAs: String? = null

        @get:MainThread
        var claims = 0
            private set

        @get:WorkerThread
        var countedOn: CountedScreen? = null
            internal set

        private var lastFrameStartNs: Long? = null

        @MainThread
        fun claim() {
            claims++
        }

        @WorkerThread
        fun hasReported(frameStartNs: Long): Boolean {
            if (frameStartNs == lastFrameStartNs) return true
            lastFrameStartNs = frameStartNs
            return false
        }
    }

    private val measured = mutableListOf<Measured<W>>()

    operator fun get(window: W): Measured<W>? = synchronized(measured) {
        for (index in measured.indices) {
            val entry = measured[index]
            if (entry.get() === window) return entry
        }
        null
    }

    @MainThread
    fun claim(window: W): Measured<W> {
        val claimed = get(window) ?: startMeasuring(window)
        claimed.claim()
        return claimed
    }

    private fun startMeasuring(window: W): Measured<W> {
        val added = Measured(window, refreshRateOf(window))
        synchronized(measured) { measured += added }
        listen(window)
        return added
    }

    @MainThread
    fun releaseUnlessClaimedAgain(released: Measured<W>): () -> Unit {
        val claimsWhenReleased = released.claims
        return { if (released.claims == claimsWhenReleased) stopMeasuring(released) }
    }

    private fun stopMeasuring(released: Measured<W>) {
        synchronized(measured) { measured -= released }
        released.get()?.let(stopListening)
    }

    @WorkerThread
    fun count(entry: Measured<W>, on: CountedScreen?): String? {
        val left = entry.countedOn?.name
        entry.countedOn = on
        return left?.takeUnless(::stillCountsOn)
    }

    @WorkerThread
    fun takeEndedScreens(): List<String> = synchronized(measured) {
        val collected = measured.filter { it.get() == null }
        measured -= collected.toSet()
        collected.mapNotNull { it.countedOn?.name }.filterNot(::stillCountsOn)
    }

    private fun stillCountsOn(screen: String): Boolean = synchronized(measured) {
        measured.any { it.countedOn?.name == screen && it.get() != null }
    }

    fun mayReport(): Boolean = synchronized(measured) { measured.any { it.get() != null } }

    @MainThread
    fun displayChanged(displayId: Int) = synchronized(measured) {
        measured.forEach { it.refreshRate.displayChanged(displayId) }
    }

    fun windows(): List<W> = synchronized(measured) { measured.mapNotNull { it.get() } }
}
