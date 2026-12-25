// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.os.Build
import android.view.View
import android.view.ViewGroup

internal fun View.leaveFrameRateToTheApp() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
    if (this !is ViewGroup) return
    for (index in 0 until childCount) getChildAt(index).leaveFrameRateToTheApp()
}
