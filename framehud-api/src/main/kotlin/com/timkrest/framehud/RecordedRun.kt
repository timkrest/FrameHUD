// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable

@Immutable
@ConsistentCopyVisibility
public data class RecordedRun private constructor(
    val recordedAtEpochMs: Long,
    val environment: BaselineEnvironment,
    val appVersionName: String?,
    val appVersionCode: Long,
    val intervals: List<IntervalReport>,
    val exit: ProcessExit?,
) {
    init {
        require(recordedAtEpochMs > 0L) { "recordedAtEpochMs is a wall clock reading, got $recordedAtEpochMs" }
        require(appVersionCode >= 0L) { "An app version code is not negative, got $appVersionCode" }
        require(intervals.any { it.id == IntervalId.Session }) {
            "A run records the session it measured, got ${intervals.map { it.id.label }}"
        }
        require(intervals.distinctBy { it.id }.size == intervals.size) {
            "A run measures each interval once, got ${intervals.map { it.id.label }}"
        }
    }

    public fun interval(id: IntervalId): IntervalReport? = intervals.firstOrNull { it.id == id }

    @InternalFrameHudApi
    public fun withExit(exit: ProcessExit): RecordedRun = copy(exit = exit)

    public companion object {
        @InternalFrameHudApi
        public fun of(
            recordedAtEpochMs: Long,
            environment: BaselineEnvironment,
            appVersionName: String?,
            appVersionCode: Long,
            intervals: List<IntervalReport>,
            exit: ProcessExit? = null,
        ): RecordedRun = RecordedRun(
            recordedAtEpochMs = recordedAtEpochMs,
            environment = environment,
            appVersionName = appVersionName,
            appVersionCode = appVersionCode,
            intervals = intervals,
            exit = exit,
        )
    }
}
