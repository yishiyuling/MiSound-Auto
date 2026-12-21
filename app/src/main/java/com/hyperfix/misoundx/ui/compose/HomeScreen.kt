package com.hyperfix.misoundx.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.ui.UiMetrics

/**
 * 主页：状态卡 + 切换卡。
 *
 * 档位与沉浸声的高亮完全跟随 Hook 上报的真实值，不做乐观高亮；
 * 点击后按钮进入「已下发」并禁用，真实值到达或超时后恢复。
 */
@Composable
fun HomeScreen(state: AppState) {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 28.dp)
    ) {
        SectionCard {
            InfoRow(
                title = stringResource(R.string.row_status),
                value = status?.statusText ?: "-",
                dotColor = status?.let { colorResource(it.dotColorRes) }
            )
            InfoRow(stringResource(R.string.row_beat), status?.beatText ?: "-")
            InfoRow(stringResource(R.string.row_target), state.target.ifEmpty { "-" })
            InfoRow(stringResource(R.string.row_rules), status?.rulesText ?: "-")
            InfoRow(stringResource(R.string.row_last_write), status?.lastWriteText ?: "-")
            InfoRow(stringResource(R.string.row_entry), entryText)
        }

        // 入口未就绪或目标应用失活：给出一条可点击的恢复提示
        if (state.hookReady == false || stale) {
            Spacer(Modifier.height(12.dp))
            SectionCard {
                Text(
                    text = if (stale) {
                        stringResource(R.string.stale_hint)
                    } else {
                        stringResource(R.string.entry_recover_hint)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { state.openTargetSettings() }) {
                    Text(
                        text = stringResource(R.string.action_open_target),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        SectionHeader(stringResource(R.string.section_test))

        SectionCard {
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

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.6f)
        )
    }
}
