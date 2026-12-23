// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package ui.feice.mochi.demo

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiNotificationHost
import ui.feice.mochi.basic.MochiNotificationState
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiNotificationState
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.theme.MochiTheme

@RunWith(AndroidJUnit4::class)
class PassiveToastRegression {
    @get:Rule
    val ui = createAndroidComposeRule<MainActivity>()

    private lateinit var toast: MochiToastState
    private lateinit var banner: MochiNotificationState
    private lateinit var scroll: ScrollState
    private var pageClicks = 0

    @Before
    fun install() {
        ui.runOnIdle {
            ui.activity.setContent {
                MochiTheme {
                    toast = rememberMochiToastState()
                    banner = rememberMochiNotificationState()
                    scroll = rememberScrollState()
                    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                        MochiButton(
                            onClick = { pageClicks++ },
                            modifier = Modifier.fillMaxWidth().height(240.dp),
                            behavior = MochiButtonDefaults.behavior(yieldToScroll = true),
                        ) { Text("Page") }
                        Spacer(Modifier.height(2000.dp))
                    }
                    MochiNotificationHost(banner, topMargin = 56.dp)
                    MochiToastHost(toast)
                }
            }
        }
        ui.onNodeWithText("Page").assertIsDisplayed()
    }

    @Test
    fun passiveBodyPassesTapAndScrollAndStillTimesOut() {
        ui.runOnIdle { toast.showPassive("Saved", durationMillis = 5000) }
        val notice = ui.onNodeWithText("Saved").assertIsDisplayed().fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, notice.config[SemanticsProperties.LiveRegion])
        assertFalse(SemanticsActions.OnClick in notice.config)
        assertFalse(SemanticsActions.Dismiss in notice.config)
        val point = notice.boundsInWindow.center
        ui.runOnIdle { tap(point) }
        ui.runOnIdle {
            assertEquals(1, pageClicks)
            val start = SystemClock.uptimeMillis()
            send(start, MotionEvent.ACTION_DOWN, point)
            for (step in 1..6) {
                send(start, MotionEvent.ACTION_MOVE, point.copy(y = point.y * (1f - step / 8f)))
            }
            send(start, MotionEvent.ACTION_UP, point.copy(y = point.y / 4f))
        }
        ui.runOnIdle {
            assertTrue(scroll.value > 0)
            assertEquals(1, pageClicks)
        }
        ui.onNodeWithText("Saved").assertIsDisplayed()
        ui.mainClock.advanceTimeBy(6000)
        ui.onNodeWithText("Saved").assertDoesNotExist()
    }

    @Test
    fun defaultNullClickDismissesAndCallbackCanReplaceItself() {
        ui.runOnIdle { toast.show("Default", onClick = null) }
        val point = center("Default")
        ui.runOnIdle { tap(point) }
        ui.onNodeWithText("Default").assertDoesNotExist()
        var clicks = 0
        ui.runOnIdle {
            toast.show("Open") {
                clicks++
                toast.showPassive("Opened")
            }
        }
        val action = center("Open")
        ui.runOnIdle { tap(action) }
        ui.onNodeWithText("Opened").assertIsDisplayed()
        assertEquals(1, clicks)
        assertEquals(0, pageClicks)
    }

    @Test
    fun onlyUndoIsInteractiveAndNewDownDuringExitGoesToPage() {
        var undone = 0
        ui.runOnIdle { toast.showPassive("Deleted", undoLabel = "Undo") { undone++ } }
        val body = center("Deleted")
        val undo = center("Undo")
        ui.runOnIdle { tap(body) }
        ui.runOnIdle {
            assertEquals(1, pageClicks)
            assertEquals(0, undone)
            tap(undo)
            assertEquals(1, undone)
            assertEquals(1, pageClicks)
            // Same UI turn: the departing button is still composed.
            tap(undo)
        }
        ui.onNodeWithText("Undo").assertDoesNotExist()
        assertEquals(1, undone)
        assertEquals(2, pageClicks)
    }

    @Test
    fun replacedPressCannotUndoEitherGenerationOrLeakUpToPage() {
        var old = 0
        var next = 0
        ui.runOnIdle { toast.showPassive("First", undoLabel = "Undo") { old++ } }
        val point = center("Undo")
        val start = ui.runOnIdle {
            val time = SystemClock.uptimeMillis()
            send(time, MotionEvent.ACTION_DOWN, point)
            toast.showPassive("Second", undoLabel = "Undo") { next++ }
            time
        }
        ui.onNodeWithText("Second").assertIsDisplayed()
        ui.runOnIdle { send(start, MotionEvent.ACTION_UP, point) }
        val replacement = center("Undo")
        ui.runOnIdle {
            assertEquals(0, old)
            assertEquals(0, next)
            assertEquals(0, pageClicks)
            tap(replacement)
        }
        ui.runOnIdle { assertEquals(1, next) }
    }

    @Test
    fun defaultPressCannotDismissPassiveReplacementBeforeRecomposition() {
        var stale = 0
        ui.runOnIdle { toast.show("Interactive") { stale++ } }
        val point = center("Interactive")
        ui.runOnIdle {
            val start = SystemClock.uptimeMillis()
            send(start, MotionEvent.ACTION_DOWN, point)
            toast.showPassive("Saved")
            send(start, MotionEvent.ACTION_UP, point)
            assertEquals(0, stale)
            assertEquals(0, pageClicks)
            tap(point)
        }
        ui.onNodeWithText("Saved").assertIsDisplayed()
        assertEquals(1, pageClicks)
    }

    @Test
    fun passiveReplacementPassesToActiveBannerNotThroughIt() {
        var banners = 0
        var stale = 0
        ui.runOnIdle { banner.show("Banner", durationMillis = 30_000) { banners++ } }
        ui.onNodeWithText("Banner").assertIsDisplayed()
        ui.runOnIdle { toast.showPassive("First", undoLabel = "Undo") { stale++ } }
        val oldButton = center("Undo")
        ui.runOnIdle {
            toast.showPassive("Replacement")
            tap(oldButton)
        }
        ui.onNodeWithText("Replacement").assertIsDisplayed()
        assertEquals(1, banners)
        assertEquals(0, stale)
        assertEquals(0, pageClicks)

        ui.runOnIdle { banner.show("Another banner", durationMillis = 30_000) { banners++ } }
        ui.onNodeWithText("Another banner").assertIsDisplayed()
        ui.runOnIdle { toast.dismiss() }
        ui.onNodeWithText("Replacement").assertDoesNotExist()
        ui.runOnIdle { toast.showPassive("Message", undoLabel = "Undo") { stale++ } }
        val body = center("Message")
        ui.runOnIdle { tap(body) }
        ui.onNodeWithText("Message").assertIsDisplayed()
        assertEquals(2, banners)
        assertEquals(0, stale)
        assertEquals(0, pageClicks)
    }

    private fun center(text: String): Offset = ui.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().boundsInWindow.center

    // Inject at DecorView, not at a Compose root: performTouchInput on the page bypasses the overlay sibling.
    private fun tap(point: Offset) {
        val start = SystemClock.uptimeMillis()
        send(start, MotionEvent.ACTION_DOWN, point)
        send(start, MotionEvent.ACTION_UP, point)
    }

    private fun send(start: Long, action: Int, point: Offset) {
        val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
        try {
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            ui.activity.window.decorView.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }
}
