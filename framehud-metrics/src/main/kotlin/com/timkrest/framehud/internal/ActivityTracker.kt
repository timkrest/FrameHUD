// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.view.ViewTreeObserver
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import java.lang.ref.WeakReference
import java.util.WeakHashMap

@MainThread
internal class ActivityTracker(
    private val onFocused: (activity: Activity, previous: Activity?) -> Unit,
    private val onLost: (Activity) -> Unit,
    private val onAppLeft: () -> Unit,
) : Application.ActivityLifecycleCallbacks {

    private var focusedRef: WeakReference<Activity>? = null

    private val focusWatchers = WeakHashMap<Activity, ViewTreeObserver.OnWindowFocusChangeListener>()

    private val startedActivities = mutableSetOf<Activity>()

    private val screenStarts = WeakHashMap<Activity, ScreenStart>()

    val focusedActivity: Activity? get() = focusedRef?.get()

    fun takeScreenStart(activity: Activity): ScreenStart? = screenStarts.remove(activity)

    override fun onActivityResumed(activity: Activity) {
        watchFocusMoveBetweenResumedActivities(activity)
        if (focusedActivity?.hasWindowFocus() != true) {
            focus(activity)
        } else {
            screenStarts.remove(activity)
        }
    }

    override fun onActivityPaused(activity: Activity) {
        stopWatchingFocus(activity)
        if (focusedActivity !== activity) return
        focusedRef = null
        onLost(activity)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
        screenStarts[activity] = ScreenStart(System.nanoTime(), precedesCreation = true)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) screenStarts[activity] = ScreenStart(System.nanoTime())
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities += activity
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities -= activity
        if (startedActivities.isEmpty() && !activity.isChangingConfigurations) onAppLeft()
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit

    private fun focus(activity: Activity) {
        val previous = focusedActivity
        focusedRef = WeakReference(activity)
        onFocused(activity, previous)
    }

    private fun watchFocusMoveBetweenResumedActivities(activity: Activity) {
        if (activity in focusWatchers) return
        val observer = activity.window.decorView.viewTreeObserver
        if (!observer.isAlive) return
        val watcher = WindowFocusWatcher(activity)
        focusWatchers[activity] = watcher
        observer.addOnWindowFocusChangeListener(watcher)
    }

    private fun stopWatchingFocus(activity: Activity) {
        val watcher = focusWatchers.remove(activity) ?: return
        val observer = activity.window.decorView.viewTreeObserver
        if (observer.isAlive) observer.removeOnWindowFocusChangeListener(watcher)
    }

    private inner class WindowFocusWatcher(activity: Activity) : ViewTreeObserver.OnWindowFocusChangeListener {

        private val activityRef = WeakReference(activity)

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            if (hasFocus) activityRef.get()?.let(::focus)
        }
    }
}
