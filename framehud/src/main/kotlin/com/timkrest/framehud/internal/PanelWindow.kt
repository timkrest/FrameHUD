// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import androidx.annotation.MainThread
import com.timkrest.framehud.ui.DraggableLayout
import com.timkrest.framehud.ui.GrabbedPanel
import kotlin.math.roundToInt

internal data class PanelPosition(val x: Int, val y: Int)

internal enum class PanelWindowMode(val windowType: Int) {
    @SuppressLint("InlinedApi")
    SYSTEM(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY),
    APP(WindowManager.LayoutParams.TYPE_APPLICATION),
}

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
        val host = hostSize()
        val start = startPosition ?: defaultPosition(density)
        gravity = Gravity.TOP or Gravity.END
        x = start.x.insideHost(host.width, minVisiblePx)
        y = start.y.insideHost(host.height, minVisiblePx)
        title = LOG_TAG
    }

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

    fun show(): Boolean {
        context.registerComponentCallbacks(configurationCallbacks)
        if (guarded("adding the panel window") { windowManager.addView(view, layoutParams) }) return true
        dismiss()
        return false
    }

    fun setVisible(visible: Boolean) {
        view.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun dismiss() {
        context.unregisterComponentCallbacks(configurationCallbacks)
        view.removeCallbacks(moveWindow)
        if (view.isAttachedToWindow) {
            guarded("removing the panel window") { windowManager.removeViewImmediate(view) }
        }
    }

    private fun grab(pointerX: Float, pointerY: Float): GrabbedPanel {
        val grabbedFrom = position
        return GrabbedPanel { x, y ->
            placeAt(x = grabbedFrom.x - (x - pointerX), y = grabbedFrom.y + (y - pointerY))
        }
    }

    private fun keepInsideHost() = placeAt(x = layoutParams.x.toFloat(), y = layoutParams.y.toFloat())

    private fun placeAt(x: Float, y: Float) {
        val host = hostSize()
        layoutParams.x = x.roundToInt().insideHost(host.width, view.width)
        layoutParams.y = y.roundToInt().insideHost(host.height, view.height)
        scheduleMove()
    }

    private fun scheduleMove() {
        if (moveScheduled) return
        moveScheduled = true
        view.postOnAnimation(moveWindow)
    }

    private fun hostSize(): Size {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val bars = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
            return Size(
                metrics.bounds.width() - bars.left - bars.right,
                metrics.bounds.height() - bars.top - bars.bottom,
            )
        }
        val displayMetrics = context.resources.displayMetrics
        return Size(displayMetrics.widthPixels, displayMetrics.heightPixels)
    }

    private companion object {
        const val DEFAULT_END_MARGIN_DP = 8
        const val DEFAULT_TOP_MARGIN_DP = 48
        const val MIN_VISIBLE_DP = 48

        fun defaultPosition(density: Float): PanelPosition = PanelPosition(
            x = (DEFAULT_END_MARGIN_DP * density).roundToInt(),
            y = (DEFAULT_TOP_MARGIN_DP * density).roundToInt(),
        )
    }
}

internal fun Int.insideHost(hostSize: Int, panelSize: Int): Int =
    coerceIn(0, (hostSize - panelSize).coerceAtLeast(0))
