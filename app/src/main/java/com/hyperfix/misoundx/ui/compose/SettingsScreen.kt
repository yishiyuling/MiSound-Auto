package com.hyperfix.misoundx.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.ui.liquid.LiquidBadge
import com.hyperfix.misoundx.ui.liquid.LiquidGlassButton
import com.hyperfix.misoundx.ui.liquid.LiquidGlassToggle
import com.hyperfix.misoundx.ui.liquid.LocalLiquidPalette

/**
 * 设置页：七个液态玻璃水滴开关 + 设备档位锁定。
 *
 * 开关读写仍走 Prefs，与 Hook 侧共享同一份偏好；
 * 设备锁定写 `device_lock_<id>`，Hook 侧经 provider 实时读取。
 */
@Composable
fun SettingsScreen(state: AppState) {
    val palette = LocalLiquidPalette.current
    val hookDiagText = when (state.hookDiag) {
        null -> stringResource(R.string.hook_diag_none)
        true -> stringResource(R.string.state_on)
        false -> stringResource(R.string.state_off)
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
        SectionHeader(stringResource(R.string.section_general))

        SectionCard {
            SwitchRow(
                title = stringResource(R.string.switch_master),
                summary = stringResource(R.string.switch_master_sub),
                checked = state.switchEnabled
            ) { state.updateSwitchEnabled(it) }
            HorizontalDivider(color = palette.divider)

            SwitchRow(
                title = stringResource(R.string.switch_auto),
                summary = stringResource(R.string.switch_auto_sub),
                checked = state.switchAuto
            ) { state.updateSwitchAuto(it) }
            HorizontalDivider(color = palette.divider)

            SwitchRow(
                title = stringResource(R.string.switch_spatial),
                summary = stringResource(R.string.switch_spatial_sub),
                checked = state.switchSpatial
            ) { state.updateSwitchSpatial(it) }
            HorizontalDivider(color = palette.divider)

            SwitchRow(
                title = stringResource(R.string.switch_spatial_restore),
                summary = stringResource(R.string.switch_spatial_restore_sub),
                checked = state.switchSpatialRestore
            ) { state.updateSwitchSpatialRestore(it) }
            HorizontalDivider(color = palette.divider)

            SwitchRow(
                title = stringResource(R.string.switch_diagnostic),
                summary = stringResource(R.string.switch_diagnostic_sub, hookDiagText),
                checked = state.switchDiagnostic
            ) { state.updateSwitchDiagnostic(it) }
            HorizontalDivider(color = palette.divider)

            SwitchRow(
                title = stringResource(R.string.switch_hz),
                summary = stringResource(R.string.switch_hz_sub),
                checked = state.switchHz
            ) { state.updateSwitchHz(it) }
            HorizontalDivider(color = palette.divider)

            SwitchRow(
                title = stringResource(R.string.switch_auto_wake),
                summary = stringResource(R.string.switch_auto_wake_sub),
                checked = state.switchAutoWake
            ) { state.updateSwitchAutoWake(it) }
        }

        SectionHeader(stringResource(R.string.section_device_lock))

        Text(
            text = stringResource(R.string.device_lock_hint),
            color = palette.textSecondary,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, bottom = 10.dp)
        )

        SectionCard {
            if (state.devices.isEmpty()) {
                Text(
                    text = stringResource(R.string.device_lock_empty),
                    color = palette.textSecondary,
                    fontSize = 14.sp
                )
            } else {
                state.devices.forEachIndexed { index, device ->
                    if (index > 0) {
                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = palette.divider)
                        Spacer(Modifier.height(14.dp))
                    }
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
    val palette = LocalLiquidPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 14.dp)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = summary,
                color = palette.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
        LiquidGlassToggle(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun DeviceLockRow(device: DeviceRow, state: AppState) {
    val palette = LocalLiquidPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = device.label,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (device.current) {
                Spacer(Modifier.width(8.dp))
                LiquidBadge(
                    text = stringResource(R.string.device_lock_current),
                    color = palette.success
                )
            }
            Spacer(Modifier.weight(1f))
            // 已锁定的设备才显示「解锁」：删除锁定键后该设备恢复自动规则
            if (device.locked.isNotEmpty()) {
                LiquidGlassButton(
                    onClick = { state.clearLock(device.id) },
                    height = 30.dp,
                    horizontalPadding = 12.dp,
                    tint = palette.danger
                ) {
                    Text(
                        text = stringResource(R.string.device_lock_clear),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
