// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

@MainThread
internal class PanelHost(private val application: Application) : FrameHudPanel {

    @SuppressLint("StaticFieldLeak")
    private var window: PanelWindow? = null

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
    }.distinctUntilChanged()

    private val mainHandler = Handler(Looper.getMainLooper())

    private val hideInBackground = Runnable { window?.setVisible(false) }

    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.O)
    private val canRequestOverlayPermission: Boolean
        get() = FrameHud.config.overlayMode == OverlayMode.PREFER_SYSTEM &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    override fun onConfigChanged() {
        refreshIntervalMs.value = FrameHud.config.metricsThrottleIntervalMs
        if (!FrameHud.config.enabled) {
            dismiss()
            return
        }
        dismissIfWindowModeChanged()
        show()
    }

    override fun onScreenFocused() {
        cancelPendingHide()
        if (FrameHud.config.enabled) {
            dismissIfWindowModeChanged()
            show()
        }
        window?.setVisible(true)
    }

    override fun onScreenLost() {
        if (window?.mode == PanelWindowMode.APP) {
            dismiss()
        } else {
            mainHandler.postDelayed(hideInBackground, BACKGROUND_HIDE_DELAY_MS)
        }
    }

    private fun show() {
        cancelPendingHide()
        if (window != null) return
        val mode = resolveWindowMode()
        val windowContext = when (mode) {
            PanelWindowMode.SYSTEM -> systemOverlayContext(application, FrameHud.focusedActivity)
            PanelWindowMode.APP -> FrameHud.focusedActivity ?: return
        }
        if (mode == PanelWindowMode.APP && canRequestOverlayPermission) logAppWindowFallbackOnce()
        val created = createWindow(context = windowContext, mode = mode)
        if (created.show()) window = created
    }

    private fun dismiss() {
        cancelPendingHide()
        window?.let { current ->
            lastPosition = current.position
            current.dismiss()
        }
        window = null
    }

    private fun dismissIfWindowModeChanged() {
        val current = window ?: return
        if (current.mode != resolveWindowMode()) dismiss()
    }

    private fun cancelPendingHide() {
        mainHandler.removeCallbacks(hideInBackground)
    }

    private fun createWindow(context: Context, mode: PanelWindowMode): PanelWindow {
        val canRequest = mode == PanelWindowMode.APP && canRequestOverlayPermission
        val panel = Panel(context).apply { bind(content, panelActions(canRequest)) }
        return PanelWindow(context = context, mode = mode, startPosition = lastPosition, content = panel)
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

    private fun resolveWindowMode(): PanelWindowMode =
        if (FrameHud.config.overlayMode == OverlayMode.PREFER_SYSTEM && canDrawOverlays(application)) {
            PanelWindowMode.SYSTEM
        } else {
            PanelWindowMode.APP
        }

    private fun logAppWindowFallbackOnce() {
        if (hasLoggedAppWindowFallback) return
        hasLoggedAppWindowFallback = true
        Log.i(LOG_TAG, "No SYSTEM_ALERT_WINDOW permission: the panel stays inside the app window")
    }

    private companion object {
        const val BACKGROUND_HIDE_DELAY_MS = 300L
    }
}
