package com.hyperfix.misoundx.ui.compose

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.ui.liquid.LiquidGlassButton
import com.hyperfix.misoundx.ui.liquid.LiquidGlassCard
import com.hyperfix.misoundx.ui.liquid.LocalLiquidPalette

/** 液态玻璃分组卡片（主页 / 设置 / 关于共用） */
@Composable
internal fun SectionCard(
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit
) {
    LiquidGlassCard(
        modifier = modifier,
        cornerRadius = 26.dp,
        tint = tint,
        contentPadding = 18.dp,
        content = content
    )
}

/** 分组标题 */
@Composable
internal fun SectionHeader(text: String) {
    val palette = LocalLiquidPalette.current
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
        color = palette.textSecondary,
        modifier = Modifier.padding(start = 10.dp, top = 22.dp, bottom = 10.dp)
    )
}

/**
 * 液态玻璃单选式胶囊按钮（主页档位/沉浸声 与 设置页设备锁定共用）。
 *
 * 选中：高透主色玻璃；未选中：透明磨砂玻璃；待回执：半透「已下发」并禁用。
 *
 * @param compact 设置页设备行用的紧凑尺寸（高 40dp）
 * @param pending 已下发但真实值未回执：显示「已下发」并禁用
 */
@Composable
internal fun SelectButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    pending: Boolean = false,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalLiquidPalette.current
    val active = enabled && !pending

    LiquidGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = active,
        height = if (compact) 40.dp else 48.dp,
        horizontalPadding = if (compact) 6.dp else 8.dp,
        tint = if (selected) palette.accent else Color.Unspecified,
        surfaceColor = if (selected) Color.Unspecified else palette.buttonIdleSurface
    ) {
        Text(
            text = if (pending) stringResource(R.string.btn_pending) else label,
            color = if (selected) Color.White else palette.textPrimary,
            fontSize = if (compact) 12.sp else 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
