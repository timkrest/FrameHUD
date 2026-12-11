// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.util.Log
import androidx.annotation.WorkerThread
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.FrameHudEvent
import com.timkrest.framehud.FrameHudEventListener
import com.timkrest.framehud.IntervalStats
import com.timkrest.framehud.JankDiagnosis
import com.timkrest.framehud.ThermalLevel

@WorkerThread
internal class EventDispatcher(
    private val clock: MetricsClock,
    private val config: () -> FrameHudConfig,
    private val onSlowListener: (callMs: Float) -> Unit,
) {

    var isInBurst: Boolean = false
        private set

    private var lastFrozenFrames = 0
    private var lastThermalLevel = ThermalLevel.UNKNOWN

    fun onFirstFrame(timeToDisplayMs: Float, screen: String?, context: Map<String, String>) {
        emit(FrameHudEvent.FirstFrame.of(timeToDisplayMs = timeToDisplayMs, screen = screen, context = context))
    }

    fun onUsableFrame(timeToUsableMs: Float, screen: String?, context: Map<String, String>) {
        emit(FrameHudEvent.UsableFrame.of(timeToUsableMs = timeToUsableMs, screen = screen, context = context))
    }

    fun onSample(
        diagnosis: JankDiagnosis,
        isJankBurst: Boolean,
        frozenFrames: Int,
        thermalLevel: ThermalLevel,
        origin: EventOrigin,
    ): FrameHudEvent.IncidentTrigger? {
        val burst = takeBurst(diagnosis, isJankBurst, origin)?.also(::emit)
        val frozen = takeFrozenFrames(frozenFrames, origin)?.also(::emit)
        takeThermalChange(thermalLevel, origin)?.also(::emit)
        return burst ?: frozen
    }

    private fun takeBurst(
        diagnosis: JankDiagnosis,
        isJankBurst: Boolean,
        origin: EventOrigin,
    ): FrameHudEvent.JankBurst? {
        val wasInBurst = isInBurst
        isInBurst = isJankBurst
        if (wasInBurst || !isInBurst) return null
        return FrameHudEvent.JankBurst.of(
            diagnosis = diagnosis,
            screen = origin.screen,
            mark = origin.mark,
            context = origin.context,
        )
    }

    private fun takeFrozenFrames(frozenFrames: Int, origin: EventOrigin): FrameHudEvent.FrozenFrames? {
        val added = frozenFrames - lastFrozenFrames
        lastFrozenFrames = frozenFrames
        if (added <= 0) return null
        return FrameHudEvent.FrozenFrames.of(
            count = added,
            screen = origin.screen,
            mark = origin.mark,
            context = origin.context,
        )
    }

    private fun takeThermalChange(thermalLevel: ThermalLevel, origin: EventOrigin): FrameHudEvent.ThermalChanged? {
        if (thermalLevel == lastThermalLevel) return null
        val isFirstReading = lastThermalLevel == ThermalLevel.UNKNOWN
        lastThermalLevel = thermalLevel
        if (isFirstReading && !thermalLevel.isThrottling) return null
        return FrameHudEvent.ThermalChanged.of(
            level = thermalLevel,
            screen = origin.screen,
            mark = origin.mark,
            context = origin.context,
        )
    }

    fun endBurst() {
        isInBurst = false
    }

    fun onScreenEnded(
        listenersWhenItEnded: List<FrameHudEventListener>,
        stats: IntervalStats,
        screen: String?,
        context: Map<String, String>,
    ) {
        if (stats.frames > 0) {
            listenersWhenItEnded.emit(
                FrameHudEvent.ScreenEnded.of(stats = stats, screen = screen, context = context),
            )
        }
    }

    fun onMarkEnded(
        listenersWhenItEnded: List<FrameHudEventListener>,
        stats: IntervalStats,
        mark: String,
        screen: String?,
        context: Map<String, String>,
    ) {
        listenersWhenItEnded.emit(
            FrameHudEvent.MarkEnded.of(stats = stats, mark = mark, screen = screen, context = context),
        )
    }

    fun onInternalFailure(what: String, error: Throwable, origin: EventOrigin) {
        emit(
            FrameHudEvent.InternalFailure.of(
                what = what,
                error = error,
                screen = origin.screen,
                mark = origin.mark,
                context = origin.context,
            ),
        )
    }

    fun reset() {
        isInBurst = false
        lastFrozenFrames = 0
        lastThermalLevel = ThermalLevel.UNKNOWN
    }

    private fun emit(event: FrameHudEvent) {
        config().eventListeners.emit(event)
    }

    private fun List<FrameHudEventListener>.emit(event: FrameHudEvent) {
        forEach { listener ->
            val startNs = clock.nanoTime()
            try {
                listener.onEvent(event)
            } catch (e: Exception) {
                warnAbout(listener, event, e)
            } catch (e: LinkageError) {
                warnAbout(listener, event, e)
            }
            val elapsedMs = (clock.nanoTime() - startNs) / NS_PER_MS
            if (elapsedMs > SLOW_LISTENER_THRESHOLD_MS) onSlowListener(elapsedMs)
        }
    }

    private fun warnAbout(listener: FrameHudEventListener, event: FrameHudEvent, thrown: Throwable) {
        Log.w(LOG_TAG, "Listener ${listener.javaClass.name} threw on $event", thrown)
    }

    private companion object {
        const val SLOW_LISTENER_THRESHOLD_MS = 50f
    }
}
