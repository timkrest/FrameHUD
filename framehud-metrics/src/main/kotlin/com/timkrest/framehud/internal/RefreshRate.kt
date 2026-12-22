// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.os.Build
import android.view.Display
import androidx.annotation.AnyThread
import androidx.annotation.MainThread

@AnyThread
internal class RefreshRate(private val display: Display) {

    @Volatile
    private var heldHz = display.refreshRate

    val hz: Float get() = if (READING_A_DISPLAY_IS_IPC) heldHz else display.refreshRate

    @MainThread
    fun displayChanged(displayId: Int) {
        if (display.displayId == displayId) heldHz = display.refreshRate
    }

    companion object {
        val READING_A_DISPLAY_IS_IPC = Build.VERSION.SDK_INT < Build.VERSION_CODES.R
    }
}
