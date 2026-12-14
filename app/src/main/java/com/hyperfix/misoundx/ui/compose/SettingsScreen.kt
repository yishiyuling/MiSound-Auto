package com.hyperfix.misoundx.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R

/**
 * 设置页：四个开关 + 设备档位锁定。
 *
 * 开关读写仍走 Prefs，与 Hook 侧共享同一份偏好；
 * 设备锁定写 `device_lock_<id>`，Hook 侧经 provider 实时读取。
 */
@Composable
fun SettingsScreen(state: AppState) {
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
        Text(
            text = if (device.current) {
                "${device.label}　·　${stringResource(R.string.device_lock_current)}"
            } else {
                device.label
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LockButton(
                label = stringResource(R.string.btn_misound),
                selected = device.locked == Config.EFFECT_MISOUND,
                modifier = Modifier.weight(1f),
                onClick = { state.setLock(device.id, Config.EFFECT_MISOUND) }
            )
            LockButton(
                label = stringResource(R.string.btn_dolby),
                selected = device.locked == Config.EFFECT_DOLBY,
                modifier = Modifier.weight(1f),
                onClick = { state.setLock(device.id, Config.EFFECT_DOLBY) }
            )
            LockButton(
                label = stringResource(R.string.btn_none),
                selected = device.locked == Config.EFFECT_NONE,
                modifier = Modifier.weight(1f),
                onClick = { state.setLock(device.id, Config.EFFECT_NONE) }
            )
        }
    }
}

@Composable
private fun LockButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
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
        Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}
