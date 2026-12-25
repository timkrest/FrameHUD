// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

internal enum class PanelDetail {
    FULL,
    FRAMES,
    MINI,
    ;

    fun next(view: PanelView): PanelDetail = when (this) {
        FULL -> if (view == PanelView.SCREENS) MINI else FRAMES
        FRAMES -> MINI
        MINI -> FULL
    }
}

internal enum class PanelView {
    METRICS,
    SCREENS,
    ;

    fun next(): PanelView = entries[(ordinal + 1) % entries.size]
}

internal class PanelControls(val view: PanelView, val detail: PanelDetail, val isFrozen: Boolean)

internal class PanelActions(
    val showNextDetail: () -> Unit,
    val toggleView: () -> Unit,
    val toggleFrozen: () -> Unit,
    val reset: () -> Unit,
    val requestOverlayPermission: (() -> Unit)?,
)
