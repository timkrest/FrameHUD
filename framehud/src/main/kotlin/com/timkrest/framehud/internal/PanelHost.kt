// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.os.Build
import android.util.Log
import androidx.annotation.ChecksSdkIntAtLeast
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

    @SuppressLint("StaticFieldLeak")
    private var window: PanelWindow? = null

    private class Placing(val mode: PanelWindowMode, val activity: Activity, val job: Job) {
        fun isFor(mode: PanelWindowMode, activity: Activity) = this.mode == mode && this.activity === activity
    }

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

    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.O)
    private val canRequestOverlayPermission: Boolean
        get() = FrameHud.config.overlayMode == OverlayMode.PREFER_SYSTEM &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    override fun sync() {
        leaving?.cancel()
        refreshIntervalMs.value = FrameHud.config.metricsThrottleIntervalMs
        val mode = panelWindowMode(FrameHud.config) { canDrawOverlays(application) }
        val activity = FrameHud.focusedActivity
        when {
            mode == null -> dismiss()
            activity == null -> leaveActivity(mode)
            window?.belongsTo(mode, activity) == true -> Unit
            placing?.isFor(mode, activity) == true -> Unit
            else -> {
                dismiss()
                place(mode, activity)
            }
        }
    }

    private fun leaveActivity(mode: PanelWindowMode) {
        val isAboveActivities = mode == PanelWindowMode.SYSTEM && window?.mode == PanelWindowMode.SYSTEM
        if (!isAboveActivities) {
            dismiss()
            return
        }
        leaving = scope.launch {
            delay(NEXT_ACTIVITY_GRACE_MS)
            dismiss()
        }
    }

    private fun place(mode: PanelWindowMode, activity: Activity) {
        val job = scope.launch {
            activity.window.decorView.awaitFirstDraw()
            val initial = content.first()
            placing = null
            show(mode, activity, initial)
        }
        placing = Placing(mode, activity, job)
    }

    private fun show(mode: PanelWindowMode, activity: Activity, initial: PanelContent) {
        val canRequest = mode == PanelWindowMode.APP && canRequestOverlayPermission
        if (canRequest) logAppWindowFallbackOnce()
        val context = when (mode) {
            PanelWindowMode.SYSTEM -> systemOverlayContext(application, shownOver = activity)
            PanelWindowMode.APP -> activity
        }
        val panel = Panel(context).apply { bind(initial, updates = content, actions = panelActions(canRequest)) }
        val created = PanelWindow(context = context, mode = mode, startPosition = lastPosition, content = panel)
        if (created.show()) window = created
    }

    private fun dismiss() {
        placing?.job?.cancel()
        placing = null
        window?.let { current ->
            lastPosition = current.position
            current.dismiss()
        }
        window = null
    }

    private fun panelActions(canRequest: Boolean) = PanelActions(
        showNextDetail = { detail.value = detail.value.next() },
        toggleView = { view.value = view.value.next() },
        toggleFrozen = FrameHud::toggleFreeze,
        reset = FrameHud::reset,
        requestOverlayPermission = if (canRequest) ::requestOverlayPermission else null,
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
