// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.content.Context
import android.graphics.PointF
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.hypot

internal class DraggableLayout(context: Context) : FrameLayout(context) {

    var onGrab: ((pointerX: Float, pointerY: Float) -> GrabbedPanel)? = null

    private val touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop

    private var pressedAt: PointF? = null

    private var grabbed: GrabbedPanel? = null

    init {
        leaveFrameRateToTheApp()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                grabbed = null
                pressedAt = PointF(event.rawX, event.rawY)
            }
            MotionEvent.ACTION_MOVE -> {
                if (grabbed == null && isPastSlop(event)) grab(event)
                grabbed?.let {
                    it.follow(event.rawX, event.rawY)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressedAt = null
                if (grabbed != null) {
                    grabbed = null
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
        if (disallowIntercept) pressedAt = null
    }

    private fun isPastSlop(event: MotionEvent): Boolean {
        val from = pressedAt ?: return false
        return hypot(event.rawX - from.x, event.rawY - from.y) > touchSlopPx
    }

    private fun grab(event: MotionEvent) {
        grabbed = onGrab?.invoke(event.rawX, event.rawY)
        cancelPress(event)
    }

    private fun cancelPress(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }
}
