// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

internal const val NO_DEADLINE_NS: Long = 0L

internal const val UNKNOWN_REFRESH_RATE_HZ: Float = 0f

internal const val NOT_JUDGED_BY_DISPLAY_HZ: Float = 0f

internal fun displayBudgetMs(deadlineNs: Long, refreshRateHz: Float): Float =
    if (deadlineNs > NO_DEADLINE_NS) deadlineNs / NS_PER_MS else MS_PER_SECOND / refreshRateHz

internal fun displayRateJudgingHz(fixedBudgetMs: Float?, refreshRateHz: Float): Float =
    if (fixedBudgetMs == null) refreshRateHz else NOT_JUDGED_BY_DISPLAY_HZ
