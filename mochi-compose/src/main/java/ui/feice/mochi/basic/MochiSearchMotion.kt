// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package ui.feice.mochi.basic

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.effect.glass.GlassFill
import ui.feice.mochi.effect.glass.GlassSurface
import ui.feice.mochi.effect.metaball.MochiBlob
import ui.feice.mochi.effect.metaball.MochiMetaballColors
import ui.feice.mochi.effect.metaball.MochiMetaballFrame
import ui.feice.mochi.effect.metaball.drawMochiMetaball
import ui.feice.mochi.effect.metaball.rememberMochiMetaballRenderer
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.smoothstep

/** 图层用物理坐标；排版用逻辑边距。两者从同一帧推导，反向时不切换曲线或重置锚点。 */
internal data class SearchFrame(
    val field: Rect,
    val button: Rect,
    val start: Float,
    val end: Float,
    val contentEnd: Float,
    val fuse: Float,
    val closeAlpha: Float,
)

internal fun searchFrame(
    progress: Float,
    width: Float,
    height: Float,
    gap: Float,
    collapseToIcon: Boolean,
    rtl: Boolean,
): SearchFrame {
    val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    // 先拉长，再吸住末端圆头，随后拉细连接处，最后断开留出间隔。
    val stretch = smoothstep(0f, 0.4f, p)
    val stick = smoothstep(0.32f, 0.62f, p)
    val peel = smoothstep(0.54f, 0.82f, p)
    val split = smoothstep(0.78f, 1f, p)
    val diameter = height.coerceAtMost(width)
    val start = if (collapseToIcon) (width - diameter) * (1f - stretch) else 0f
    val inset = diameter * (0.2f * stretch + 0.52f * stick + 0.28f * peel) + gap * split
    val end = inset.coerceIn(0f, (width - start - diameter).coerceAtLeast(0f))
    fun rect(from: Float, to: Float): Rect = if (rtl) Rect(width - to, 0f, width - from, height) else Rect(from, 0f, to, height)
    return SearchFrame(
        field = rect(start, width - end),
        button = rect(width - diameter, width),
        start = start,
        end = end,
        contentEnd = maxOf(end, diameter * stick),
        fuse = diameter * 0.38f * stick * (1f - split),
        closeAlpha = smoothstep(0.62f, 0.82f, p),
    )
}

@Composable
internal fun LiquidSearchLayout(
    expanded: Boolean,
    collapseToIcon: Boolean,
    height: Dp,
    glass: GlassFill?,
    color: Color,
    modifier: Modifier = Modifier,
    action: @Composable (opening: Boolean) -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val target = if (expanded) 1f else 0f
    // 减动时不保留仍在运行的弹簧，恢复动画时也从当前端点开始。
    val progress = if (mochiReduceMotion()) {
        target
    } else {
        val value by animateFloatAsState(
            target,
            if (expanded) MochiMotionTokens.Present else MochiMotionTokens.Settle,
            label = "searchExpansion",
        )
        value
    }
    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val density = LocalDensity.current
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val frame = searchFrame(
            progress = progress,
            width = constraints.maxWidth.toFloat(),
            height = constraints.maxHeight.toFloat(),
            gap = with(density) { 8.dp.toPx() },
            collapseToIcon = collapseToIcon,
            rtl = rtl,
        )
        val a = frame.field
        val b = frame.button
        val radius = minOf(b.width, b.height) / 2f
        if (glass != null) {
            GlassSurface(
                glass, null, null, Modifier.matchParentSize(),
                fillMerge = { out ->
                    out.setMain(a.left, a.top, a.right, a.bottom, radius)
                    if (frame.end > 0f) out.addPartner(b.left, b.top, b.right, b.bottom, radius, frame.fuse)
                    true
                },
            )
        } else {
            val renderer = rememberMochiMetaballRenderer()
            val shape = MochiMetaballFrame(MochiBlob(a, radius), MochiBlob(b, radius), frame.fuse)
            val colors = MochiMetaballColors(color, if (frame.end > 0f) color else Color.Transparent, Color.Transparent)
            Spacer(Modifier.matchParentSize().drawBehind { drawMochiMetaball(renderer, shape, colors) })
        }
        val start = with(density) { frame.start.toDp() }
        // 圆钮出现后不得与输入框内部的清除热区重叠。
        val end = with(density) { frame.contentEnd.toDp() }
        if (expanded || !collapseToIcon) {
            // 不能按阶段替换编辑器或以 query 为 key，否则输入法的组合区和选择会丢失。
            Row(
                Modifier.fillMaxWidth().padding(start = start, end = end),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        } else {
            Box(Modifier.align(Alignment.CenterStart).padding(start = start)) { action(true) }
        }
        if (frame.closeAlpha > 0f) {
            Box(
                Modifier.align(Alignment.CenterEnd).size(height).graphicsLayer { alpha = frame.closeAlpha },
                contentAlignment = Alignment.Center,
            ) {
                if (expanded) {
                    action(false)
                } else {
                    // 正在回收的圆钮只保留图形，不拦截下一次展开，也不再提供取消语义。
                    ClearGlyph(MochiTheme.colorScheme.onSurface, glyphSize = 12.dp, stroke = 1.8.dp)
                }
            }
        }
    }
}
