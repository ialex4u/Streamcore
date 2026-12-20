package com.streamcore.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamcore.app.data.DefaultQuality
import com.streamcore.app.data.SeekStep
import com.streamcore.app.StreamCoreApp
import com.streamcore.app.engine.AuthType
import com.streamcore.app.ui.components.GlassCard
import com.streamcore.app.ui.components.NoticeCard
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.GlassSurfaceElevated
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary
import com.streamcore.app.ui.theme.parseHexColor

private data class SubtitleColorOption(val name: String, val hex: String)

private val SubtitleColors = listOf(
    SubtitleColorOption("White", "#FFFFFF"),
    SubtitleColorOption("Yellow", "#FFEB3B"),
    SubtitleColorOption("Cyan", "#00E5FF"),
    SubtitleColorOption("Green", "#69F0AE"),
    SubtitleColorOption("Orange", "#FFB74D"),
)

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val app = LocalContext.current.applicationContext as StreamCoreApp
    val authManager = app.authManager
    val session by authManager.session.collectAsState()
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri)
    }
    val notice = state.error ?: state.notice

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Playback, subtitles, storage, and backups.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        if (notice != null) {
            item {
                NoticeCard(
                    message = notice,
                    isError = state.error != null,
                    onDismiss = viewModel::clearNotice,
                )
            }
        }

        item {
            SettingsSection(title = "ACCOUNT") {
                val label = session?.identifier?.takeIf { it.isNotBlank() }
                    ?: if (session?.authType == AuthType.GUEST) "Guest User" else "Guest User"
                val display = if (session?.authType == AuthType.GUEST) "Guest User" else label
                Text(
                    text = display,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (session?.authType == AuthType.GUEST) "You are browsing as a guest." else "Signed in",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (session?.authType == AuthType.GUEST) {
                        Button(
                            onClick = { authManager.signOut() },
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(text = "Upgrade to Account")
                        }
                    }
                    OutlinedButton(
                        onClick = { authManager.signOut() },
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(text = "Sign Out")
                    }
                }
            }
        }

        item {
            SettingsSection(title = "PLAYBACK") {
                Text(
                    text = "Default quality",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DefaultQuality.entries.forEach { quality ->
                        FilterChip(
                            selected = state.settings.defaultQuality == quality,
                            onClick = { viewModel.setDefaultQuality(quality) },
                            label = { Text(text = quality.label) },
                            colors = settingsChipColors(),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Seek step",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeekStep.entries.forEach { step ->
                        FilterChip(
                            selected = state.settings.seekStep == step,
                            onClick = { viewModel.setSeekStep(step) },
                            label = { Text(text = step.label) },
                            colors = settingsChipColors(),
                        )
                    }
                }
            }
        }

        item {
            SettingsSection(title = "SUBTITLES") {
                Text(
                    text = "Font size: ${state.settings.subtitleFontSize.toInt()} sp",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Slider(
                    value = state.settings.subtitleFontSize,
                    onValueChange = viewModel::setSubtitleFontSize,
                    valueRange = 12f..32f,
                    steps = 19,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Subtitle color",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SubtitleColors.forEach { option ->
                        val selected = state.settings.subtitleColor.equals(option.hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(option.hex))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.22f),
                                    shape = CircleShape,
                                )
                                .clickable { viewModel.setSubtitleColor(option.hex) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "${option.name} selected",
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Subtitle preview",
                        color = parseHexColor(state.settings.subtitleColor),
                        fontSize = state.settings.subtitleFontSize.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        item {
            SettingsSection(title = "STORAGE") {
                Text(
                    text = "Script cache",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Installed add-on scripts are stored in the local database. Clear them to force a fresh download when online.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = viewModel::clearScriptCache,
                    enabled = !state.isWorking,
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Clear Script Cache")
                }
            }
        }

        item {
            SettingsSection(title = "BACKUP & RESTORE") {
                Text(
                    text = "Export watch history, bookmarks, and saved repository URLs as JSON. Import merges the backup into this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            exportLauncher.launch("streamcore-backup-${System.currentTimeMillis()}.json")
                        },
                        enabled = !state.isWorking,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(text = "Export Backup")
                    }
                    OutlinedButton(
                        onClick = {
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        enabled = !state.isWorking,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(text = "Import Backup")
                    }
                }
                if (state.isWorking) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = PrimaryAccent,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Working…",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = CyanHighlight,
        )
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            content = content,
        )
    }
}

@Composable
private fun settingsChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = GlassSurfaceElevated,
    labelColor = TextSecondary,
    selectedContainerColor = PrimaryAccent,
    selectedLabelColor = Color.White,
)
