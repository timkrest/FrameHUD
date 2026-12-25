// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import com.timkrest.framehud.FramePhase
import com.timkrest.framehud.PhaseAverages
import com.timkrest.framehud.PipelineStage

internal fun FramePhase.panelLabel(): String = when (this) {
    FramePhase.UNKNOWN_DELAY -> LABEL_DELAY
    FramePhase.INPUT -> LABEL_INPUT
    FramePhase.ANIMATION -> LABEL_ANIMATION
    FramePhase.LAYOUT -> LABEL_LAYOUT
    FramePhase.DRAW -> LABEL_DRAW
    FramePhase.SYNC -> LABEL_SYNC
    FramePhase.COMMAND_ISSUE -> LABEL_COMMAND
    FramePhase.SWAP_BUFFERS -> LABEL_SWAP
    FramePhase.GPU -> LABEL_GPU
    FramePhase.TOTAL -> LABEL_TOTAL
}

internal fun PhaseAverages.withoutHostPhases(): PhaseAverages =
    PhaseAverages.of { phase -> get(phase).takeUnless { phase in HOST_PHASES } }

private val HOST_PHASES = PipelineStage.RENDER.phases + PipelineStage.GPU.phases

internal val LONGEST_PHASE_LABEL: String = FramePhase.entries.map { it.panelLabel() }.maxBy { it.length }
