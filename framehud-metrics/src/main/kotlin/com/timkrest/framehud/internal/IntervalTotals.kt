// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.util.Log
import androidx.annotation.WorkerThread
import com.timkrest.framehud.IntervalId
import com.timkrest.framehud.IntervalReport

@WorkerThread
internal class IntervalTotals(
    private val isEmulator: Boolean,
    private val idOf: (String) -> IntervalId,
) {

    private val byName = LinkedHashMap<String, SessionAccumulator>()

    private val collectingByName = LinkedHashMap<String, SessionAccumulator?>()

    private var isPaused = false

    private var hasWarnedAboutNames = false

    fun begin(name: String?, atNs: Long): SessionAccumulator? {
        if (name == null) return null
        val accumulator = accumulatorFor(name)
        collectingByName[name] = accumulator
        if (!isPaused) accumulator?.startCollecting(atNs)
        return accumulator
    }

    fun end(name: String?, atNs: Long) {
        if (name == null) return
        collectingByName.remove(name)?.stopCollecting(atNs)
    }

    fun pause(atNs: Long) {
        isPaused = true
        forEachCollecting { it.stopCollecting(atNs) }
    }

    fun resume(atNs: Long) {
        isPaused = false
        forEachCollecting { it.startCollecting(atNs) }
    }

    fun collecting(name: String?): SessionAccumulator? = if (name == null) null else collectingByName[name]

    fun forEachCollecting(action: (SessionAccumulator) -> Unit) {
        for (accumulator in collectingByName.values) accumulator?.let(action)
    }

    fun intervals(atNs: Long): List<IntervalReport> =
        byName.map { (name, accumulator) ->
            IntervalReport.of(idOf(name), accumulator.stats(atNs), accumulator.frameBudgetMs())
        }

    fun clear(atNs: Long) {
        val names = collectingByName.keys.toList()
        byName.clear()
        collectingByName.clear()
        names.forEach { begin(it, atNs) }
    }

    private fun accumulatorFor(name: String): SessionAccumulator? {
        byName[name]?.let { return it }
        if (byName.size >= MAX_NAMES) {
            if (!hasWarnedAboutNames) {
                hasWarnedAboutNames = true
                Log.w(
                    LOG_TAG,
                    "Reached $MAX_NAMES names for ${idOf(name).label}, dropping the rest from reports. " +
                        "Name screens by route pattern, product/{id} rather than product/12345.",
                )
            }
            return null
        }
        return SessionAccumulator(isEmulator).also { byName[name] = it }
    }

    private companion object {
        const val MAX_NAMES = 32
    }
}
