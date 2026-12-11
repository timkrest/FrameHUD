// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable

@Immutable
@ConsistentCopyVisibility
public data class PhaseAverages private constructor(
    val unknownDelay: Float,
    val input: Float,
    val animation: Float,
    val layout: Float,
    val draw: Float,
    val sync: Float,
    val commandIssue: Float,
    val swapBuffers: Float,
    val gpu: Float?,
    val total: Float,
) {
    public val cpu: Float = input + animation + layout + draw

    public val render: Float = sync + commandIssue + swapBuffers

    public val unattributed: Float = (total - unknownDelay - cpu - render).coerceAtLeast(0f)

    public val bottleneckStage: PipelineStage = when {
        cpu >= render && cpu >= (gpu ?: 0f) -> PipelineStage.CPU
        render >= (gpu ?: 0f) -> PipelineStage.RENDER
        else -> PipelineStage.GPU
    }

    public val bottleneck: Float = when (bottleneckStage) {
        PipelineStage.CPU -> cpu
        PipelineStage.RENDER -> render
        PipelineStage.GPU -> gpu ?: 0f
    }

    public operator fun get(phase: FramePhase): Float? = when (phase) {
        FramePhase.UNKNOWN_DELAY -> unknownDelay
        FramePhase.INPUT -> input
        FramePhase.ANIMATION -> animation
        FramePhase.LAYOUT -> layout
        FramePhase.DRAW -> draw
        FramePhase.SYNC -> sync
        FramePhase.COMMAND_ISSUE -> commandIssue
        FramePhase.SWAP_BUFFERS -> swapBuffers
        FramePhase.GPU -> gpu
        FramePhase.TOTAL -> total
    }

    public companion object {
        public val EMPTY: PhaseAverages = of()

        @InternalFrameHudApi
        public fun of(
            unknownDelay: Float = 0f,
            input: Float = 0f,
            animation: Float = 0f,
            layout: Float = 0f,
            draw: Float = 0f,
            sync: Float = 0f,
            commandIssue: Float = 0f,
            swapBuffers: Float = 0f,
            gpu: Float? = null,
            total: Float = 0f,
        ): PhaseAverages = PhaseAverages(
            unknownDelay = unknownDelay,
            input = input,
            animation = animation,
            layout = layout,
            draw = draw,
            sync = sync,
            commandIssue = commandIssue,
            swapBuffers = swapBuffers,
            gpu = gpu,
            total = total,
        )

        @InternalFrameHudApi
        public fun of(average: (FramePhase) -> Float?): PhaseAverages {
            fun ms(phase: FramePhase) = average(phase) ?: 0f
            return PhaseAverages(
                unknownDelay = ms(FramePhase.UNKNOWN_DELAY),
                input = ms(FramePhase.INPUT),
                animation = ms(FramePhase.ANIMATION),
                layout = ms(FramePhase.LAYOUT),
                draw = ms(FramePhase.DRAW),
                sync = ms(FramePhase.SYNC),
                commandIssue = ms(FramePhase.COMMAND_ISSUE),
                swapBuffers = ms(FramePhase.SWAP_BUFFERS),
                gpu = average(FramePhase.GPU),
                total = ms(FramePhase.TOTAL),
            )
        }
    }
}
