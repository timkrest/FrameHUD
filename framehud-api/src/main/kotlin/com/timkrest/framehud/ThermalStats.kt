// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable

@Immutable
@ConsistentCopyVisibility
public data class ThermalStats private constructor(
    val level: ThermalLevel,
    val headroom: Float?,
) {
    public companion object {
        public val EMPTY: ThermalStats = ThermalStats(level = ThermalLevel.UNKNOWN, headroom = null)

        @InternalFrameHudApi
        public fun of(level: ThermalLevel, headroom: Float?): ThermalStats =
            ThermalStats(level = level, headroom = headroom)
    }
}

public enum class ThermalLevel {
    UNKNOWN,
    NONE,
    LIGHT,
    MODERATE,
    SEVERE,
    CRITICAL,
    EMERGENCY,
    SHUTDOWN,
    ;

    public val isThrottling: Boolean get() = this >= MODERATE
}
