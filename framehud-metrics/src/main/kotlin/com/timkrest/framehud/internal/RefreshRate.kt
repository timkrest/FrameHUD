// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.Build
import android.view.Display
import androidx.annotation.AnyThread
import androidx.annotation.MainThread

@AnyThread
internal class RefreshRate(private val displayId: Int, private val readHz: () -> Float) {

    @Volatile
    private var heldHz = readHz()

    val hz: Float get() = if (READING_A_DISPLAY_IS_IPC) heldHz else readHz()

    @MainThread
    fun displayChanged(displayId: Int) {
        if (this.displayId == displayId) heldHz = readHz()
    }

    companion object {
        val READING_A_DISPLAY_IS_IPC = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

        fun of(display: Display) = RefreshRate(display.displayId, display::getRefreshRate)
    }
}
