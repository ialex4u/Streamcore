package com.streamcore.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamcore.app.data.InstalledAddonEntity
import com.streamcore.app.data.RepoEntity
import com.streamcore.app.engine.AddonManifest
import com.streamcore.app.engine.RepositoryManager
import com.streamcore.app.engine.SecurityVault
import com.streamcore.app.engine.identityKey
import com.streamcore.app.engine.isStremio
import com.streamcore.app.engine.nativeOnlyLabel
import com.streamcore.app.engine.versionLabel
import com.streamcore.app.ui.components.EmptyState
import com.streamcore.app.ui.components.GlassCard
import com.streamcore.app.ui.components.LoadingCard
import com.streamcore.app.ui.components.NoticeCard
import com.streamcore.app.ui.components.PosterImage
import com.streamcore.app.ui.components.SectionTitle
import com.streamcore.app.ui.components.TagPill
import com.streamcore.app.ui.components.typeLabel
import com.streamcore.app.ui.theme.CyanHighlight
import com.streamcore.app.ui.theme.ErrorRed
import com.streamcore.app.ui.theme.GlassSurface
import com.streamcore.app.ui.theme.GlassSurfaceElevated
import com.streamcore.app.ui.theme.OledBackground
import com.streamcore.app.ui.theme.OutlineColor
import com.streamcore.app.ui.theme.PrimaryAccent
import com.streamcore.app.ui.theme.SuccessGreen
import com.streamcore.app.ui.theme.TextPrimary
import com.streamcore.app.ui.theme.TextSecondary

@Composable
fun ExtensionsScreen(
    viewModel: ExtensionsViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val normalizedFilter = state.catalogFilter.trim().lowercase()
    val filteredCatalog = remember(state.catalog, normalizedFilter) {
        if (normalizedFilter.isEmpty()) {
            state.catalog
        } else {
            state.catalog.filter { addon ->
                addon.name.lowercase().contains(normalizedFilter) ||
                    addon.internalName.lowercase().contains(normalizedFilter) ||
                    addon.description.lowercase().contains(normalizedFilter) ||
                    addon.authors.any { it.lowercase().contains(normalizedFilter) } ||
                    addon.tvTypes.any { typeLabel(it).lowercase().contains(normalizedFilter) }
            }
        }
    }
    val notice = state.error ?: state.message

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
                    text = "Extensions",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Add repositories and install community add-ons.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        item {
            AddRepositoryCard(
                value = state.repoUrlInput,
                onValueChange = viewModel::setRepoUrlInput,
                onAdd = viewModel::addRepository,
                isRefreshing = state.isRefreshing,
            )
        }

        item {
            StremioAddonsCard(
                value = state.stremioUrlInput,
                onValueChange = viewModel::setStremioUrlInput,
                onAdd = viewModel::addCustomStremio,
                onPreset = viewModel::addStremioPreset,
                isRefreshing = state.isRefreshing,
            )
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
            SectionTitle(
                title = "Saved Repositories",
                actionLabel = if (state.repositories.isNotEmpty()) "Refresh All" else null,
                onAction = if (state.repositories.isNotEmpty()) {
                    { viewModel.refreshCatalog() }
                } else {
                    null
                },
            )
        }

        if (state.repositories.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No repositories yet. Paste a raw repo.json URL above to start.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        } else {
            items(
                items = state.repositories,
                key = { it.url },
            ) { repository ->
                RepositoryCard(
                    repository = repository,
                    isRefreshing = state.isRefreshing,
                    onRefresh = viewModel::refreshCatalog,
                    onDelete = { viewModel.deleteRepository(repository.url) },
                )
            }
        }

        item {
            SectionTitle(
                title = "Community Add-Ons",
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        item {
            OutlinedTextField(
                value = state.catalogFilter,
                onValueChange = viewModel::setCatalogFilter,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(text = "Filter by name, author, or type…") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (state.catalogFilter.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setCatalogFilter("") }) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Clear filter")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = extensionsFieldColors(),
            )
        }

        if (state.isRefreshing && state.catalog.isEmpty()) {
            item {
                LoadingCard(text = "Loading add-on catalog…")
            }
        }

        if (filteredCatalog.isEmpty()) {
            item {
                EmptyState(
                    title = if (state.catalog.isEmpty()) "No add-ons loaded" else "No matches",
                    message = if (state.catalog.isEmpty()) {
                        "Add a repository above. If you already added one, tap Refresh All."
                    } else {
                        "Change the filter text to see more add-ons."
                    },
                )
            }
        } else {
            items(
                items = filteredCatalog,
                key = { it.identityKey.ifBlank { it.scriptUrl } },
            ) { addon ->
                val installed = state.installedAddons.firstOrNull { entity ->
                    entity.id.equals(addon.id, ignoreCase = true) ||
                        entity.id.equals(addon.identityKey, ignoreCase = true) ||
                        (entity.scriptUrl.isNotBlank() && entity.scriptUrl == addon.scriptUrl)
                }
                CatalogAddonCard(
                    addon = addon,
                    installed = installed,
                    isBusy = addon.identityKey in state.busyAddonIds,
                    onInstall = { viewModel.installAddon(addon) },
                    onUpdate = { viewModel.updateAddon(addon) },
                    onToggleEnabled = { entity, enabled ->
                        viewModel.setAddonEnabled(entity.id, enabled)
                    },
                    onUninstall = { entity -> viewModel.uninstallAddon(entity.id) },
                )
            }
        }
    }
}

