// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.util.Log
import androidx.annotation.AnyThread
import androidx.annotation.WorkerThread
import com.timkrest.framehud.Baseline
import java.io.File
import java.io.IOException

@AnyThread
internal class SavedBaseline(
    private val read: (File) -> Baseline? = ::readBaseline,
    private val write: (File, Baseline) -> Unit = ::writeBaseline,
) {

    private val lock = Any()

    private val savedRunNumbers = mutableSetOf<Int>()

    @WorkerThread
    fun updated(file: File, stats: RunStats): Baseline = synchronized(lock) {
        val kept = read(file)
        if (stats.runNumber in savedRunNumbers && kept != null) {
            Log.w(LOG_TAG, "This session is already in the baseline; reset before measuring the next run")
            return@synchronized kept
        }
        val updated = (kept ?: Baseline(stats.environment, emptyMap()))
            .updatedWith(stats.environment, stats.intervals)
        if (updated.entries.isEmpty() || updated == kept) {
            Log.w(LOG_TAG, "This session has nothing long and clean enough for the baseline yet")
            return@synchronized kept ?: updated
        }
        write(file, updated)
        savedRunNumbers += stats.runNumber
        updated
    }

    @WorkerThread
    @Throws(IOException::class)
    fun stored(file: File): Baseline? = synchronized(lock) { read(file) }
}
