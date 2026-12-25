// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.compose

import androidx.annotation.MainThread

internal interface Marks {
    var current: String?
}

@MainThread
internal class ScrollMark(private val name: String, private val marks: Marks) {

    private var isHolding = false

    fun scrolling(isScrolling: Boolean) {
        if (!isScrolling) return release()
        isHolding = true
        marks.current = name
    }

    fun release() {
        if (isHolding && marks.current == name) marks.current = null
        isHolding = false
    }
}
