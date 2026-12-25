// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.os.Build
import android.util.Log
import androidx.annotation.MainThread
import com.timkrest.framehud.FrameHud
import com.timkrest.framehud.FrameHudPanel
import com.timkrest.framehud.IntervalReport
import com.timkrest.framehud.OverlayMode
import com.timkrest.framehud.ui.Panel
import com.timkrest.framehud.ui.PanelActions
import com.timkrest.framehud.ui.PanelContent
import com.timkrest.framehud.ui.PanelControls
import com.timkrest.framehud.ui.PanelDetail
import com.timkrest.framehud.ui.PanelReadings
import com.timkrest.framehud.ui.PanelView
import com.timkrest.framehud.ui.panelContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

@MainThread
internal class PanelHost(private val application: Application) : FrameHudPanel {

    private class Shown(val place: PanelPlace, val window: PanelWindow)

    private class Placing(val place: PanelPlace, val afterDrawOf: Activity, val job: Job)

    @SuppressLint("StaticFieldLeak")
    private var shown: Shown? = null

    private var placing: Placing? = null

    private var leaving: Job? = null

    private val scope = MainScope()

    private var lastPosition: PanelPosition? = null

    private var hasLoggedAppWindowFallback = false

    private val detail = MutableStateFlow(PanelDetail.FULL)

    private val view = MutableStateFlow(PanelView.METRICS)

    private val screensWhileListed: Flow<List<IntervalReport>> = channelFlow {
        view.collectLatest { shown ->
            if (shown == PanelView.SCREENS) FrameHud.metrics.collect { send(FrameHud.screens()) } else send(emptyList())
        }
    }

    private val refreshIntervalMs = MutableStateFlow(FrameHud.config.metricsThrottleIntervalMs)

    private val readings: Flow<PanelReadings> = combine(
        FrameHud.metrics,
        FrameHud.memoryStats,
        FrameHud.thermalStats,
        FrameHud.processStats,
        FrameHud.counters,
        ::PanelReadings,
    )

    private val content: Flow<PanelContent> = combine(
        combine(readings, FrameHud.choreographerTicksPerSecond, ::Pair)
            .atMostEvery(refreshIntervalMs),
        combine(view, detail, FrameHud.isFrozen, ::PanelControls),
        FrameHud.activeMark,
        screensWhileListed,
    ) { (readings, ticksPerSecond), controls, activeMark, screens ->
        panelContent(
            readings = readings,
            controls = controls,
            choreographerTicksPerSecond = ticksPerSecond,
            activeMark = activeMark,
            screens = screens,
            isEmulator = isEmulatorDevice,
        )
    }
        .distinctUntilChanged()
        .conflate()
        .flowOn(Dispatchers.Default)

    override fun sync() {
        refreshIntervalMs.value = FrameHud.config.metricsThrottleIntervalMs
        val mode = panelWindowMode(FrameHud.config) { canDrawOverlays(application) }
        val activity = FrameHud.focusedActivity
        if (mode == PanelWindowMode.SYSTEM && activity == null && shown?.place is PanelPlace.AboveActivities) {
            leaveUnlessAnotherActivityComes()
            return
        }
        leaving?.cancel()
        leaving = null
        if (mode == null || activity == null) {
            dismiss()
            return
        }
        val place = placeOver(activity, mode)
        val isPlacing = placing?.let { it.place == place && it.afterDrawOf === activity } == true
        if (shown?.place == place || isPlacing) return
        dismiss()
        placeAfterFirstDraw(activity, place)
    }

    private fun placeOver(activity: Activity, mode: PanelWindowMode): PanelPlace = when (mode) {
        PanelWindowMode.SYSTEM -> PanelPlace.AboveActivities(overlayDisplayId(activity))
        PanelWindowMode.APP -> PanelPlace.InActivity(
            activity = activity,
            offersOverlayPermission = FrameHud.config.overlayMode == OverlayMode.PREFER_SYSTEM &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
        )
    }

    private fun leaveUnlessAnotherActivityComes() {
        if (leaving != null) return
        leaving = scope.launch {
            delay(NEXT_ACTIVITY_GRACE_MS)
            leaving = null
            dismiss()
        }
    }

    private fun placeAfterFirstDraw(activity: Activity, place: PanelPlace) {
        val job = scope.launch {
            activity.window.decorView.awaitFirstDraw()
            val initial = content.first()
            placing = null
            val mode = panelWindowMode(FrameHud.config) { canDrawOverlays(application) }
            if (mode != null && placeOver(activity, mode) == place) show(activity, place, initial) else sync()
        }
        placing = Placing(place, afterDrawOf = activity, job)
    }

    private fun show(activity: Activity, place: PanelPlace, initial: PanelContent) {
        val offersPermission = place is PanelPlace.InActivity && place.offersOverlayPermission
        if (offersPermission) logAppWindowFallbackOnce()
        val (context, mode) = when (place) {
            is PanelPlace.AboveActivities -> systemOverlayContext(application, shownOver = activity) to PanelWindowMode.SYSTEM
            is PanelPlace.InActivity -> place.activity to PanelWindowMode.APP
        }
        val panel = Panel(context).apply { bind(initial, updates = content, actions = panelActions(offersPermission)) }
        val window = PanelWindow(context = context, mode = mode, startPosition = lastPosition, content = panel)
        if (window.show()) shown = Shown(place, window)
    }

    private fun dismiss() {
        placing?.job?.cancel()
        placing = null
        shown?.window?.let { window ->
            lastPosition = window.position
            window.dismiss()
        }
        shown = null
    }

    private fun panelActions(offersPermission: Boolean) = PanelActions(
        showNextDetail = { detail.value = detail.value.next() },
        toggleView = { view.value = view.value.next() },
        toggleFrozen = FrameHud::toggleFreeze,
        reset = FrameHud::reset,
        requestOverlayPermission = if (offersPermission) ::requestOverlayPermission else null,
    )

    private fun requestOverlayPermission() {
        FrameHud.focusedActivity?.let(::openOverlayPermissionSettings)
    }

    private fun logAppWindowFallbackOnce() {
        if (hasLoggedAppWindowFallback) return
        hasLoggedAppWindowFallback = true
        Log.i(LOG_TAG, "No SYSTEM_ALERT_WINDOW permission: the panel stays inside the app window")
    }

    private companion object {
        const val NEXT_ACTIVITY_GRACE_MS = 300L
    }
}
