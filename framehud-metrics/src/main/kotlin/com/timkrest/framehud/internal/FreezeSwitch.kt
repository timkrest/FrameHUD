// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList

@AnyThread
internal class FreezeSwitch {

    private val _isFrozen = MutableStateFlow(false)

    val isFrozen: StateFlow<Boolean> = _isFrozen.asStateFlow()

    private val readings = CopyOnWriteArrayList<FreezableReading<*>>()

    fun <T : Any> reading(initial: T): FreezableReading<T> = FreezableReading(initial, isFrozen).also(readings::add)

    fun setFrozen(frozen: Boolean) {
        _isFrozen.value = frozen
        if (!frozen) readings.forEach { it.publishLive() }
    }
}
