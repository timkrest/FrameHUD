// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import kotlin.math.abs

internal fun fixed(value: Float, decimals: Int): String {
    val scale = POWERS_OF_TEN[decimals]
    val scaled = (abs(value.toDouble()) * scale + ROUND_HALF_UP).toLong()
    val sign = if (value < 0f && scaled > 0L) "-" else ""
    if (decimals == 0) return "$sign$scaled"
    val fraction = (scaled % scale).toString().padStart(decimals, '0')
    return "$sign${scaled / scale}.$fraction"
}

private const val ROUND_HALF_UP = 0.5

private val POWERS_OF_TEN = longArrayOf(1L, 10L, 100L)
