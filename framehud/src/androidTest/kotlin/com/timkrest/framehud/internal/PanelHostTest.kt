// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.timkrest.framehud.FrameHud
import com.timkrest.framehud.FrameHudConfig
import com.timkrest.framehud.OverlayMode
import com.timkrest.framehud.shared.await
import com.timkrest.framehud.shared.awaitUntil
import com.timkrest.framehud.shared.drawFrames
import com.timkrest.framehud.shared.runOnMain
import com.timkrest.framehud.ui.DraggableLayout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.Q)
class PanelHostTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private val targetContext: Context = instrumentation.targetContext

    private lateinit var original: FrameHudConfig

    @Before
    fun keepThePanelInTheAppWindow() {
        runOnMain { original = FrameHud.config }
        configure { it.copy(enabled = true, overlayMode = OverlayMode.APP_WINDOW) }
    }

    @After
    fun restoreConfig() {
        configure { original }
        if (Settings.canDrawOverlays(targetContext)) setOverlayPermission("default")
    }

    @Test
    fun thePanelComesAfterTheFirstDrawOfTheActivity() {
        val wasShownInTheFirstDraw = AtomicBoolean()
        val firstDrawSeen = AtomicBoolean()
        val watchFirstDraw = ActivityLifecycleCallback { activity, stage ->
            if (stage != Stage.CREATED) return@ActivityLifecycleCallback
            activity.window.decorView.viewTreeObserver.addOnPreDrawListener {
                if (firstDrawSeen.compareAndSet(false, true)) wasShownInTheFirstDraw.set(panels().isNotEmpty())
                true
            }
        }
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        monitor.addLifecycleCallback(watchFirstDraw)
        try {
            ActivityScenario.launch(Activity::class.java).use {
                assertTrue(awaitUntil { shownPanels() == 1 }, "the panel never came")
            }
        } finally {
            monitor.removeLifecycleCallback(watchFirstDraw)
        }

        assertTrue(firstDrawSeen.get(), "the activity never drew")
        assertFalse(wasShownInTheFirstDraw.get(), "the panel was built before the first draw")
    }

    @Test
    fun thePanelComesToAnActivityThatHasAlreadyDrawn() {
        configure { it.copy(enabled = false) }
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            scenario.drawFrames(FRAMES)
            assertEquals(0, shownPanels())

            runOnMain { FrameHud.enable() }

            assertTrue(awaitUntil { shownPanels() == 1 }, "enabling on a static screen showed no panel")
        }
    }

    @Test
    fun collectionGoesOnWithoutThePanel() {
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            assertTrue(awaitUntil { shownPanels() == 1 }, "the panel never came")

            configure { it.copy(overlayMode = OverlayMode.NONE) }

            assertTrue(awaitUntil { shownPanels() == 0 }, "the panel stayed")
            val framesWithThePanel = collectedFrames()
            scenario.drawFrames(FRAMES)
            assertTrue(awaitUntil { collectedFrames() > framesWithThePanel }, "collection stopped with the panel")
        }
    }

    @Test
    fun aPanelDisabledWhilePendingNeverComes() {
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            configure { it.copy(overlayMode = OverlayMode.NONE) }
            runOnMain {
                FrameHud.config = FrameHud.config.copy(overlayMode = OverlayMode.APP_WINDOW)
                FrameHud.disable()
            }
            scenario.drawFrames(FRAMES)

            assertStaysOffScreen("the panel came after it was disabled")
        }
    }

    @Test
    fun thePanelFollowsFocusBetweenTwoResumedActivities() {
        ActivityScenario.launch(Activity::class.java).use { scenario ->
            lateinit var first: Activity
            scenario.onActivity { first = it }
            val second = instrumentation.startActivitySync(
                Intent(targetContext, TranslucentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            try {
                assertTrue(awaitUntil { panelHosts() == listOf(second) }, "the panel is not in the second activity")

                runOnMain { second.window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) }
                assertTrue(awaitUntil { !second.hasWindowFocus() }, "the second activity kept its focus")
                runOnMain { instrumentation.callActivityOnResume(first) }

                assertTrue(awaitUntil { panelHosts() == listOf(first) }, "the panel stayed in the second activity")
            } finally {
                runOnMain {
                    instrumentation.callActivityOnPause(first)
                    second.finish()
                }
            }
        }
    }

    @Test
    fun aSystemPanelStaysOffScreenWhileNoActivityIsInFocus() {
        setOverlayPermission("allow")
        configure { it.copy(enabled = false, overlayMode = OverlayMode.PREFER_SYSTEM) }

        runOnMain { FrameHud.enable() }

        assertStaysOffScreen("the panel is over other apps")
    }

    @Test
    fun aSystemPanelLeavesWithTheLastActivity() {
        setOverlayPermission("allow")
        configure { it.copy(overlayMode = OverlayMode.PREFER_SYSTEM) }
        ActivityScenario.launch(Activity::class.java).use {
            assertTrue(awaitUntil { shownPanels() == 1 }, "the panel never came")
        }

        assertTrue(awaitUntil { shownPanels() == 0 }, "the panel outlived the app's activities")
    }

    @Test
    fun aSystemPanelStaysTheSameInTheNextActivity() {
        setOverlayPermission("allow")
        configure { it.copy(overlayMode = OverlayMode.PREFER_SYSTEM) }
        ActivityScenario.launch(Activity::class.java).use {
            assertTrue(awaitUntil { shownPanels() == 1 }, "the panel never came")
            val panelOfTheFirst = panelsOnMain()

            val next = instrumentation.startActivitySync(
                Intent(targetContext, TranslucentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            try {
                assertTrue(awaitUntil { next.hasWindowFocus() }, "the next activity never got the focus")

                throughout(LONG_ENOUGH_TO_APPEAR_MS) {
                    assertEquals(panelOfTheFirst, panelsOnMain(), "the panel was rebuilt for the next activity")
                }
            } finally {
                runOnMain { next.finish() }
            }
        }
    }

    private fun configure(change: (FrameHudConfig) -> FrameHudConfig) = runOnMain { FrameHud.config = change(FrameHud.config) }

    private fun collectedFrames(): Int = await { FrameHud.sessionStats() }.frames

    private fun assertStaysOffScreen(message: String) =
        throughout(LONG_ENOUGH_TO_APPEAR_MS) { assertEquals(0, shownPanels(), message) }

    private fun throughout(durationMs: Long, check: () -> Unit) {
        val deadlineMs = SystemClock.uptimeMillis() + durationMs
        while (SystemClock.uptimeMillis() < deadlineMs) {
            check()
            SystemClock.sleep(POLL_MS)
        }
    }

    private fun panels(): List<View> = WindowInspector.getGlobalWindowViews().filterIsInstance<DraggableLayout>()

    private fun panelsOnMain(): List<View> {
        var shown = emptyList<View>()
        runOnMain { shown = panels() }
        return shown
    }

    private fun shownPanels(): Int = panelsOnMain().size

    private fun panelHosts(): List<Context> = panelsOnMain().map { it.context }

    private fun setOverlayPermission(mode: String) {
        val output = instrumentation.uiAutomation.executeShellCommand(
            "appops set ${targetContext.packageName} SYSTEM_ALERT_WINDOW $mode",
        )
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
        val expected = mode == "allow"
        assertTrue(awaitUntil { Settings.canDrawOverlays(targetContext) == expected }, "appops did not set $mode")
    }

    private companion object {
        const val FRAMES = 3
        const val POLL_MS = 20L
        const val LONG_ENOUGH_TO_APPEAR_MS = 1_000L
    }
}
