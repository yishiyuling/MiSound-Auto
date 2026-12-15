package com.hyperfix.misoundx.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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

/**
 * 主页：状态卡 + 切换卡。
 *
 * 档位与沉浸声的高亮完全跟随 Hook 上报的真实值；
 * 点击时先乐观高亮，真实值到达后覆盖。
 */
@Composable
fun HomeScreen(state: AppState) {
    val status = state.status
    val enabled = status?.enabled ?: true
    // 回执未到（pending 非空）期间禁用全部档位/沉浸声按钮：
    // 2 秒命令槽只执行最后一次点击，避免连点导致"点了 A 却执行 B"
    val canSwitch = enabled && state.pending == null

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
        }

        SectionHeader(stringResource(R.string.section_test))

        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SegmentButton(
                    label = stringResource(R.string.btn_misound),
                    selected = state.effect == Config.EFFECT_MISOUND,
                    enabled = canSwitch,
                    pending = state.pending == Config.EFFECT_MISOUND,
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand(Config.EFFECT_MISOUND, "切换 → 小米音效") }

                SegmentButton(
                    label = stringResource(R.string.btn_dolby),
                    selected = state.effect == Config.EFFECT_DOLBY,
                    enabled = canSwitch,
                    pending = state.pending == Config.EFFECT_DOLBY,
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand(Config.EFFECT_DOLBY, "切换 → 杜比全景声") }

                SegmentButton(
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
                SegmentButton(
                    label = stringResource(R.string.btn_spatial_on),
                    selected = state.spatial == true,
                    enabled = canSwitch,
                    pending = state.pending == "spatial:on",
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand("spatial:on", "沉浸声 开") }

                SegmentButton(
                    label = stringResource(R.string.btn_spatial_off),
                    selected = state.spatial == false,
                    enabled = canSwitch,
                    pending = state.pending == "spatial:off",
                    modifier = Modifier.weight(1f)
                ) { state.sendCommand("spatial:off", "沉浸声 关") }
            }
        }
    }
}

@Composable
internal fun SectionCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp)
    )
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

@Composable
private fun SegmentButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    pending: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        enabled = enabled && !pending,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = if (selected) {
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    ) {
        Text(
            text = if (pending) "已下发" else label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1
        )
    }
}
