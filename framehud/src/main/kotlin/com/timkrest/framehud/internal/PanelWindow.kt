// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.app.Activity
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import com.timkrest.framehud.ui.DraggableLayout
import com.timkrest.framehud.ui.GrabbedPanel
import kotlin.math.roundToInt

@MainThread
internal class PanelWindow(
    private val context: Context,
    val mode: PanelWindowMode,
    startPosition: PanelPosition?,
    content: View,
) {

    private val windowManager = requireNotNull(context.getSystemService(WindowManager::class.java))

    private val layoutParams = WindowManager.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        mode.windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply {
        val density = context.resources.displayMetrics.density
        val minVisiblePx = (MIN_VISIBLE_DP * density).roundToInt()
        val start = (startPosition ?: defaultPosition(density))
            .insideHost(host = hostSize(), panel = SizePx(minVisiblePx, minVisiblePx))
        gravity = Gravity.TOP or Gravity.END
        x = start.x
        y = start.y
        title = LOG_TAG
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = insetsTheHostLosesTo()
            isFitInsetsIgnoringVisibility = true
        }
    }

    private var isAdded = false

    private var moveScheduled = false

    private val moveWindow = Runnable {
        moveScheduled = false
        guarded("moving the panel window") { windowManager.updateViewLayout(view, layoutParams) }
    }

    private val configurationCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) = keepInsideHost()

        @Suppress("OVERRIDE_DEPRECATION")
        override fun onLowMemory() = Unit
    }

    private val view = DraggableLayout(context).apply {
        addView(content)
        onGrab = ::grab
    }

    val position: PanelPosition
        get() = PanelPosition(x = layoutParams.x, y = layoutParams.y)

    fun belongsTo(mode: PanelWindowMode, activity: Activity): Boolean =
        this.mode == mode && (mode == PanelWindowMode.SYSTEM || context === activity)

    fun show(): Boolean {
        isAdded = guarded("adding the panel window") { windowManager.addView(view, layoutParams) }
        if (isAdded) context.registerComponentCallbacks(configurationCallbacks)
        return isAdded
    }

    fun dismiss() {
        if (!isAdded) return
        isAdded = false
        context.unregisterComponentCallbacks(configurationCallbacks)
        view.removeCallbacks(moveWindow)
        guarded("removing the panel window") { windowManager.removeViewImmediate(view) }
    }

    private fun grab(pointerX: Float, pointerY: Float): GrabbedPanel {
        val drag = PanelDrag(requested = position, host = hostSize(), panel = panelSize())
        return GrabbedPanel { x, y -> placeAt(drag.movedBy(rightPx = x - pointerX, downPx = y - pointerY)) }
    }

    private fun keepInsideHost() = placeAt(position.insideHost(host = hostSize(), panel = panelSize()))

    private fun placeAt(target: PanelPosition) {
        layoutParams.x = target.x
        layoutParams.y = target.y
        scheduleMove()
    }

    private fun scheduleMove() {
        if (moveScheduled) return
        moveScheduled = true
        view.postOnAnimation(moveWindow)
    }

    private fun panelSize() = SizePx(view.width, view.height)

    private fun hostSize(): SizePx {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val lost = metrics.windowInsets.getInsetsIgnoringVisibility(insetsTheHostLosesTo())
            return SizePx(
                width = metrics.bounds.width() - lost.left - lost.right,
                height = metrics.bounds.height() - lost.top - lost.bottom,
            )
        }
        val displayMetrics = context.resources.displayMetrics
        return SizePx(displayMetrics.widthPixels, displayMetrics.heightPixels)
    }

    private companion object {
        const val DEFAULT_END_MARGIN_DP = 8
        const val DEFAULT_TOP_MARGIN_DP = 48
        const val MIN_VISIBLE_DP = 48

        fun defaultPosition(density: Float): PanelPosition = PanelPosition(
            x = (DEFAULT_END_MARGIN_DP * density).roundToInt(),
            y = (DEFAULT_TOP_MARGIN_DP * density).roundToInt(),
        )

        @RequiresApi(Build.VERSION_CODES.R)
        fun insetsTheHostLosesTo(): Int = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
    }
}
