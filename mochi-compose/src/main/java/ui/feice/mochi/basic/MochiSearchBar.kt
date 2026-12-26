// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package ui.feice.mochi.basic

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import ui.feice.mochi.R
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.basic.parts.MinTouchTarget
import ui.feice.mochi.basic.parts.mochiPointerInput
import ui.feice.mochi.effect.glass.GlassRole
import ui.feice.mochi.effect.glass.GlassSurface
import ui.feice.mochi.effect.glass.engine.rememberGlassGlow
import ui.feice.mochi.effect.glass.rememberGlassFill
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiIcon
import ui.feice.mochi.theme.MochiTheme

public object MochiSearchBarDefaults {
    /** 输入胶囊的高度；并排的按钮（如侧边栏头部的「新建」）用同一个值 */
    public val Height: Dp = 36.dp
}

/**
 * iOS 的搜索栏：
 * - 胶囊输入框，左边放大镜，有内容时右边出现清除按钮
 * - 聚焦时右边滑进来一颗圆形 ✕ 按钮（iOS 26 的样子，带按压形变和发光），输入框同步收窄让位；
 *   点它清空、收起键盘、按钮滑出去
 * - 清除按钮看起来 18dp，可点区域按整个输入框高度算
 *
 * 想要 iOS「往下拉才露出搜索栏」的效果，把它放进 MochiLargeTitleScaffold 的 searchBar。
 * [editorModifier] 直接修饰输入节点；[clearText] 命名框内清除钮。[enabled] 为 false 时结束编辑，保留查询。
 */
@Composable
public fun MochiSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.mochi_search),
    /** 右边 ✕ 按钮的无障碍说明 */
    cancelText: String = stringResource(R.string.mochi_cancel),
    onSearch: (String) -> Unit = {},
    onCancel: () -> Unit = {},
    /** 输入胶囊和取消钮的高度；和栏按钮（44dp）并排时传 [MochiButtonDefaults.BarItemSize]，上下边才对齐 */
    height: Dp = MochiSearchBarDefaults.Height,
    enabled: Boolean = true,
    editorModifier: Modifier = Modifier,
    clearText: String = stringResource(R.string.mochi_clear),
): Unit = SearchBarContent(
    query = query,
    onQueryChange = onQueryChange,
    modifier = modifier,
    placeholder = placeholder,
    cancelText = cancelText,
    onSearch = onSearch,
    onCancel = onCancel,
    height = height,
    enabled = enabled,
    editorModifier = editorModifier,
    clearText = clearText,
)

/**
 * 原位液态搜索。由调用方回写 [expanded]，展开时请求一次焦点；输入或过滤重排不重启展开。
 * [collapseToIcon] 为 true 时收至栏尾的放大镜；为 false 时保留整条输入框，聚焦即请求展开。
 * 显式关闭先清空、清焦，再以 `onExpandedChange(false)` 通知一次；外部收起不修改 [query]。
 * [editorModifier] 直接修饰输入节点。[openText]、[clearText] 分别命名打开和框内清除按钮。
 * [enabled] 为 false 时不可编辑或打开；禁用不修改受控状态，重新启用不自动抢焦点。
 * 请提供有界宽度。默认高 48dp，与顶栏按钮并排时可传 [MochiButtonDefaults.BarItemSize]。
 */
@Composable
public fun MochiSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    collapseToIcon: Boolean = true,
    placeholder: String = stringResource(R.string.mochi_search),
    cancelText: String = stringResource(R.string.mochi_cancel),
    onSearch: (String) -> Unit = {},
    height: Dp = MochiButtonDefaults.Height,
    enabled: Boolean = true,
    editorModifier: Modifier = Modifier,
    openText: String = stringResource(R.string.mochi_search),
    clearText: String = stringResource(R.string.mochi_clear),
): Unit = SearchBarContent(
    query = query,
    onQueryChange = onQueryChange,
    modifier = modifier,
    placeholder = placeholder,
    cancelText = cancelText,
    onSearch = onSearch,
    onCancel = { onExpandedChange(false) },
    height = height,
    enabled = enabled,
    editorModifier = editorModifier,
    openText = openText,
    clearText = clearText,
    expanded = expanded,
    onExpand = { onExpandedChange(true) },
    collapseToIcon = collapseToIcon,
)

