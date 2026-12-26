// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package ui.feice.mochi.demo

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ui.feice.mochi.R
import ui.feice.mochi.anim.LocalMochiReduceMotion
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.basic.MochiSearchOverlay
import ui.feice.mochi.basic.MochiSearchOverlayDefaults
import ui.feice.mochi.basic.MochiSearchOverlayWithEditor
import ui.feice.mochi.theme.MochiTheme

class SearchBarCancellationRegression {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private val events = mutableListOf<String>()
    private lateinit var cancelLabel: String
    private lateinit var clearLabel: String
    private var touchSlop = 0f
    private var pullFraction = Float.NaN
    private val field get() = ui.onNode(hasSetTextAction())
    private val close get() = ui.onNodeWithContentDescription(cancelLabel)

    private fun mount(overlay: Boolean = false, consumeUp: PointerEventPass? = null, observer: Modifier = Modifier) {
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MochiTheme {
                    cancelLabel = stringResource(R.string.mochi_cancel)
                    clearLabel = stringResource(R.string.mochi_clear)
                    var query by remember { mutableStateOf("needle") }
                    val update: (String) -> Unit = {
                        events += "query:$it"
                        query = it
                    }
                    val focus = LocalFocusManager.current
                    val counting = remember(focus) {
                        object : FocusManager by focus {
                            override fun clearFocus(force: Boolean) {
                                events += "blur"
                                focus.clearFocus(force)
                            }
                        }
                    }
                    CompositionLocalProvider(LocalFocusManager provides counting) {
                        if (overlay) {
                            var expanded by remember { mutableStateOf(true) }
                            val slop = LocalViewConfiguration.current.touchSlop
                            SideEffect { touchSlop = slop }
                            MochiSearchOverlay(
                                expanded = expanded,
                                onExpandedChange = {
                                    events += "expanded:$it"
                                    expanded = it
                                },
                                query = query,
                                onQueryChange = update,
                                modifier = observer,
                            ) { fraction -> SideEffect { pullFraction = fraction } }
                        } else {
                            Box(
                                observer.pointerInput(consumeUp) {
                                    if (consumeUp == null) return@pointerInput
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent(consumeUp).changes.forEach {
                                                if (it.changedToUpIgnoreConsumed()) it.consume()
                                            }
                                        }
                                    }
                                },
                            ) {
                                MochiSearchBar(
                                    query = query,
                                    onQueryChange = update,
                                    onCancel = { events += "cancel" },
                                    onSearch = { events += "search:$it" },
                                )
                            }
                        }
                    }
                }
            }
        }
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        field.assertIsFocused()
        ui.runOnIdle { events.clear() }
    }

    private fun unchanged() {
        field.assertIsFocused().assertTextEquals("needle")
        ui.runOnIdle { assertTrue(events.toString(), events.isEmpty()) }
    }

    private fun cancelledOnce() {
        field.assertIsNotFocused().assertTextEquals("")
        ui.runOnIdle { assertEquals(listOf("query:", "blur", "cancel"), events) }
    }

    @OptIn(ExperimentalTestApi::class)
    private fun pressWithBatchedMove(leavesTarget: Boolean) {
        val moves = mutableListOf<List<Offset>>()
        val releases = mutableListOf<Offset>()
        mount(
            observer = Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    var origin = Offset.Zero
                    while (true) {
                        // 父级 Final 在按钮 Final 之前，只观察实际送达的样本，不消费手势。
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.single()
                        when (event.type) {
                            PointerEventType.Press -> origin = change.position
                            PointerEventType.Move -> {
                                check(!change.isConsumed)
                                moves.add(change.historical.map { it.position - origin } + (change.position - origin))
                            }
                            PointerEventType.Release -> {
                                check(!change.isConsumed)
                                releases.add(change.position - origin)
                            }
                        }
                    }
                }
            },
        )
        val bounds = close.fetchSemanticsNode().boundsInRoot
        val start = bounds.center
        val root = ui.onRoot()
        val inward = if (start.x > root.fetchSemanticsNode().boundsInRoot.center.x) -1f else 1f
        val outside = Offset(inward * (bounds.width + with(ui.density) { 44.dp.toPx() }), 0f)
        val first = if (leavesTarget) outside else Offset(inward * 3f, 0f)
        val second = Offset(inward * 2f, 0f)
        val returned = Offset(inward, 0f)
        // 根坐标同时适用于当前位置和历史点；返回点不能等于按下点，否则 Android 可能丢弃 MOVE。
        root.performTouchInput {
            down(0, start)
            updatePointerTo(0, start + returned)
            moveWithHistory(listOf(-12L, -6L), listOf(start + first, start + second), delayMillis = 18L)
            up(0)
        }
        ui.runOnIdle {
            val samples = moves.single()
            assertEquals(3, samples.size)
            listOf(first, second, returned).forEachIndexed { index, expected ->
                assertTrue((samples[index] - expected).getDistance() < 0.5f)
            }
            assertTrue((releases.single() - returned).getDistance() < 0.5f)
        }
    }

    @Test
    fun batchedExitAndReturnRejectsReleaseButNotNextTap() {
        pressWithBatchedMove(leavesTarget = true)
        unchanged()
        close.performTouchInput { click() }
        cancelledOnce()
    }

    @Test
    fun batchedInsideHistoryStillCancelsOnce() {
        pressWithBatchedMove(leavesTarget = false)
        cancelledOnce()
    }

    @Test
    fun interruptedAndOutAndBackDoNotCommitOrPoisonNextTap() {
        mount()
        close.performTouchInput { down(center) }
        unchanged()
        close.performTouchInput { cancel() }
        unchanged()
        close.performTouchInput {
            down(center)
            moveTo(Offset(-width.toFloat(), centerY))
            moveTo(center)
            up()
        }
        unchanged()
        close.performTouchInput {
            down(0, center)
            down(1, center + Offset(2f, 0f))
            up(1)
            up(0)
        }
        unchanged()
        close.performTouchInput { click() }
        cancelledOnce()
    }

    @Test
    fun consumedBeforeButtonDoesNotCancel() {
        mount(consumeUp = PointerEventPass.Initial)
        close.performTouchInput { click() }
        unchanged()
    }

    @Test
    fun consumedByParentInMainDoesNotCancel() {
        mount(consumeUp = PointerEventPass.Main)
        close.performTouchInput { click() }
        unchanged()
    }

    @Test
    fun accessibilityCancelDuringEditorPressSurvivesRelease() {
        mount()
        field.performTouchInput { down(center) }
        close.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        cancelledOnce()
        ui.onRoot().performTouchInput { up() }
        cancelledOnce()
    }

    @Test
    fun accessibilityCancelDuringClosePressDoesNotDoubleCommit() {
        mount()
        close.performTouchInput { down(center) }
        close.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        ui.onRoot().performTouchInput { up() }
        cancelledOnce()
    }

    @Test
    fun clearKeepsFocusAndImeSearchUsesLatestQuery() {
        mount()
        ui.onNodeWithContentDescription(clearLabel).performSemanticsAction(SemanticsActions.OnClick)
        field.assertIsFocused().assertTextEquals("")
        field.performTextReplacement("new")
        field.performImeAction()
        ui.runOnIdle { assertEquals(listOf("query:", "query:new", "search:new"), events) }
        field.assertIsFocused()
    }

    @Test
    fun overlayDoesNotRepeatFieldSideEffects() {
        mount(overlay = true)
        close.performTouchInput { click() }
        ui.runOnIdle { assertEquals(listOf("query:", "blur", "expanded:false"), events) }
    }

    private fun dragOverlay(fromCancel: Boolean) {
        val moves = mutableListOf<Offset>()
        val releases = mutableListOf<Offset>()
        mount(
            overlay = true,
            observer = Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.single()
                        when (event.type) {
                            PointerEventType.Move -> moves.add(change.position)
                            PointerEventType.Release -> releases.add(change.position)
                        }
                    }
                }
            },
        )
        val root = ui.onRoot()
        val window = root.fetchSemanticsNode().boundsInRoot
        val button = close.fetchSemanticsNode().boundsInRoot
        val threshold = with(ui.density) { MochiSearchOverlayDefaults.PullDismissThreshold.toPx() }
        val start = if (fromCancel) button.center else Offset(window.center.x, button.bottom + button.height)
        val mid = start + Offset(0f, touchSlop + threshold * 0.5f)
        val end = start + Offset(0f, touchSlop + threshold * 1.25f)
        assertTrue(touchSlop > 0f && button.height > 0f && mid.y > button.bottom)
        assertTrue(window.contains(start) && window.contains(end))
        ui.runOnIdle { assertEquals(0f, pullFraction, 0f) }
        root.performTouchInput {
            down(start)
            moveTo(mid)
        }
        // 记录松手前的进度，排除背景的单击关闭造成假阳性；先发完本次手势再断言。
        val midPull = ui.runOnIdle { pullFraction }
        root.performTouchInput {
            moveTo(end)
            up()
        }
        ui.runOnIdle {
            assertEquals(2, moves.size)
            assertTrue((moves.first() - mid).getDistance() < 0.5f)
            assertTrue((moves.last() - end).getDistance() < 0.5f)
            assertTrue((releases.single() - end).getDistance() < 0.5f)
            assertEquals(if (fromCancel) 0f else 0.5f, midPull, 0.02f)
        }
    }

    @Test
    fun overlayCancelDragCannotDismissAndNextTapCancelsOnce() {
        dragOverlay(fromCancel = true)
        unchanged()
        close.performTouchInput { click() }
        ui.runOnIdle { assertEquals(listOf("query:", "blur", "expanded:false"), events) }
        field.assertDoesNotExist()
    }

    @Test
    fun overlayBlankDragStillDismissesWithoutClearingQuery() {
        dragOverlay(fromCancel = false)
        ui.runOnIdle { assertEquals(listOf("blur", "expanded:false"), events) }
        field.assertDoesNotExist()
    }

    @Test
    fun expansionKeepsOneEditorAcrossTypingAndReversalDoesNotClearQuery() {
        var expanded by mutableStateOf(false)
        var query by mutableStateOf("")
        lateinit var openLabel: String
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MochiTheme {
                    openLabel = stringResource(R.string.mochi_search)
                    MochiSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        cancelText = "Close search",
                    )
                }
            }
        }
        field.assertDoesNotExist()
        ui.mainClock.autoAdvance = false
        ui.onNodeWithContentDescription(openLabel).performTouchInput { click() }
        ui.mainClock.advanceTimeBy(96)
        val editorId = field.fetchSemanticsNode().id
        field.assertIsFocused().performTextReplacement("typed")
        ui.mainClock.advanceTimeBy(48)
        assertEquals(editorId, field.fetchSemanticsNode().id)
        field.assertIsFocused().assertTextEquals("typed")
        ui.runOnUiThread { expanded = false }
        ui.mainClock.advanceTimeBy(48)
        ui.runOnUiThread { expanded = true }
        ui.mainClock.autoAdvance = true
        field.assertIsFocused().assertTextEquals("typed")
        ui.onNodeWithContentDescription("Close search").performTouchInput { click() }
        field.assertDoesNotExist()
        ui.runOnIdle { assertEquals("", query) }
    }

    @Test
    fun reducedMotionBottomBarRetainsEditorAndDistinguishesClearFromClose() {
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MochiTheme {
                    var expanded by remember { mutableStateOf(false) }
                    var query by remember { mutableStateOf("text") }
                    clearLabel = stringResource(R.string.mochi_clear)
                    cancelLabel = "Close search"
                    CompositionLocalProvider(LocalMochiReduceMotion provides true) {
                        MochiSearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            expanded = expanded,
                            onExpandedChange = {
                                events += "expanded:$it"
                                expanded = it
                            },
                            collapseToIcon = false,
                            cancelText = cancelLabel,
                        )
                    }
                }
            }
        }
        val id = field.fetchSemanticsNode().id
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        ui.onNodeWithContentDescription(clearLabel).performSemanticsAction(SemanticsActions.OnClick)
        field.assertIsFocused().assertTextEquals("")
        assertEquals(id, field.fetchSemanticsNode().id)
        assertEquals(with(ui.density) { 48.dp.roundToPx() }, close.fetchSemanticsNode().size.height)
        close.performSemanticsAction(SemanticsActions.OnClick)
        field.assertIsNotFocused()
        close.assertDoesNotExist()
        ui.runOnIdle { assertEquals(listOf("expanded:true", "expanded:false"), events) }
    }

    private val taggedEditor get() = ui.onNode(hasTestTag("query") and hasContentDescription("Find mail"), useUnmergedTree = true)
    private val clear get() = ui.onNodeWithContentDescription("Erase mail query")
    private val editorModifier = Modifier.testTag("query").semantics { contentDescription = "Find mail" }

    private fun assertDisabledEditor(expected: String) {
        taggedEditor.assertIsNotEnabled().performTouchInput { click() }
        clear.assertIsNotEnabled().performTouchInput { click() }
        assertFalse(SemanticsActions.OnClick in clear.fetchSemanticsNode().config)
        val config = taggedEditor.fetchSemanticsNode().config
        ui.runOnIdle {
            if (SemanticsActions.RequestFocus in config) config[SemanticsActions.RequestFocus].action?.invoke()
            if (SemanticsActions.SetText in config) config[SemanticsActions.SetText].action?.invoke(AnnotatedString("blocked"))
            if (SemanticsActions.OnImeAction in config) config[SemanticsActions.OnImeAction].action?.invoke()
        }
        val after = taggedEditor.assertTextEquals(expected).fetchSemanticsNode().config
        assertFalse(SemanticsProperties.Focused in after && after[SemanticsProperties.Focused])
        ui.runOnIdle { assertTrue(events.toString(), events.isEmpty()) }
    }

    @Test
    fun legacyDisabledSessionRejectsHeldEditorAndRetiredActionsEvenAfterReenable() {
        var enabled by mutableStateOf(true)
        var query by mutableStateOf("mail")
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MochiTheme {
                    MochiSearchBar(
                        query = query,
                        onQueryChange = {
                            events += "change:$it"
                            query = it
                        },
                        modifier = Modifier.testTag("bar"),
                        onCancel = { events += "cancel" },
                        onSearch = { events += "search:$it" },
                        cancelText = "Close mail",
                        enabled = enabled,
                        editorModifier = editorModifier,
                        clearText = "Erase mail query",
                    )
                }
            }
        }
        taggedEditor.performSemanticsAction(SemanticsActions.RequestFocus)
        val node = taggedEditor.assertIsFocused().fetchSemanticsNode()
        assertEquals(field.fetchSemanticsNode().id, node.id)
        assertTrue(ui.onNodeWithTag("bar").fetchSemanticsNode().id != node.id)
        val replace = checkNotNull(node.config[SemanticsActions.SetText].action)
        val search = checkNotNull(node.config[SemanticsActions.OnImeAction].action)
        val erase = checkNotNull(clear.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        val closeConfig = ui.onNodeWithContentDescription("Close mail").fetchSemanticsNode().config
        val cancel = checkNotNull(closeConfig[SemanticsActions.OnClick].action)
        fun replay() {
            ui.runOnIdle {
                replace(AnnotatedString("old"))
                search()
                erase()
                cancel()
            }
        }
        taggedEditor.performTouchInput { down(center) }
        ui.runOnIdle { enabled = false }
        taggedEditor.assertIsNotEnabled()
        ui.onRoot().performTouchInput { up() }
        replay()
        assertDisabledEditor("mail")
        ui.runOnIdle { query = "host" }
        assertDisabledEditor("host")
        ui.runOnIdle { enabled = true }
        clear.performTouchInput { down(center) }
        ui.runOnIdle { enabled = false }
        clear.assertIsNotEnabled()
        ui.runOnIdle { enabled = true }
        taggedEditor.assertIsNotFocused()
        ui.onRoot().performTouchInput { up() }
        ui.runOnIdle { assertTrue(events.toString(), events.isEmpty()) }
        taggedEditor.assertIsNotFocused().performSemanticsAction(SemanticsActions.RequestFocus)
        replay()
        taggedEditor.assertIsFocused().assertTextEquals("host")
        taggedEditor.performTextReplacement("fresh")
        taggedEditor.performImeAction()
        clear.performSemanticsAction(SemanticsActions.OnClick)
        taggedEditor.assertIsFocused().assertTextEquals("")
        ui.runOnIdle { assertEquals(listOf("change:fresh", "search:fresh", "change:"), events) }
    }

    @Test
    fun controlledDisabledOpenAndHeldCloseCannotClearOrRefocus() {
        var enabled by mutableStateOf(false)
        var expanded by mutableStateOf(false)
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MochiTheme {
                    MochiSearchBar(
                        query = "mail",
                        onQueryChange = { events += "query:$it" },
                        expanded = expanded,
                        onExpandedChange = {
                            events += "expanded:$it"
                            expanded = it
                        },
                        enabled = enabled,
                        onSearch = { events += "search:$it" },
                        editorModifier = editorModifier,
                        openText = "Find in inbox",
                        clearText = "Erase mail query",
                        cancelText = "Close mail",
                    )
                }
            }
        }
        val open = ui.onNodeWithContentDescription("Find in inbox")
        open.assertIsNotEnabled().performTouchInput { click() }
        open.performSemanticsAction(SemanticsActions.OnClick) { assertFalse(it()) }
        taggedEditor.assertDoesNotExist()
        ui.runOnIdle { expanded = true }
        assertDisabledEditor("mail")
        val dismiss = ui.onNodeWithContentDescription("Close mail")
        dismiss.assertIsNotEnabled().performTouchInput { click() }
        dismiss.performSemanticsAction(SemanticsActions.OnClick) { assertFalse(it()) }
        ui.runOnIdle { enabled = true }
        taggedEditor.assertIsNotFocused()
        ui.runOnIdle { expanded = false }
        open.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        taggedEditor.assertIsFocused()
        dismiss.performTouchInput { down(center) }
        ui.runOnIdle { enabled = false }
        taggedEditor.assertIsNotEnabled()
        ui.runOnIdle { enabled = true }
        taggedEditor.assertIsNotFocused()
        ui.onRoot().performTouchInput { up() }
        taggedEditor.assertIsNotFocused().assertTextEquals("mail")
        ui.runOnIdle { assertEquals(listOf("expanded:true"), events) }
        dismiss.performTouchInput { click() }
        taggedEditor.assertDoesNotExist()
        ui.runOnIdle { assertEquals(listOf("expanded:true", "query:", "expanded:false"), events) }
    }

    @Test
    fun overlayPreservesDefaultNamedTrailingAndFullPositionalCalls() {
        var form by mutableStateOf("defaults")
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MochiTheme {
                    when (form) {
                        "defaults" -> MochiSearchOverlay(
                            true, {}, "defaults", {},
                            content = { fraction -> SideEffect { pullFraction = fraction } },
                        )
                        "named" -> MochiSearchOverlay(
                            expanded = true,
                            onExpandedChange = {},
                            query = "named",
                            onQueryChange = {},
                            placeholder = "Find mail",
                            content = { fraction -> SideEffect { pullFraction = fraction } },
                        )
                        "trailing" -> MochiSearchOverlay(true, {}, "trailing", {}) { fraction ->
                            SideEffect { pullFraction = fraction }
                        }
                        // 第 13 个位置实参必须仍是括号内的 content，而不是 editorModifier。
                        else -> MochiSearchOverlay(
                            true,
                            {},
                            "positional",
                            { events += "query:$it" },
                            Modifier.testTag("overlay"),
                            true,
                            "Find mail",
                            null,
                            0.dp,
                            { events += "search:$it" },
                            MochiSearchOverlayDefaults.colors(),
                            { 1f },
                            { fraction -> SideEffect { pullFraction = fraction } },
                        )
                    }
                }
            }
        }
        for (expected in listOf("defaults", "named", "trailing", "positional")) {
            ui.runOnIdle {
                if (form != expected) {
                    pullFraction = Float.NaN
                    form = expected
                }
            }
            field.assertTextEquals(expected)
            ui.runOnIdle { assertEquals(0f, pullFraction, 0f) }
        }
        ui.onNodeWithTag("overlay").assertExists()
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        field.performImeAction()
        field.performTextReplacement("updated")
        ui.runOnIdle { assertEquals(listOf("search:positional", "query:updated"), events) }
    }

    @Test
    fun overlayDisabledEditorStillAllowsSeparateDismissWithoutClearing() {
        var expanded by mutableStateOf(true)
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MochiTheme {
                    MochiSearchOverlayWithEditor(
                        expanded = expanded,
                        onExpandedChange = {
                            events += "expanded:$it"
                            expanded = it
                        },
                        query = "mail",
                        onQueryChange = { events += "query:$it" },
                        enabled = false,
                        onSearch = { events += "search:$it" },
                        editorModifier = editorModifier,
                        clearText = "Erase mail query",
                    ) { fraction -> SideEffect { pullFraction = fraction } }
                }
            }
        }
        assertDisabledEditor("mail")
        ui.runOnIdle { assertEquals(0f, pullFraction, 0f) }
        ui.onNodeWithText("收起").performTouchInput { click() }
        taggedEditor.assertDoesNotExist()
        ui.runOnIdle { assertEquals(listOf("expanded:false"), events) }
    }
}
