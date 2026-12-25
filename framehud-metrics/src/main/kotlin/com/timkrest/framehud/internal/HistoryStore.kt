// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.content.Context
import androidx.annotation.WorkerThread
import com.timkrest.framehud.InternalFrameHudApi
import java.io.File

internal const val HISTORY_FILE_NAME = "history.json"

private const val MAX_HISTORY_BYTES = 1L shl 22

@InternalFrameHudApi
public fun historyFile(context: Context): File = File(exportDirectory(context), HISTORY_FILE_NAME)

@WorkerThread
internal fun readHistory(file: File): List<StoredRun> =
    readJson(file, MAX_HISTORY_BYTES, empty = emptyList(), parse = ::parseHistory)

@WorkerThread
internal fun writeHistory(file: File, runs: List<StoredRun>) = writeAtomically(file, runs.fittingHistoryJson())

internal fun List<StoredRun>.fittingHistoryJson(): ByteArray = jsonThatFits(
    value = this,
    maxBytes = MAX_HISTORY_BYTES,
    json = List<StoredRun>::toHistoryJson,
    smaller = { kept -> kept.dropLast(1) },
)
