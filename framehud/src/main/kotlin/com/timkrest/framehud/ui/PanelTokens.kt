// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

internal const val PANEL_MIN_WIDTH_DP = 250f
internal const val PANEL_PADDING_DP = 8f
internal const val PANEL_CORNER_RADIUS_DP = 8f
internal const val PANEL_BORDER_WIDTH_DP = 1f
internal const val ITEM_SPACING_DP = 6f
internal const val ICON_BUTTON_SIZE_DP = 26f
internal const val BUTTON_CORNER_RADIUS_DP = 6f
internal const val DIVIDER_THICKNESS_DP = 1f
internal const val MINI_ROW_HEIGHT_DP = 26f
internal const val SPARKLINE_HEIGHT_DP = 30f
internal const val SPARKLINE_MINI_WIDTH_DP = 56f
internal const val SPARKLINE_MINI_HEIGHT_DP = 14f
internal const val SPARKLINE_CORNER_RADIUS_DP = 3f
internal const val SPARKLINE_BUDGET_STROKE_DP = 1f
internal const val SPARKLINE_BAR_GAP_DP = 0.5f
internal const val SPARKLINE_MIN_SLOT_WIDTH_DP = 2f

internal const val PANEL_TEXT_COLUMNS = 42

internal const val TEXT_SIZE_SP = 10f
internal const val LINE_HEIGHT_SP = 13f
internal const val ICON_SIZE_SP = 14f

internal const val FPS_GOOD_THRESHOLD = 0.95f
internal const val FPS_WARN_THRESHOLD = 0.75f
internal const val SPARKLINE_MIN_SCALE_BUDGETS = 2f
internal const val SPARKLINE_MAX_SCALE_BUDGETS = 16f
internal const val SPARKLINE_MIN_BAR_FRACTION = 0.6f
internal const val SPARKLINE_SEVERE_OVERRUN_RATIO = 2f
internal const val LOAD_BAR_ALPHA = 41

internal val OverlayBackground: Int = 0xF7000000.toInt()
internal val ButtonBackgroundPressed: Int = 0x57FFFFFF
internal val TextNormal: Int = 0xFFCCCCCC.toInt()
internal val TextHeader: Int = 0xFF888888.toInt()
internal val TextDimmed: Int = 0xFF666666.toInt()
internal val TextWarning: Int = 0xFFFF6B6B.toInt()
internal val TextCaution: Int = 0xFFFFC66D.toInt()
internal val TextGood: Int = 0xFF66CC66.toInt()
internal val TextFrozen: Int = 0xFF6FB7FF.toInt()
internal val DividerColor: Int = 0xFF555555.toInt()
internal val SparklineBackground: Int = 0xFF161616.toInt()
internal val SparklineBudgetLine: Int = 0xFF6E6E6E.toInt()