@Composable
private fun SearchBarContent(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier,
    placeholder: String,
    cancelText: String,
    onSearch: (String) -> Unit,
    onCancel: () -> Unit,
    height: Dp,
    enabled: Boolean,
    editorModifier: Modifier,
    clearText: String,
    openText: String = "",
    expanded: Boolean? = null,
    onExpand: () -> Unit = {},
    collapseToIcon: Boolean = false,
) {
    val cs = MochiTheme.colorScheme
    val ts = MochiTheme.textStyles
    val feedback = MochiTheme.feedback
    var focused by remember(enabled) { mutableStateOf(false) }
    // 禁用、移除编辑器或明确取消均结束本次会话。重新启用不能复活旧 IME、语义动作或尚未抬起的手指。
    var editSession by remember(enabled, collapseToIcon && expanded == false) { mutableStateOf(Any()) }
    val session = editSession
    val activeSession by rememberUpdatedState(if (enabled) session else null)
    DisposableEffect(session) {
        onDispose { if (editSession === session) editSession = Any() }
    }
    fun canEdit() = session === activeSession && session === editSession
    val focus = LocalFocusManager.current
    val requester = remember(session) { FocusRequester() }
    val liquid = expanded != null
    val currentExpanded by rememberUpdatedState(expanded)
    val currentChange by rememberUpdatedState(onQueryChange)
    val currentExpand by rememberUpdatedState(onExpand)
    val currentCancel by rememberUpdatedState(onCancel)
    val open: () -> Unit = {
        if (canEdit() && currentExpanded == false) currentExpand()
    }
    val cancel: () -> Unit = {
        if (canEdit() && (currentExpanded ?: focused)) {
            editSession = Any()
            currentChange("")
            if (focused) focus.clearFocus()
            focused = false
            currentCancel()
        }
    }
    val legacyFocus = !liquid && focused
    val pState = animateFloatAsState(if (legacyFocus) 1f else 0f, MochiMotionTokens.Control, label = "cancel")
    // 取消按钮的透明度单独走短时长，不跟宽度的弹簧拖（编排规则：透明度独立且短）
    val cancelAlphaState = animateFloatAsState(
        if (legacyFocus) 1f else 0f,
        if (legacyFocus) MochiMotionTokens.Fade else MochiMotionTokens.FadeOut,
        label = "cancelAlpha",
    )
    val showCancel by remember(liquid, enabled) {
        derivedStateOf { !liquid && (focused || pState.value > 0.001f || cancelAlphaState.value > 0.001f) }
    }
    val fieldColor = cs.onSurface.copy(alpha = 0.08f)
    val hint = cs.onSurfaceVariant
    val currentQuery by rememberUpdatedState(query)
    val currentOnSearch by rememberUpdatedState(onSearch)
    val inputStyle = remember(ts.bodyLarge, cs.onSurface) { ts.bodyLarge.copy(color = cs.onSurface) }
    val cursorBrush = remember(cs.primary) { SolidColor(cs.primary) }
    val keyboardActions = remember(session) {
        KeyboardActions(onSearch = { if (canEdit()) currentOnSearch(currentQuery) })
    }

    // 放在提供了背景来源的栏里（标题脚手架的顶栏）且主题有 controlGlass 时，输入框画成玻璃；正文里的仍是纯色底
    val glass = rememberGlassFill(GlassRole.Control)
    val fieldInteraction = remember(session) { MutableInteractionSource() }
    val glassGlow = if (glass != null && !liquid && enabled) key(session) { rememberGlassGlow(fieldInteraction) } else null
    val row: @Composable RowScope.() -> Unit = {
        Box(Modifier.weight(1f).height(height)) {
            if (!liquid && glass != null) GlassSurface(glass, null, glassGlow, Modifier.matchParentSize())
            Row(
                Modifier
                    .matchParentSize()
                    .then(if (enabled) Modifier else Modifier.alpha(MochiDefaults.DisabledAlpha))
                    .then(if (!liquid && glass == null) Modifier.background(fieldColor, MochiCapsule) else Modifier)
                    .mochiPointerInput(fieldInteraction, session) {
                        if (!enabled) return@mochiPointerInput
                        detectTapGestures(
                            onPress = { offset ->
                                val press = PressInteraction.Press(offset)
                                fieldInteraction.emit(press)
                                val released = try {
                                    tryAwaitRelease()
                                } finally {
                                    fieldInteraction.emit(PressInteraction.Release(press))
                                }
                                if (released && canEdit()) requester.requestFocus()
                            },
                        )
                    }
                    // 放大镜离左端和离上下一样远（(高 − 18) / 2）：它和胶囊的圆头同心
                    .padding(start = (height - 18.dp) / 2, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MagnifierGlyph(hint)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    // 占位文字淡入淡出，不瞬切（和 MochiTextField 同一个）
                    FieldPlaceholder(placeholder, query.isEmpty(), ts.bodyLarge, hint)
                    // 仅会话切换时卸载输入节点，连同其内部焦点、手势和输入连接一起失效。
                    key(session) {
                        BasicTextField(
                            value = query,
                            onValueChange = { if (canEdit()) currentChange(it) },
                            enabled = enabled,
                            singleLine = true,
                            textStyle = inputStyle,
                            cursorBrush = cursorBrush,
                            keyboardOptions = SearchBarKeyboardOptions,
                            keyboardActions = keyboardActions,
                            modifier = editorModifier
                                .fillMaxWidth()
                                .focusRequester(requester)
                                .onFocusChanged {
                                    if (!canEdit()) return@onFocusChanged
                                    val gained = it.isFocused && !focused
                                    focused = it.isFocused
                                    if (gained && !collapseToIcon) open()
                                },
                        )
                    }
                    // 编辑器实际进入组合后再请求；外层可能由懒列表延后测量。
                    if (expanded == true) {
                        // 焦点属于展开这一刻，不跟随 enabled 重启。
                        LaunchedEffect(Unit) { if (canEdit() && !focused) requester.requestFocus() }
                    }
                }
                // 清除按钮占位一直保留，只在原地缩放淡入淡出（固定位置的小按钮不随占位增长滑进来）
                val clearState = animateFloatAsState(
                    if (query.isNotEmpty()) 1f else 0f,
                    if (query.isNotEmpty()) MochiMotionTokens.Pop else MochiMotionTokens.Settle,
                    label = "clear",
                )
                val showClear = query.isNotEmpty() || clearState.value > 0.001f
                val clearAction = when {
                    query.isEmpty() -> Modifier
                    !enabled -> Modifier.semantics {
                        contentDescription = clearText
                        disabled()
                    }
                    else -> Modifier
                        .clickable(remember { MutableInteractionSource() }, indication = null) {
                            if (canEdit() && currentQuery.isNotEmpty()) {
                                feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Light)
                                currentChange("")
                            }
                        }
                        .semantics { contentDescription = clearText }
                }
                Box(
                    Modifier.size(width = 32.dp, height = height).then(clearAction),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    if (showClear) {
                        Box(
                            Modifier
                                .size(18.dp)
                                .graphicsLayer {
                                    val c = clearState.value
                                    alpha = c.coerceIn(0f, 1f)
                                    scaleX = 0.5f + 0.5f * c
                                    scaleY = 0.5f + 0.5f * c
                                }
                                .background(hint.copy(alpha = 0.6f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            ClearGlyph(cs.surface)
                        }
                    }
                }
            }
        }
        // ✕ 按钮：宽度和透明度都跟着聚焦进度走，输入框靠 weight 自动让位；未展开时不挂载，不污染读屏与空置玻璃
        if (showCancel) {
            Box(
                Modifier
                    .layout { m, c ->
                        val pl = m.measure(c.copy(minWidth = 0))
                        val p = pState.value
                        // 弹簧收回时会略微冲过 0，宽度不能是负的
                        val w = (pl.width * p).roundToInt().coerceAtLeast(0)
                        val x = if (layoutDirection == LayoutDirection.Rtl) w - pl.width else 0
                        layout(w, pl.height) { pl.place(x, 0) }
                    }
                    .graphicsLayer {
                        alpha = cancelAlphaState.value
                        val s = 0.6f + 0.4f * pState.value.coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                    },
            ) {
                CompositionLocalProvider(LocalBarControlGlass provides (glass ?: LocalBarControlGlass.current)) {
                    key(session) {
                        SearchAction(
                            label = cancelText,
                            enabled = enabled && focused,
                            height = height,
                            container = fieldColor,
                            modifier = Modifier.padding(start = 8.dp),
                            onClick = cancel,
                        ) { ClearGlyph(cs.onSurface, glyphSize = 12.dp, stroke = 1.8.dp) }
                    }
                }
            }
        }
    }
    if (expanded == null) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = row)
    } else {
        LiquidSearchLayout(
            expanded = expanded,
            collapseToIcon = collapseToIcon,
            height = height,
            glass = glass,
            color = fieldColor,
            modifier = modifier,
            action = { opening ->
                key(opening, session) {
                    CompositionLocalProvider(LocalBarControlGlass provides null) {
                        SearchAction(
                            label = if (opening) openText else cancelText,
                            enabled = enabled,
                            height = height,
                            container = Color.Transparent,
                            onClick = if (opening) open else cancel,
                        ) {
                            if (opening) MagnifierGlyph(hint) else ClearGlyph(cs.onSurface, glyphSize = 12.dp, stroke = 1.8.dp)
                        }
                    }
                }
            },
            content = row,
        )
        if (!expanded) {
            LaunchedEffect(Unit) {
                if (focused) focus.clearFocus()
                focused = false
            }
        }
    }
}

