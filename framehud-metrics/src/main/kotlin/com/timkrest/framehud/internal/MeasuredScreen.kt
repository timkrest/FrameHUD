// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import androidx.annotation.AnyThread
import androidx.annotation.MainThread

@MainThread
internal class MeasuredScreen {

    sealed interface Rename {
        data object None : Rename
        data object WhileUnbound : Rename
        data class Renamed(val previous: String?, val current: String?) : Rename
    }

    private class BoundScreen(val name: String?)

    @Volatile
    private var bound: BoundScreen? = null

    @Volatile
    @get:AnyThread
    var screenOverride: String? = null
        private set

    @get:AnyThread
    val active: String? get() = bound?.let { screenOverride ?: it.name }

    fun bind(screen: String?): String? {
        bound = BoundScreen(screen)
        return active
    }

    fun unbind(): String? {
        val ended = active
        bound = null
        return ended
    }

    fun rebind(screen: String?): Rename =
        if (bound == null) Rename.None else renaming { bound = BoundScreen(screen) }

    fun rename(name: String?): Rename {
        val namesTheNextScreen = bound == null && name != null && name != screenOverride
        val rename = renaming { screenOverride = name }
        return if (namesTheNextScreen) Rename.WhileUnbound else rename
    }

    private inline fun renaming(change: () -> Unit): Rename {
        val previous = active
        change()
        val current = active
        return if (current == previous) Rename.None else Rename.Renamed(previous = previous, current = current)
    }
}
