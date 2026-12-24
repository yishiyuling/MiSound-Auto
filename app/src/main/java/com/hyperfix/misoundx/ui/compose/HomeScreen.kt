package com.hyperfix.misoundx.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.ui.UiMetrics
import com.hyperfix.misoundx.ui.liquid.LiquidBadge
import com.hyperfix.misoundx.ui.liquid.LiquidGlassButton
import com.hyperfix.misoundx.ui.liquid.LiquidIcons
import com.hyperfix.misoundx.ui.liquid.LocalLiquidPalette

/**
 * 主页：液态玻璃状态概览卡 + 恢复提示 + 实时音效切换面板。
 *
 * 档位与沉浸声的高亮完全跟随 Hook 上报的真实值，不做乐观高亮；
 * 点击后按钮进入「已下发」并禁用，真实值到达或超时后恢复。
 */
@Composable
fun HomeScreen(state: AppState) {
    val palette = LocalLiquidPalette.current
    val status = state.status
    // 总开关直接取可观察状态（单一来源）：设置页拨动后按钮立即响应
    val enabled = state.switchEnabled
    // 回执未到（pending 非空）期间禁用全部档位/沉浸声按钮：
    // 2 秒命令槽只执行最后一次点击，避免连点导致"点了 A 却执行 B"
    val canSwitch = enabled && state.pending == null

    val entryText = when (state.hookReady) {
        true -> stringResource(R.string.entry_ready_yes)
        false -> stringResource(R.string.entry_ready_no)
        null -> stringResource(R.string.entry_ready_unknown)
    }
    val stale = state.heartbeatAgeMs < 0 || state.heartbeatAgeMs > UiMetrics.HEARTBEAT_STALE_MS
    val dotColor = status?.let { colorResource(it.dotColorRes) } ?: palette.danger

    val currentEffectBadge = when (state.effect) {
        Config.EFFECT_MISOUND -> stringResource(R.string.btn_misound)
        Config.EFFECT_DOLBY -> stringResource(R.string.btn_dolby)
        Config.EFFECT_NONE -> stringResource(R.string.btn_none)
        else -> "-"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 68.dp, bottom = 108.dp)
    ) {
        // 状态概览 Hero 玻璃卡
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(dotColor.copy(alpha = 0.16f))
                        .border(0.8.dp, dotColor.copy(alpha = 0.36f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LiquidIcons.SoundWave,
                        contentDescription = null,
                        tint = dotColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = status?.statusText ?: "-",
                            color = palette.textSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (state.effect.isNotEmpty()) {
                    LiquidBadge(text = currentEffectBadge, color = palette.accent)
                }
            }

            HorizontalDivider(color = palette.divider)
            Spacer(Modifier.height(6.dp))

            InfoRow(
                title = stringResource(R.string.row_status),
                value = status?.statusText ?: "-",
                dotColor = dotColor
            )
            InfoRow(stringResource(R.string.row_beat), status?.beatText ?: "-")
            InfoRow(stringResource(R.string.row_target), state.target.ifEmpty { "-" })
            InfoRow(stringResource(R.string.row_rules), status?.rulesText ?: "-")
            InfoRow(stringResource(R.string.row_last_write), status?.lastWriteText ?: "-")
            InfoRow(stringResource(R.string.row_entry), entryText)
        }

        // 入口未就绪或目标应用失活：琥珀光感玻璃提示卡 + 胶囊恢复按钮
        if (state.hookReady == false || stale) {
            Spacer(Modifier.height(14.dp))
            SectionCard(
                tint = palette.warning.copy(alpha = if (palette.isLight) 0.16f else 0.18f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = LiquidIcons.AlertBolt,
                        contentDescription = null,
                        tint = palette.warning,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (stale) {
                            stringResource(R.string.stale_hint)
                        } else {
                            stringResource(R.string.entry_recover_hint)
                        },
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                LiquidGlassButton(
                    onClick = { state.openTargetSettings() },
                    modifier = Modifier.fillMaxWidth(),
                    height = 44.dp,
                    tint = palette.warning
                ) {
                    Text(
                        text = stringResource(R.string.action_open_target),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        SectionHeader(stringResource(R.string.section_test))

        // 音效切换玻璃控制板
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = LiquidIcons.SoundWave,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.home_effect_section),
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                LiquidBadge(
                    text = when (state.spatial) {
                        true -> stringResource(R.string.home_spatial_on)
                        false -> stringResource(R.string.home_spatial_off)
                        null -> stringResource(R.string.home_spatial_unknown)
                    },
                    color = if (state.spatial == true) palette.success else palette.textTertiary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectButton(
                    label = stringResource(R.string.btn_misound),
                    selected = state.effect == Config.EFFECT_MISOUND,
                    enabled = canSwitch,
                    pending = state.pending == Config.EFFECT_MISOUND,
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand(Config.EFFECT_MISOUND, "切换 → 小米音效") }

                SelectButton(
                    label = stringResource(R.string.btn_dolby),
                    selected = state.effect == Config.EFFECT_DOLBY,
                    enabled = canSwitch,
                    pending = state.pending == Config.EFFECT_DOLBY,
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand(Config.EFFECT_DOLBY, "切换 → 杜比全景声") }

                SelectButton(
                    label = stringResource(R.string.btn_none),
                    selected = state.effect == Config.EFFECT_NONE,
                    enabled = canSwitch,
                    pending = state.pending == Config.EFFECT_NONE,
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand(Config.EFFECT_NONE, "切换 → 原声") }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = palette.divider)
            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = LiquidIcons.SpatialOrbit,
                    contentDescription = null,
                    tint = palette.accentSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.home_spatial_section),
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SelectButton(
                    label = stringResource(R.string.btn_spatial_on),
                    selected = state.spatial == true,
                    enabled = canSwitch,
                    pending = state.pending == Config.CMD_SPATIAL_ON,
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand(Config.CMD_SPATIAL_ON, "沉浸声 开") }

                SelectButton(
                    label = stringResource(R.string.btn_spatial_off),
                    selected = state.spatial == false,
                    enabled = canSwitch,
                    pending = state.pending == Config.CMD_SPATIAL_OFF,
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand(Config.CMD_SPATIAL_OFF, "沉浸声 关") }
            }
        }
    }
}

@Composable
private fun InfoRow(title: String, value: String, dotColor: Color? = null) {
    val palette = LocalLiquidPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = title,
            color = palette.textSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.6f)
        )
    }
}
