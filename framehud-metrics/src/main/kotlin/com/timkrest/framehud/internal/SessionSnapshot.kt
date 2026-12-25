// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.BaselineComparison
import com.timkrest.framehud.BaselineEnvironment
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal class SessionSnapshot(
    val takenAtEpochMs: Long,
    val takenAtNs: Long,
    val timeZone: TimeZone,
    val frameHudVersion: String,
    val packageName: String,
    val appVersionName: String?,
    val appVersionCode: Long,
    val environment: BaselineEnvironment,
    val isEnabled: Boolean,
    val isFrozen: Boolean,
    val baseline: BaselineComparison,
    val measured: ExportStats,
) {

    fun frameEndEpochMs(endNs: Long): Long = takenAtEpochMs - (takenAtNs - endNs) / NS_PER_MS_LONG

    fun formatTimestamp(epochMs: Long): String = format("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", epochMs)

    fun formatTimeOfDay(epochMs: Long): String = format("HH:mm:ss.SSS", epochMs)

    private fun format(pattern: String, epochMs: Long): String = SimpleDateFormat(pattern, Locale.US)
        .apply { timeZone = this@SessionSnapshot.timeZone }
        .format(Date(epochMs))
}

internal const val NS_PER_MS_LONG: Long = 1_000_000L
