// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.MainThread

@AnyThread
internal class MainThreadTicks {

    @Volatile
    var lastMs = 0L
        private set

    @Volatile
    var blockEndedMs = 0L
        private set

    @MainThread
    fun startAt(uptimeMs: Long) {
        lastMs = uptimeMs
    }

    @MainThread
    fun tick(uptimeMs: Long) {
        if (uptimeMs - lastMs >= BLOCKED_AFTER_MS) blockEndedMs = uptimeMs
        lastMs = uptimeMs
    }

    companion object {
        const val BLOCKED_AFTER_MS = 300L
    }
}