/** slide 让 ButtonCore 只管按压外观和独立的读屏点击。指针只由这里提交，不从回调猜来源。 */
@Composable
private fun SearchAction(
    label: String,
    enabled: Boolean,
    height: Dp,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val slide = remember { ButtonSlideHandle() }
    val click by rememberUpdatedState(onClick)
    val claimDown by rememberUpdatedState(LocalSearchActionDown.current)
    val feedback by rememberUpdatedState(MochiTheme.feedback)
    val colors = MochiButtonDefaults.colors(MochiButtonStyle.Glass).copy(
        container = container,
        pressedContainer = container,
        content = MochiTheme.colorScheme.onSurface,
    )
    val spec = bodyGlassSpec(MochiButtonStyle.Glass, colors, enabled)
    CompositionLocalProvider(LocalBarControlGlass provides (bodyGlass(spec) ?: LocalBarControlGlass.current)) {
        ButtonCore(
            onClick = onClick,
            enabled = enabled,
            colors = colors,
            cornerRadius = null,
            behavior = MochiButtonDefaults.behavior(),
            glassSpec = spec,
            slide = slide,
            modifier = modifier.size(height).semantics { contentDescription = label }.mochiPointerInput(enabled) {
                if (!enabled) return@mochiPointerInput
                val minPx = MinTouchTarget.roundToPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (currentEvent.changes.size != 1) return@awaitEachGesture
                    val dx = ((minPx - size.width + 1) / 2).coerceAtLeast(0)
                    val dy = ((minPx - size.height + 1) / 2).coerceAtLeast(0)
                    fun inside(p: Offset) = p.x >= -dx && p.x < size.width + dx && p.y >= -dy && p.y < size.height + dy
                    if (!inside(down.position)) return@awaitEachGesture
                    down.consume()
                    claimDown?.invoke(down.id)
                    slide.finger = down.position
                    slide.held = true
                    try {
                        // 等到 Final 才能看到父级在 Main 消费的移动或抬起。合成取消也会带 consumed。
                        awaitPointerEvent(PointerEventPass.Final)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val change = event.changes.singleOrNull() ?: break
                            if (change.id != down.id || change.isConsumed || !inside(change.position)) break
                            // 合批移动的末点可能已回到热区；中途越界仍取消本次点击。
                            if (change.historical.any { !inside(it.position) }) break
                            if (!change.pressed) {
                                if (event.type == PointerEventType.Release && change.changedToUp()) {
                                    change.consume()
                                    feedback.tap()
                                    click()
                                }
                                break
                            }
                            slide.finger = change.position
                        }
                    } finally {
                        slide.held = false
                    }
                }
            },
            content = content,
        )
    }
}

