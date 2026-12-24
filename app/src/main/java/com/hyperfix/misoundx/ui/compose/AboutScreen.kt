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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.ui.liquid.LiquidBadge
import com.hyperfix.misoundx.ui.liquid.LiquidGlassActionCard
import com.hyperfix.misoundx.ui.liquid.LiquidIcons
import com.hyperfix.misoundx.ui.liquid.LocalLiquidPalette

/**
 * 关于页：液态玻璃品牌卡 + 版本 / 目标应用 / 接管方式 + 诊断导出 + 项目仓库。
 *
 * 诊断导出已包含完整运行日志，不再单独提供「抓取日志」入口（避免功能重叠）。
 */
@Composable
fun AboutScreen(state: AppState) {
    val palette = LocalLiquidPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 68.dp, bottom = 108.dp)
    ) {
        // 品牌 Hero 液态玻璃卡
        SectionCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(palette.accent, palette.accentSecondary)
                            )
                        )
                        .border(1.2.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LiquidIcons.SoundWave,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    color = palette.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                )
                Spacer(Modifier.height(6.dp))
                LiquidBadge(
                    text = stringResource(R.string.about_badge_liquid, Config.VERSION),
                    color = palette.accent
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = palette.divider)
            Spacer(Modifier.height(6.dp))

            AboutRow(
                title = stringResource(R.string.about_version),
                value = "v${Config.VERSION}"
            )
            AboutRow(
                title = stringResource(R.string.about_target),
                value = state.target.ifEmpty { "-" }
            )
            AboutRow(
                title = stringResource(R.string.about_engine),
                value = stringResource(R.string.about_engine_value)
            )
        }

        Spacer(Modifier.height(16.dp))

        ActionCard(
            icon = LiquidIcons.ExportDoc,
            iconTint = palette.accent,
            title = stringResource(R.string.about_diag),
            summary = stringResource(R.string.about_diag_sub),
            action = stringResource(R.string.about_diag_action)
        ) { state.captureDiagnostics() }

        Spacer(Modifier.height(12.dp))

        ActionCard(
            icon = LiquidIcons.ExternalLink,
            iconTint = palette.accentSecondary,
            title = stringResource(R.string.about_github),
            summary = stringResource(R.string.about_github_sub),
            action = stringResource(R.string.about_github_action)
        ) { state.openGitHub() }
    }
}

@Composable
private fun AboutRow(title: String, value: String) {
    val palette = LocalLiquidPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = palette.textSecondary,
            fontSize = 14.sp,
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

@Composable
private fun ActionCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    summary: String,
    action: String,
    onClick: () -> Unit
) {
    val palette = LocalLiquidPalette.current
    LiquidGlassActionCard(onClick = onClick) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(iconTint.copy(alpha = 0.16f))
                .border(0.6.dp, iconTint.copy(alpha = 0.34f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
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
        Spacer(Modifier.width(10.dp))
        LiquidBadge(text = action, color = iconTint)
    }
}
