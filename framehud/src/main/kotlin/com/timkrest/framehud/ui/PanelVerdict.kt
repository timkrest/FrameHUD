// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.FrameWindowStats
import com.timkrest.framehud.JankSeverity

internal sealed interface PanelVerdict {
    data object Ok : PanelVerdict

    data class Attention(
        val phase: FramePhase,
        val lateFrameAverageMs: Float,
        val isSevere: Boolean,
    ) : PanelVerdict
}

internal fun panelVerdict(window: FrameWindowStats, isEmulator: Boolean = false): PanelVerdict {
    val severity = JankSeverity.of(window.jankPercent)
    if (severity == JankSeverity.NONE) return PanelVerdict.Ok
    val latePhases = if (isEmulator) window.lateFramePhases.withoutHostPhases() else window.lateFramePhases
    return PanelVerdict.Attention(
        phase = latePhases.culprit,
        lateFrameAverageMs = latePhases[latePhases.culprit] ?: 0f,
        isSevere = severity == JankSeverity.SEVERE,
    )
}
