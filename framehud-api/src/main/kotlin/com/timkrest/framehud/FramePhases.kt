// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable

@Immutable
@ConsistentCopyVisibility
public data class FramePhases private constructor(
    val unknownDelay: MetricValue,
    val input: MetricValue,
    val animation: MetricValue,
    val layout: MetricValue,
    val draw: MetricValue,
    val sync: MetricValue,
    val commandIssue: MetricValue,
    val swapBuffers: MetricValue,
    val gpu: MetricValue?,
    val total: MetricValue,
    val overrun: MetricValue,
) {
    public val cpu: MetricValue = input + animation + layout + draw

    public val render: MetricValue = sync + commandIssue + swapBuffers

    public val unattributed: MetricValue =
        total - unknownDelay - cpu - sync - commandIssue - longerOf(swapBuffers, gpu ?: MetricValue.ZERO)

    public val bottleneckStage: PipelineStage = PhaseAverages.of { phase -> get(phase)?.averageMs }.bottleneckStage

    public val bottleneck: MetricValue = when (bottleneckStage) {
        PipelineStage.CPU -> cpu
        PipelineStage.RENDER -> render
        PipelineStage.GPU -> gpu?.let { MetricValue.of(currentMs = it.currentMs, averageMs = it.averageMs) } ?: MetricValue.ZERO
    }

    public operator fun get(phase: FramePhase): MetricValue? = when (phase) {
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
        public val EMPTY: FramePhases = of()

        @InternalFrameHudApi
        public fun of(
            unknownDelay: MetricValue = MetricValue.ZERO,
            input: MetricValue = MetricValue.ZERO,
            animation: MetricValue = MetricValue.ZERO,
            layout: MetricValue = MetricValue.ZERO,
            draw: MetricValue = MetricValue.ZERO,
            sync: MetricValue = MetricValue.ZERO,
            commandIssue: MetricValue = MetricValue.ZERO,
            swapBuffers: MetricValue = MetricValue.ZERO,
            gpu: MetricValue? = null,
            total: MetricValue = MetricValue.ZERO,
            overrun: MetricValue = MetricValue.ZERO,
        ): FramePhases = FramePhases(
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
            overrun = overrun,
        )
    }
}

public enum class PipelineStage(public val phases: List<FramePhase>) {
    CPU(listOf(FramePhase.INPUT, FramePhase.ANIMATION, FramePhase.LAYOUT, FramePhase.DRAW)),
    RENDER(listOf(FramePhase.SYNC, FramePhase.COMMAND_ISSUE, FramePhase.SWAP_BUFFERS)),
    GPU(listOf(FramePhase.GPU)),
}
