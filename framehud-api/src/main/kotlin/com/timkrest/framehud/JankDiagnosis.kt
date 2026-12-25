// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import androidx.compose.runtime.Immutable
import com.timkrest.framehud.internal.MS_PER_SECOND
import com.timkrest.framehud.internal.formatInvariant
import com.timkrest.framehud.internal.lowercaseName
import kotlin.math.min

public sealed interface JankCause {

    public val summary: String

    public data object None : JankCause {
        override val summary: String get() = "no jank"
    }

    @ConsistentCopyVisibility
    public data class Thermal private constructor(val level: ThermalLevel) : JankCause {
        override val summary: String get() = "thermal throttling (${level.lowercaseName()})"

        public companion object {
            @InternalFrameHudApi
            public fun of(level: ThermalLevel): Thermal = Thermal(level = level)
        }
    }

    @ConsistentCopyVisibility
    public data class Gc private constructor(val recentTimePercent: Float) : JankCause {
        override val summary: String
            get() = formatInvariant("blocking GC took %.1f%% of the last few seconds", recentTimePercent)

        public companion object {
            @InternalFrameHudApi
            public fun of(recentTimePercent: Float): Gc = Gc(recentTimePercent = recentTimePercent)
        }
    }

    @ConsistentCopyVisibility
    public data class VsyncStarvation private constructor(val ticksPerSecond: Int, val refreshRateHz: Float) : JankCause {
        override val summary: String
            get() = formatInvariant("main thread handled %d ticks/s on a %.0f Hz display", ticksPerSecond, refreshRateHz)

        public companion object {
            @InternalFrameHudApi
            public fun of(ticksPerSecond: Int, refreshRateHz: Float): VsyncStarvation =
                VsyncStarvation(ticksPerSecond = ticksPerSecond, refreshRateHz = refreshRateHz)
        }
    }

    @ConsistentCopyVisibility
    public data class LateStart private constructor(val delayMs: Float) : JankCause {
        override val summary: String get() = formatInvariant("frames start %.1f ms late", delayMs)

        public companion object {
            @InternalFrameHudApi
            public fun of(delayMs: Float): LateStart = LateStart(delayMs = delayMs)
        }
    }

    @ConsistentCopyVisibility
    public data class Stage private constructor(val stage: PipelineStage, val averageMs: Float) : JankCause {
        override val summary: String
            get() = formatInvariant("%s bound, %.1f ms per late frame", stage.lowercaseName(), averageMs)

        public companion object {
            @InternalFrameHudApi
            public fun of(stage: PipelineStage, averageMs: Float): Stage = Stage(stage = stage, averageMs = averageMs)
        }
    }
}

public enum class JankSeverity {
    NONE,
    WARNING,
    SEVERE,
    ;

    public companion object {
        public const val WARNING_JANK_PERCENT: Float = 5f
        public const val SEVERE_JANK_PERCENT: Float = 20f

        public fun of(jankPercent: Float): JankSeverity = when {
            jankPercent >= SEVERE_JANK_PERCENT -> SEVERE
            jankPercent >= WARNING_JANK_PERCENT -> WARNING
            else -> NONE
        }
    }
}

@Immutable
@ConsistentCopyVisibility
public data class JankDiagnosis private constructor(
    val cause: JankCause,
    val severity: JankSeverity,
    val jankPercent: Float,
    val worstFrameMs: Float,
    val frameBudgetMs: Float,
) {
    public val summary: String
        get() = formatInvariant(
            "jank %.1f%%, worst %.1f ms of %.1f ms — %s",
            jankPercent,
            worstFrameMs,
            frameBudgetMs,
            cause.summary,
        )

    public companion object {
        public val NOT_MEASURED: JankDiagnosis = JankDiagnosis(
            cause = JankCause.None,
            severity = JankSeverity.NONE,
            jankPercent = 0f,
            worstFrameMs = 0f,
            frameBudgetMs = 0f,
        )

        @InternalFrameHudApi
        public fun of(
            cause: JankCause,
            severity: JankSeverity,
            jankPercent: Float,
            worstFrameMs: Float,
            frameBudgetMs: Float,
        ): JankDiagnosis = JankDiagnosis(
            cause = cause,
            severity = severity,
            jankPercent = jankPercent,
            worstFrameMs = worstFrameMs,
            frameBudgetMs = frameBudgetMs,
        )

        private const val MIN_RECENT_GC_PERCENT = 2f

        private const val VSYNC_STARVATION_RATIO = 0.7f

        @InternalFrameHudApi
        public fun of(
            metrics: PerformanceMetrics,
            memory: MemoryStats,
            thermal: ThermalStats,
            choreographerTicksPerSecond: Int,
        ): JankDiagnosis {
            val severity = JankSeverity.of(metrics.window.jankPercent)
            val latePhases = metrics.window.lateFramePhases
            val display = metrics.display
            val cause = when {
                severity == JankSeverity.NONE -> JankCause.None
                thermal.level.isThrottling -> JankCause.Thermal.of(thermal.level)
                memory.recentBlockingGcPercent >= MIN_RECENT_GC_PERCENT ->
                    JankCause.Gc.of(memory.recentBlockingGcPercent)

                isVsyncStarved(choreographerTicksPerSecond, display) ->
                    JankCause.VsyncStarvation.of(choreographerTicksPerSecond, display.refreshRateHz)

                latePhases.culprit == FramePhase.UNKNOWN_DELAY -> JankCause.LateStart.of(latePhases.unknownDelayMs)

                else -> JankCause.Stage.of(latePhases.bottleneckStage, latePhases.bottleneckMs)
            }
            return JankDiagnosis(
                cause = cause,
                severity = severity,
                jankPercent = metrics.window.jankPercent,
                worstFrameMs = metrics.window.worstFrameMs,
                frameBudgetMs = metrics.window.frameBudgetMs,
            )
        }

        private fun isVsyncStarved(choreographerTicksPerSecond: Int, display: DisplayInfo): Boolean =
            choreographerTicksPerSecond > 0 &&
                choreographerTicksPerSecond < frameRateAskedOfTheAppHz(display) * VSYNC_STARVATION_RATIO

        private fun frameRateAskedOfTheAppHz(display: DisplayInfo): Float {
            if (display.frameBudgetMs <= 0f) return display.refreshRateHz
            return min(display.refreshRateHz, MS_PER_SECOND / display.frameBudgetMs)
        }
    }
}
