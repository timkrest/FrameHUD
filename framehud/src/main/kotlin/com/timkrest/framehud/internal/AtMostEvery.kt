// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.withTimeoutOrNull

internal fun <T> Flow<T>.atMostEvery(intervalMs: StateFlow<Long>): Flow<T> = conflate().transform { latest ->
    emit(latest)
    val currentMs = intervalMs.value
    withTimeoutOrNull(currentMs) { intervalMs.first { it != currentMs } }
}
