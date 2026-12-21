package com.hyperfix.misoundx.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R

/**
 * 设置页：七个开关 + 设备档位锁定。
 *
 * 开关读写仍走 Prefs，与 Hook 侧共享同一份偏好；
 * 设备锁定写 `device_lock_<id>`，Hook 侧经 provider 实时读取。
 */
@Composable
fun SettingsScreen(state: AppState) {
    val hookDiagText = when (state.hookDiag) {
        null -> stringResource(R.string.hook_diag_none)
        true -> stringResource(R.string.state_on)
        false -> stringResource(R.string.state_off)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 28.dp)
    ) {
        SectionHeader(stringResource(R.string.section_general))

        SectionCard {
            SwitchRow(
                title = stringResource(R.string.switch_master),
                summary = stringResource(R.string.switch_master_sub),
                checked = state.switchEnabled
            ) { state.updateSwitchEnabled(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SwitchRow(
                title = stringResource(R.string.switch_auto),
                summary = stringResource(R.string.switch_auto_sub),
                checked = state.switchAuto
            ) { state.updateSwitchAuto(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SwitchRow(
                title = stringResource(R.string.switch_spatial),
                summary = stringResource(R.string.switch_spatial_sub),
                checked = state.switchSpatial
            ) { state.updateSwitchSpatial(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SwitchRow(
                title = stringResource(R.string.switch_spatial_restore),
                summary = stringResource(R.string.switch_spatial_restore_sub),
                checked = state.switchSpatialRestore
            ) { state.updateSwitchSpatialRestore(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SwitchRow(
                title = stringResource(R.string.switch_diagnostic),
                summary = stringResource(R.string.switch_diagnostic_sub, hookDiagText),
                checked = state.switchDiagnostic
            ) { state.updateSwitchDiagnostic(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SwitchRow(
                title = stringResource(R.string.switch_hz),
                summary = stringResource(R.string.switch_hz_sub),
                checked = state.switchHz
            ) { state.updateSwitchHz(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SwitchRow(
                title = stringResource(R.string.switch_auto_wake),
                summary = stringResource(R.string.switch_auto_wake_sub),
                checked = state.switchAutoWake
            ) { state.updateSwitchAutoWake(it) }
        }

        SectionHeader(stringResource(R.string.section_device_lock))

        Text(
            text = stringResource(R.string.device_lock_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )

        SectionCard {
            if (state.devices.isEmpty()) {
                Text(
                    text = stringResource(R.string.device_lock_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.devices.forEachIndexed { index, device ->
                    if (index > 0) Spacer(Modifier.height(18.dp))
                    DeviceLockRow(device = device, state = state)
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DeviceLockRow(device: DeviceRow, state: AppState) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (device.current) {
                    "${device.label}　·　${stringResource(R.string.device_lock_current)}"
                } else {
                    device.label
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            // 已锁定的设备才显示「解锁」：删除锁定键后该设备恢复自动规则
            if (device.locked.isNotEmpty()) {
                TextButton(
                    onClick = { state.clearLock(device.id) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = stringResource(R.string.device_lock_clear),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SelectButton(
                label = stringResource(R.string.lock_btn_misound),
                selected = device.locked == Config.EFFECT_MISOUND,
                enabled = true,
                compact = true,
                modifier = Modifier.weight(1f)
            ) { state.setLock(device.id, Config.EFFECT_MISOUND) }

            SelectButton(
                label = stringResource(R.string.lock_btn_dolby),
                selected = device.locked == Config.EFFECT_DOLBY,
                enabled = true,
                compact = true,
                modifier = Modifier.weight(1f)
            ) { state.setLock(device.id, Config.EFFECT_DOLBY) }

            SelectButton(
                label = stringResource(R.string.lock_btn_none),
                selected = device.locked == Config.EFFECT_NONE,
                enabled = true,
                compact = true,
                modifier = Modifier.weight(1f)
            ) { state.setLock(device.id, Config.EFFECT_NONE) }
        }
    }
}
