package com.hyperfix.misoundx.ui.compose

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R

/**
 * 关于页：版本 / 目标应用 / 接管方式 + 抓取日志 + 项目仓库。
 */
@Composable
fun AboutScreen(state: AppState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 28.dp)
    ) {
        SectionCard {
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
            title = stringResource(R.string.about_diag),
            summary = stringResource(R.string.about_diag_sub),
            action = stringResource(R.string.about_diag_action)
        ) { state.captureDiagnostics() }

        Spacer(Modifier.height(12.dp))

        ActionCard(
            title = stringResource(R.string.about_capture_log),
            summary = stringResource(R.string.about_capture_log_sub),
            action = stringResource(R.string.about_capture_action)
        ) { state.captureLog() }

        Spacer(Modifier.height(12.dp))

        ActionCard(
            title = stringResource(R.string.about_github),
            summary = stringResource(R.string.about_github_sub),
            action = stringResource(R.string.about_github_action)
        ) { state.openGitHub() }
    }
}

@Composable
private fun AboutRow(title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ActionCard(
    title: String,
    summary: String,
    action: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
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
            Text(
                text = action,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
