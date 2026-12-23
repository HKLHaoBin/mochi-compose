// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package ui.feice.mochi.basic

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ui.feice.mochi.effect.content.MochiBlurCrossfade
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.theme.MochiTheme

/** 只读正文和按钮分属两个语义节点；旧文本淡出时只播报当前消息。 */
@Composable
internal fun PassiveToastContent(
    toast: MochiToastData,
    titleStyle: TextStyle,
    colors: MochiToastColors,
    modifier: Modifier = Modifier,
    onUndo: () -> Unit,
) {
    val label = toast.undoLabel
    Row(
        modifier
            .widthIn(max = 360.dp)
            .padding(start = 20.dp, end = if (label == null) 20.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .padding(vertical = 10.dp)
                .clearAndSetSemantics {
                    liveRegion = LiveRegionMode.Polite
                    text = AnnotatedString(listOfNotNull(toast.title, toast.subtitle).joinToString("\n"))
                },
        ) {
            MochiBlurText(toast.title, style = titleStyle, color = colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            MochiBlurCrossfade(toast.subtitle, contentAlignment = Alignment.CenterStart) { subtitle ->
                if (subtitle != null) {
                    Text(subtitle, style = MochiTheme.textStyles.bodySmall, color = colors.secondary, maxLines = 1)
                }
            }
        }
        if (label != null) {
            // ButtonCore 读取最新回调；替换时必须连同旧按压一起销毁，不能让旧 UP 撤销新消息。
            key(toast) {
                MochiButton(onClick = onUndo, modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
                    Text(label)
                }
            }
        }
    }
}

/** inverseOnSurface 在部分动态配色中偏灰；默认提示前景向同明暗方向提至高对比，保留可用的色相。 */
internal fun toastContentColor(container: Color, preferred: Color): Color = contrastingContentColor(container, preferred, 12f)

internal fun contrastRatio(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

internal fun contrastingContentColor(container: Color, preferred: Color, target: Float): Color {
    val base = preferred.copy(alpha = 1f)
    if (contrastRatio(base, container) >= target) return base
    val extreme = if (contrastRatio(Color.White, container) >= contrastRatio(Color.Black, container)) Color.White else Color.Black
    if (contrastRatio(extreme, container) < target) return extreme
    var low = 0f
    var high = 1f
    repeat(16) {
        val mid = (low + high) / 2f
        if (contrastRatio(lerp(base, extreme, mid), container) >= target) high = mid else low = mid
    }
    return lerp(base, extreme, high)
}
