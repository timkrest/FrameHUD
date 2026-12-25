// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.annotation.SuppressLint
import android.app.Activity
import android.view.WindowManager
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.OverlayMode

internal enum class PanelWindowMode(val windowType: Int) {
    @SuppressLint("InlinedApi")
    SYSTEM(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY),
    APP(WindowManager.LayoutParams.TYPE_APPLICATION),
}

internal fun panelWindowMode(config: FrameHudConfig, canDrawOverlays: () -> Boolean): PanelWindowMode? = when {
    !config.enabled -> null
    else -> when (config.overlayMode) {
        OverlayMode.NONE -> null
        OverlayMode.APP_WINDOW -> PanelWindowMode.APP
        OverlayMode.PREFER_SYSTEM -> if (canDrawOverlays()) PanelWindowMode.SYSTEM else PanelWindowMode.APP
    }
}

internal sealed interface PanelPlace {

    data class AboveActivities(val displayId: Int) : PanelPlace

    data class InActivity(val activity: Activity, val offersOverlayPermission: Boolean) : PanelPlace
}
