// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import kotlin.math.roundToInt

internal fun sameBudgetToTheMillisecond(a: Float?, b: Float?): Boolean =
    a != null && b != null && a.roundToInt() == b.roundToInt()
