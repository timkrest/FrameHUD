// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable
import kotlin.math.max

@Immutable
@ConsistentCopyVisibility
public data class PhaseAverages private constructor(
    val unknownDelayMs: Float,
    val inputMs: Float,
    val animationMs: Float,
    val layoutMs: Float,
    val drawMs: Float,
    val syncMs: Float,
    val commandIssueMs: Float,
    val swapBuffersMs: Float,
    val gpuMs: Float?,
    val totalMs: Float,
) {
    public val cpuMs: Float = inputMs + animationMs + layoutMs + drawMs

    public val renderMs: Float = syncMs + commandIssueMs + swapBuffersMs

    public val unattributedMs: Float =
        (totalMs - unknownDelayMs - cpuMs - syncMs - commandIssueMs - max(swapBuffersMs, gpuMs ?: 0f)).coerceAtLeast(0f)

    public val bottleneckStage: PipelineStage = when {
        cpuMs >= renderMs && cpuMs >= (gpuMs ?: 0f) -> PipelineStage.CPU
        renderMs >= (gpuMs ?: 0f) -> PipelineStage.RENDER
        else -> PipelineStage.GPU
    }

    public val bottleneckMs: Float = when (bottleneckStage) {
        PipelineStage.CPU -> cpuMs
        PipelineStage.RENDER -> renderMs
        PipelineStage.GPU -> gpuMs ?: 0f
    }

    public val culprit: FramePhase =
        if (unknownDelayMs > bottleneckMs) {
            FramePhase.UNKNOWN_DELAY
        } else {
            bottleneckStage.phases.maxBy { get(it) ?: 0f }
        }

    public operator fun get(phase: FramePhase): Float? = when (phase) {
        FramePhase.UNKNOWN_DELAY -> unknownDelayMs
        FramePhase.INPUT -> inputMs
        FramePhase.ANIMATION -> animationMs
        FramePhase.LAYOUT -> layoutMs
        FramePhase.DRAW -> drawMs
        FramePhase.SYNC -> syncMs
        FramePhase.COMMAND_ISSUE -> commandIssueMs
        FramePhase.SWAP_BUFFERS -> swapBuffersMs
        FramePhase.GPU -> gpuMs
        FramePhase.TOTAL -> totalMs
    }

    public companion object {
        public val EMPTY: PhaseAverages = of()

        @InternalFrameHudApi
        public fun of(
            unknownDelayMs: Float = 0f,
            inputMs: Float = 0f,
            animationMs: Float = 0f,
            layoutMs: Float = 0f,
            drawMs: Float = 0f,
            syncMs: Float = 0f,
            commandIssueMs: Float = 0f,
            swapBuffersMs: Float = 0f,
            gpuMs: Float? = null,
            totalMs: Float = 0f,
        ): PhaseAverages = PhaseAverages(
            unknownDelayMs = unknownDelayMs,
            inputMs = inputMs,
            animationMs = animationMs,
            layoutMs = layoutMs,
            drawMs = drawMs,
            syncMs = syncMs,
            commandIssueMs = commandIssueMs,
            swapBuffersMs = swapBuffersMs,
            gpuMs = gpuMs,
            totalMs = totalMs,
        )

        @InternalFrameHudApi
        public fun of(average: (FramePhase) -> Float?): PhaseAverages {
            fun ms(phase: FramePhase) = average(phase) ?: 0f
            return PhaseAverages(
                unknownDelayMs = ms(FramePhase.UNKNOWN_DELAY),
                inputMs = ms(FramePhase.INPUT),
                animationMs = ms(FramePhase.ANIMATION),
                layoutMs = ms(FramePhase.LAYOUT),
                drawMs = ms(FramePhase.DRAW),
                syncMs = ms(FramePhase.SYNC),
                commandIssueMs = ms(FramePhase.COMMAND_ISSUE),
                swapBuffersMs = ms(FramePhase.SWAP_BUFFERS),
                gpuMs = average(FramePhase.GPU),
                totalMs = ms(FramePhase.TOTAL),
            )
        }
    }
}
