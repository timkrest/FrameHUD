// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread

@MainThread
internal class DisplayChanges(private val windows: MeasuredWindows<*>) : DisplayManager.DisplayListener {

    private var displayManager: DisplayManager? = null

    fun bind(context: Context) {
        if (!RefreshRate.READING_A_DISPLAY_IS_IPC) return
        displayManager = context.getSystemService(DisplayManager::class.java)
            ?.also { it.registerDisplayListener(this, Handler(Looper.getMainLooper())) }
    }

    fun unbind() {
        displayManager?.unregisterDisplayListener(this)
        displayManager = null
    }

    override fun onDisplayChanged(displayId: Int) = windows.displayChanged(displayId)

    override fun onDisplayAdded(displayId: Int) = Unit

    override fun onDisplayRemoved(displayId: Int) = Unit
}
