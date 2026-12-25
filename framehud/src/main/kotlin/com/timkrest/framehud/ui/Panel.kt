// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import androidx.annotation.MainThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@MainThread
internal class Panel(context: Context) : FrameLayout(context) {

    private lateinit var updates: Flow<PanelContent>

    private lateinit var actions: PanelActions

    private var mini = MiniPanel(context)

    private var readings = ReadingsPanel(context)

    private val frame = GradientDrawable().apply { setColor(OverlayBackground) }

    private lateinit var shown: PanelContent

    private var hasFrozenBorder = false

    private var following: Job? = null

    private var builtFor = scaleOf(resources.configuration)

    init {
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        layoutDirection = LAYOUT_DIRECTION_LTR
        background = frame
        clipToOutline = true
    }

    fun bind(initial: PanelContent, updates: Flow<PanelContent>, actions: PanelActions) {
        this.updates = updates
        this.actions = actions
        setOnClickListener { actions.showNextDetail() }
        setOnLongClickListener {
            parent.requestDisallowInterceptTouchEvent(true)
            actions.toggleFrozen()
            true
        }
        layOut()
        show(initial)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) follow() else unfollow()
    }

    override fun onDetachedFromWindow() {
        unfollow()
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val scale = scaleOf(newConfig)
        if (scale == builtFor) return
        builtFor = scale
        mini = MiniPanel(context)
        readings = ReadingsPanel(context)
        layOut()
        show(shown)
    }

    private fun layOut() {
        val scale = PanelScale(resources)
        val padding = scale.dpPx(PANEL_PADDING_DP)
        setPadding(padding, padding, padding, padding)
        frame.cornerRadius = scale.dp(PANEL_CORNER_RADIUS_DP)
        drawBorder()
        readings.addButtons(actions)
        removeAllViews()
        addView(mini)
        addView(readings)
        leaveFrameRateToTheApp()
    }

    private fun follow() {
        if (following != null) return
        following = CoroutineScope(Dispatchers.Main.immediate).launch { updates.collect(::show) }
    }

    private fun unfollow() {
        following?.cancel()
        following = null
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.contentDescription = shown.spoken
    }

    private fun show(content: PanelContent) {
        shown = content
        if (content.isFrozen != hasFrozenBorder) {
            hasFrozenBorder = content.isFrozen
            drawBorder()
        }
        mini.visibility = visibleWhen(content is PanelContent.Mini)
        readings.visibility = visibleWhen(content is PanelContent.Readings)
        when (content) {
            is PanelContent.Mini -> mini.show(content)
            is PanelContent.Readings -> readings.show(content)
        }
    }

    private fun drawBorder() =
        frame.setStroke(if (hasFrozenBorder) PanelScale(resources).dpPx(PANEL_BORDER_WIDTH_DP) else 0, TextFrozen)

    private fun visibleWhen(shown: Boolean): Int = if (shown) View.VISIBLE else View.GONE

    private fun scaleOf(configuration: Configuration) =
        Triple(configuration.densityDpi, configuration.fontScale, configuration.screenWidthDp)
}