@Composable
private fun AddRepositoryCard(
    value: String,
    onValueChange: (String) -> Unit,
    onAdd: () -> Unit,
    isRefreshing: Boolean,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = "Add Repository",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Paste a repo.json URL, a Stremio manifest.json URL, or a shortcode: " +
                RepositoryManager.REPOSITORY_SHORTCODES.keys.joinToString(", ") + ".",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                val sample = remember { SecurityVault.repositoryShortcodeNames().firstOrNull().orEmpty() }
                Text(text = "$sample or https://example.com/repo.json")
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = extensionsFieldColors(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onAdd,
            enabled = !isRefreshing && value.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
                Spacer(modifier = Modifier.width(8.dp))
            } else {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(text = if (isRefreshing) "Working…" else "Add Repository")
        }
    }
}

@Composable
private fun StremioAddonsCard(
    value: String,
    onValueChange: (String) -> Unit,
    onAdd: () -> Unit,
    onPreset: (String) -> Unit,
    isRefreshing: Boolean,
) {
    val presets = remember { SecurityVault.stremioPresets() }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = "Stremio Add-Ons",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Add MediaFusion, Torrentio, or any Stremio add-on with its manifest.json URL. " +
                "Tap a preset to add it in one step.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { (name, url) ->
                OutlinedButton(
                    onClick = { onPreset(url) },
                    enabled = !isRefreshing,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(text = name)
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(text = "https://…/manifest.json") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = extensionsFieldColors(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onAdd,
            enabled = !isRefreshing && value.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            Text(text = "Add Stremio Add-On")
        }
    }
}

@Composable
private fun RepositoryCard(
    repository: RepoEntity,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = repository.name.ifBlank { repository.url },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (repository.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = repository.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = repository.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanHighlight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete repository",
                    tint = TextSecondary,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onRefresh,
                enabled = !isRefreshing,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Refresh")
            }
        }
    }
}

@Composable
private fun CatalogAddonCard(
    addon: AddonManifest,
    installed: InstalledAddonEntity?,
    isBusy: Boolean,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    onToggleEnabled: (InstalledAddonEntity, Boolean) -> Unit,
    onUninstall: (InstalledAddonEntity) -> Unit,
) {
    val nativeLabel = addon.nativeOnlyLabel
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            PosterImage(
                url = addon.iconUrl,
                contentDescription = addon.name,
                modifier = Modifier.size(56.dp),
                cornerRadius = 14.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = addon.name.ifBlank { addon.internalName.ifBlank { "Unnamed add-on" } },
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    TagPill(text = "v${addon.versionLabel}", color = TextSecondary)
                }
                if (addon.authors.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = addon.authors.joinToString(", "),
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanHighlight,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (addon.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = addon.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (nativeLabel != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = nativeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = ErrorRed,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (addon.isStremio) {
                        TagPill(text = "Stremio Add-On", color = CyanHighlight)
                    }
                    addon.tvTypes.take(4).forEach { type ->
                        TagPill(text = typeLabel(type))
                    }
                    if (addon.language.isNotBlank()) {
                        TagPill(text = addon.language.uppercase(), color = TextSecondary)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (installed != null) {
            Text(
                text = "Installed  •  v${installed.version}  •  ${if (installed.isEnabled) "Enabled" else "Disabled"}",
                style = MaterialTheme.typography.labelSmall,
                color = if (installed.isEnabled) SuccessGreen else TextSecondary,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (installed == null) {
                if (nativeLabel != null) {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(text = "Not installable")
                    }
                } else {
                    Button(
                        onClick = onInstall,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(text = "Install")
                    }
                }
            } else {
                if (addon.version > installed.version) {
                    Button(
                        onClick = onUpdate,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Update to v${addon.version}")
                    }
                }
                OutlinedButton(
                    onClick = { onToggleEnabled(installed, !installed.isEnabled) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(text = if (installed.isEnabled) "Disable" else "Enable")
                }
                OutlinedButton(
                    onClick = { onUninstall(installed) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Uninstall")
                }
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = PrimaryAccent,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun extensionsFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = PrimaryAccent,
    unfocusedBorderColor = OutlineColor,
    focusedContainerColor = GlassSurface,
    unfocusedContainerColor = GlassSurface,
    cursorColor = CyanHighlight,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedPlaceholderColor = TextSecondary,
    unfocusedPlaceholderColor = TextSecondary,
    focusedLeadingIconColor = TextSecondary,
    unfocusedLeadingIconColor = TextSecondary,
    focusedTrailingIconColor = TextSecondary,
    unfocusedTrailingIconColor = TextSecondary,
)
