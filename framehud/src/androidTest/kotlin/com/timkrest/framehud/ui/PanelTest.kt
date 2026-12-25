// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.ui

import android.app.Activity
import android.content.res.Configuration
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.timkrest.framehud.MemoryStats
import com.timkrest.framehud.PerformanceMetrics
import com.timkrest.framehud.ProcessStats
import com.timkrest.framehud.ThermalStats
import com.timkrest.framehud.internal.atMostEvery
import com.timkrest.framehud.shared.awaitUntil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class PanelTest {

    private val screenToggles = AtomicInteger()

    private val taps = AtomicInteger()

    private val holds = AtomicInteger()

    private val grabs = AtomicInteger()

    private val metrics = MutableStateFlow(PerformanceMetrics.EMPTY)

    private val activeMark = MutableStateFlow<String?>(null)

    private val content: Flow<PanelContent> =
        combine(metrics.atMostEvery(MutableStateFlow(REFRESH_INTERVAL_MS)), activeMark, ::contentOf)
            .flowOn(Dispatchers.Default)

    private val actions = PanelActions(
        showNextDetail = { taps.incrementAndGet() },
        toggleView = { screenToggles.incrementAndGet() },
        toggleFrozen = { holds.incrementAndGet() },
        reset = {},
        requestOverlayPermission = null,
    )

    @Test
    fun theFirstDrawAlreadyHasTheReadings() {
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            val heightAtFirstDraw = AtomicInteger(NOT_DRAWN)
            scenario.onActivity { activity ->
                val panel = activity.showPanel()
                panel.viewTreeObserver.addOnPreDrawListener(
                    object : ViewTreeObserver.OnPreDrawListener {
                        override fun onPreDraw(): Boolean {
                            heightAtFirstDraw.compareAndSet(NOT_DRAWN, panel.height)
                            return true
                        }
                    },
                )
            }
            assertTrue(awaitUntil { heightAtFirstDraw.get() != NOT_DRAWN }, "the panel was never drawn")

            scenario.onActivity { activity ->
                val filled = activity.panel()
                assertTrue(filled.height > filled.minimumFilledHeight(), "the panel has no rows: ${filled.height}")
                assertEquals(filled.height, heightAtFirstDraw.get(), "the panel grew after it was first drawn")
            }
        }
    }

    @Test
    fun aHiddenPanelStopsReading() {
        val following = metrics.subscriptionCount
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            scenario.onActivity { it.showPanel() }
            assertTrue(awaitUntil { following.value == 1 }, "a shown panel reads nothing")

            scenario.onActivity { it.panel().draggable().visibility = View.GONE }
            assertTrue(awaitUntil { following.value == 0 }, "a hidden panel keeps reading")

            scenario.onActivity { it.panel().draggable().visibility = View.VISIBLE }
            assertTrue(awaitUntil { following.value == 1 }, "a panel shown again reads nothing")

            scenario.onActivity { it.panel().draggable().removeAllViews() }
            assertTrue(awaitUntil { following.value == 0 }, "a removed panel keeps reading")
        }
    }

    @Test
    fun aTapReachesThePanelOrItsButton() {
        onShownPanel { panel ->
            panel.tap(panel.width / 2f, panel.height - EDGE_PX)
            panel.tapScreensButton()
        }

        assertTrue(awaitUntil { taps.get() == 1 && screenToggles.get() == 1 }, "taps $taps, button $screenToggles")
    }

    @Test
    fun aDragThatStartsOnAButtonIsNotATap() {
        onShownPanel { panel ->
            val button = panel.screensButton()
            val x = button.x + button.width / 2f + panel.paddingLeft
            val y = button.y + button.height / 2f + panel.paddingTop
            panel.touch(MotionEvent.ACTION_DOWN, x, y)
            panel.touch(MotionEvent.ACTION_MOVE, x - DRAG_PX, y)
            panel.touch(MotionEvent.ACTION_MOVE, x, y)
            panel.touch(MotionEvent.ACTION_UP, x, y)
            panel.tap(panel.width / 2f, panel.height - EDGE_PX)
        }

        assertTrue(awaitUntil { taps.get() == 1 }, "the tap after the drag was lost")
        assertEquals(1, grabs.get(), "the drag did not move the panel")
        assertEquals(0, screenToggles.get(), "the drag pressed the button it started on")
    }

    @Test
    fun aHeldPanelFreezesAndStaysInPlace() {
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            scenario.awaitPanel()
            scenario.onActivity { it.panel().run { touch(MotionEvent.ACTION_DOWN, width / 2f, height - EDGE_PX) } }
            assertTrue(awaitUntil { holds.get() == 1 }, "holding the panel did nothing")

            scenario.onActivity {
                it.panel().run {
                    touch(MotionEvent.ACTION_MOVE, width / 2f - DRAG_PX, height - EDGE_PX)
                    touch(MotionEvent.ACTION_UP, width / 2f - DRAG_PX, height - EDGE_PX)
                }
            }
        }

        assertEquals(0, grabs.get(), "the finger that froze the panel also moved it")
        assertEquals(0, taps.get(), "the finger that froze the panel also tapped it")
    }

    @Test
    fun largeTextKeepsEveryColumnInsideThePanel() {
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                listOf(1f, 1.15f, 1.3f, 2f).forEach { fontScale ->
                    val scaled = activity.createConfigurationContext(
                        Configuration(activity.resources.configuration).apply { this.fontScale = fontScale },
                    )
                    val panel = ReadingsPanel(scaled)
                    panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)

                    val text = panelText(scaled.resources)
                    assertTrue(panel.measuredWidth >= text.widthOfColumns(PANEL_TEXT_COLUMNS), "columns cut at $fontScale")
                    assertTrue(panel.measuredWidth <= scaled.resources.displayMetrics.widthPixels, "off screen at $fontScale")
                }
            }
        }
    }

    @Test
    fun everyButtonSaysWhatItDoes() {
        onShownPanel(awaitTap = false) { panel ->
            val buttons = panel.descendants().filterIsInstance<IconButtonView>().map { it.contentDescription }.toList()
            assertEquals(listOf(SPOKEN_SCREENS, SPOKEN_RESET), buttons)
        }
    }

    private fun onShownPanel(awaitTap: Boolean = true, block: (Panel) -> Unit) {
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            scenario.awaitPanel()
            scenario.onActivity { block(it.panel()) }
            if (awaitTap) awaitUntil { taps.get() > 0 }
        }
    }

    private fun ActivityScenario<Activity>.awaitPanel() {
        onActivity { it.showPanel() }
        val height = AtomicInteger()
        assertTrue(
            awaitUntil {
                onActivity { height.set(it.panel().height) }
                height.get() > 0
            },
            "the panel was never laid out",
        )
    }

    private fun Activity.showPanel(): Panel {
        val panel = Panel(this).also { it.bind(initial = contentOf(metrics.value, activeMark.value), updates = content, actions = actions) }
        val draggable = DraggableLayout(this).apply {
            addView(panel)
            onGrab = { _, _ ->
                grabs.incrementAndGet()
                GrabbedPanel { _, _ -> }
            }
        }
        setContentView(draggable, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return panel
    }

    private fun Activity.panel(): Panel = findViewById<ViewGroup>(android.R.id.content).descendants().filterIsInstance<Panel>().single()

    private fun Panel.draggable(): DraggableLayout = parent as DraggableLayout

    private fun Panel.minimumFilledHeight(): Int = PanelScale(resources).dpPx(SPARKLINE_HEIGHT_DP + ICON_BUTTON_SIZE_DP)

    private fun Panel.screensButton(): View = descendants().filterIsInstance<IconButtonView>().first()

    private fun Panel.tapScreensButton() {
        val button = screensButton()
        tap(x = button.x + button.width / 2f + paddingLeft, y = button.y + button.height / 2f + paddingTop)
    }

    private fun Panel.tap(x: Float, y: Float) {
        touch(MotionEvent.ACTION_DOWN, x, y)
        touch(MotionEvent.ACTION_UP, x, y)
    }

    private fun Panel.touch(action: Int, x: Float, y: Float) {
        val nowMs = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(nowMs, nowMs, action, x, y, 0)
        draggable().dispatchTouchEvent(event)
        event.recycle()
    }

    private fun ViewGroup.descendants(): Sequence<View> = sequence {
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            yield(child)
            if (child is ViewGroup) yieldAll(child.descendants())
        }
    }

    private fun contentOf(metrics: PerformanceMetrics, activeMark: String?): PanelContent = panelContent(
        readings = PanelReadings(metrics, MemoryStats.EMPTY, ThermalStats.EMPTY, ProcessStats.EMPTY, emptyList()),
        controls = PanelControls(view = PanelView.METRICS, detail = PanelDetail.FULL, isFrozen = false),
        choreographerTicksPerSecond = 0,
        activeMark = activeMark,
        screens = emptyList(),
        isEmulator = false,
    )

    private companion object {
        const val NOT_DRAWN = -1
        const val REFRESH_INTERVAL_MS = 400L
        const val EDGE_PX = 20f
        const val DRAG_PX = 200f
    }
}
