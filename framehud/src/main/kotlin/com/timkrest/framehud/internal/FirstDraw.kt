// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.MainThread
import kotlinx.coroutines.CompletableDeferred

@MainThread
internal suspend fun View.awaitFirstDraw() {
    if (isLaidOut) return
    val drawn = CompletableDeferred<Unit>()
    val onDraw = ViewTreeObserver.OnDrawListener { post { drawn.complete(Unit) } }
    val onAttach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = viewTreeObserver.addOnDrawListener(onDraw)

        override fun onViewDetachedFromWindow(view: View) = Unit
    }
    if (isAttachedToWindow) viewTreeObserver.addOnDrawListener(onDraw)
    addOnAttachStateChangeListener(onAttach)
    try {
        drawn.await()
    } finally {
        removeOnAttachStateChangeListener(onAttach)
        viewTreeObserver.removeOnDrawListener(onDraw)
    }
}