@Composable
internal fun MagnifierGlyph(color: Color, glyphSize: Dp = 18.dp) {
    MochiIcon("search", Modifier.size(glyphSize), tint = color) { slot ->
        Spacer(
            slot.drawWithCache {
                val s = size.width
                val strokeWidth = (s * (1.75f / 24f)).coerceAtLeast(1.4.dp.toPx())
                val stroke = Stroke(strokeWidth, cap = StrokeCap.Round)
                val radius = s * (8f / 24f)
                val center = Offset(s * (11f / 24f), s * (11f / 24f))
                val handleStart = Offset(s * (16.66f / 24f), s * (16.66f / 24f))
                val handleEnd = Offset(s * (21f / 24f), s * (21f / 24f))
                onDrawBehind {
                    drawCircle(color, radius = radius, center = center, style = stroke)
                    drawLine(color, handleStart, handleEnd, strokeWidth = strokeWidth, cap = StrokeCap.Round)
                }
            },
        )
    }
}

private val SearchBarKeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)

@Composable
internal fun ClearGlyph(color: Color, glyphSize: Dp = 8.dp, stroke: Dp = 1.6.dp) {
    MochiIcon("x", Modifier.size(glyphSize), tint = color) { slot ->
        Spacer(
            slot.drawBehind {
                val w = stroke.toPx()
                val pad = w * 0.35f
                drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), w, StrokeCap.Round)
                drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), w, StrokeCap.Round)
            },
        )
    }
}
