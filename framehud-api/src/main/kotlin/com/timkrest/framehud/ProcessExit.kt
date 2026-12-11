// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable

@Immutable
@ConsistentCopyVisibility
public data class ProcessExit private constructor(
    val reason: ExitReason,
    val description: String?,
    val endedAtEpochMs: Long,
    val screen: String?,
    val mark: String?,
    val mainThreadStack: List<String>,
) {
    init {
        require(endedAtEpochMs > 0L) { "endedAtEpochMs is a wall clock reading, got $endedAtEpochMs" }
    }

    public companion object {
        @InternalFrameHudApi
        public fun of(
            reason: ExitReason,
            description: String?,
            endedAtEpochMs: Long,
            screen: String?,
            mark: String?,
            mainThreadStack: List<String> = emptyList(),
        ): ProcessExit = ProcessExit(
            reason = reason,
            description = description,
            endedAtEpochMs = endedAtEpochMs,
            screen = screen,
            mark = mark,
            mainThreadStack = mainThreadStack,
        )
    }
}
