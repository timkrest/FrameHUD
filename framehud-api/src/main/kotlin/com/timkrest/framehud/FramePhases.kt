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
    private val current = PhaseAverages.of { phase -> get(phase)?.currentMs }

    private val average = PhaseAverages.of { phase -> get(phase)?.averageMs }

    public val cpu: MetricValue = MetricValue.of(current.cpuMs, average.cpuMs)

    public val render: MetricValue = MetricValue.of(current.renderMs, average.renderMs)

    public val unattributed: MetricValue = MetricValue.of(current.unattributedMs, average.unattributedMs)

    public val bottleneckStage: PipelineStage = average.bottleneckStage

    public val bottleneck: MetricValue = when (bottleneckStage) {
        PipelineStage.CPU -> cpu
        PipelineStage.RENDER -> render
        PipelineStage.GPU -> MetricValue.of(current.gpuMs ?: 0f, average.gpuMs ?: 0f)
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
