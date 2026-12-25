// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@AnyThread
internal class FreezableReading<T : Any>(initial: T, private val isFrozen: StateFlow<Boolean>) {

    private val _published = MutableStateFlow(initial)

    val published: StateFlow<T> = _published.asStateFlow()

    @Volatile
    var live: T = initial
        private set

    fun update(value: T) {
        live = value
        publishUnlessFrozen()
    }

    fun updateLive(value: T) {
        live = value
    }

    fun publishUnlessFrozen() {
        do {
            if (isFrozen.value) return
            val latest = live
            _published.value = latest
        } while (latest !== live)
    }
}
