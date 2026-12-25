// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.PhaseAverages

internal fun JsonObjectScope.putPhaseAverages(phases: PhaseAverages) {
    for (phase in FramePhase.entries) put(phase.jsonKey(), phases[phase])
}

internal fun JsonValue.Obj.phaseAverages(): PhaseAverages? {
    for (phase in FramePhase.entries) {
        val valid = when (val average = members[phase.jsonKey()]) {
            is JsonValue.Num -> average.value.isFinite() && average.value >= 0.0
            JsonValue.Null -> phase == FramePhase.GPU
            else -> false
        }
        if (!valid) return null
    }
    return PhaseAverages.of { phase -> float(phase.jsonKey()) }
}

internal fun FramePhase.jsonName(): String = when (this) {
    FramePhase.UNKNOWN_DELAY -> "unknownDelay"
    FramePhase.INPUT -> "input"
    FramePhase.ANIMATION -> "animation"
    FramePhase.LAYOUT -> "layout"
    FramePhase.DRAW -> "draw"
    FramePhase.SYNC -> "sync"
    FramePhase.COMMAND_ISSUE -> "commandIssue"
    FramePhase.SWAP_BUFFERS -> "swapBuffers"
    FramePhase.GPU -> "gpu"
    FramePhase.TOTAL -> "total"
}

private fun FramePhase.jsonKey(): String = "${jsonName()}Ms"
