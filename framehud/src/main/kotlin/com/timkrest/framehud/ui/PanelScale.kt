// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.res.Resources
import android.util.TypedValue
import kotlin.math.roundToInt

internal class PanelScale(resources: Resources) {

    private val metrics = resources.displayMetrics

    fun dp(value: Float): Float = value * metrics.density

    fun dpPx(value: Float): Int = dp(value).roundToInt()

    fun sp(value: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, metrics)
}
