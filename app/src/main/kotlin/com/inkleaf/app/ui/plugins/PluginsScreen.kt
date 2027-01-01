package com.inkleaf.app.ui.plugins

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.app.ui.components.EinkTextField
import com.inkleaf.app.ui.components.EinkToggle
import com.inkleaf.app.ui.components.LoadingIndicator
import com.inkleaf.app.ui.settings.PluginConfigForm
import com.inkleaf.app.ui.settings.rememberPluginFormState
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.data.plugin.repo.BrowserRow
import com.inkleaf.data.plugin.repo.InstallState
import com.inkleaf.data.plugin.repo.PluginKind
import com.inkleaf.data.plugin.repo.RepoSource
import com.inkleaf.plugin.ColorPresetSpec
import com.inkleaf.plugin.ConfigSchema
import com.inkleaf.plugin.host.DataPluginInfo
import com.inkleaf.plugin.host.DiscoveredDataPlugin
import com.inkleaf.plugin.host.DiscoveredPlugin
import com.inkleaf.plugin.host.DiscoveredPresetPlugin
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec

/**
 * Unified plugins screen (`HomeScreen` TAB_PLUGINS, content-only — TopBar is provided by HomeScreen).
 * Installed plugin APKs (sources + data-only color presets) on top, optional divider,
 * discovered repo entries below. Search/type filter state comes from the VM. Repo management modal is
 * controlled from outside (HomeScreen) via [showRepoManagement]/[onRepoManagementDismiss].
 * E-Ink: flat, 1.5px border, Lucide via AppIcons, no animation.
 */
@Composable
fun PluginsScreen(
    modifier: Modifier = Modifier,
    showRepoManagement: Boolean = false,
    onRepoManagementDismiss: () -> Unit = {},
    viewModel: PluginsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val visible by viewModel.visible.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val sources by viewModel.sources.collectAsState()
    val presets by viewModel.presetPlugins.collectAsState()
    val languageDataPlugins by viewModel.languageDataPlugins.collectAsState()
    val readerPresetDataPlugins by viewModel.readerPresetDataPlugins.collectAsState()
    val uiPackDataPlugins by viewModel.uiPackDataPlugins.collectAsState()
    val panelModelDataPlugins by viewModel.panelModelDataPlugins.collectAsState()
    val fontDataPlugins by viewModel.fontDataPlugins.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val repos by viewModel.repos.collectAsState()
    val error by viewModel.error.collectAsState()

    // Re-scan when the tab becomes visible (ON_RESUME) — detects new installs + prunes uninstalled ones.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.rescanLocal()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var tofuFor by remember { mutableStateOf<DiscoveredPlugin?>(null) }
    var presetDetailFor by remember { mutableStateOf<DiscoveredPresetPlugin?>(null) }
    var configTarget by remember { mutableStateOf<Pair<String, ConfigSchema>?>(null) }
    val scope = rememberCoroutineScope()

    fun uninstall(pkg: String) {
        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
    }

    // Fast lookup from InstalledEntry back to the DiscoveredPlugin (for ⚙ actions).
    fun sourceFor(pkg: String): DiscoveredPlugin? = sources.firstOrNull { it.packageName == pkg }
    fun presetFor(pkg: String): DiscoveredPresetPlugin? = presets.firstOrNull { it.packageName == pkg }
    fun languageFor(pkg: String): DiscoveredDataPlugin? = languageDataPlugins.firstOrNull { it.packageName == pkg }
    fun readerPresetFor(pkg: String): DiscoveredDataPlugin? = readerPresetDataPlugins.firstOrNull { it.packageName == pkg }
    fun uiPackFor(pkg: String): DiscoveredDataPlugin? = uiPackDataPlugins.firstOrNull { it.packageName == pkg }
    fun panelModelFor(pkg: String): DataPluginInfo? = panelModelDataPlugins.firstOrNull { it.packageName == pkg }
    fun fontFor(pkg: String): DiscoveredDataPlugin? = fontDataPlugins.firstOrNull { it.packageName == pkg }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (visible.installed.isEmpty() && visible.discovered.isEmpty() && !loading) {
            Text(
                s.pluginTabEmpty,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Installed (top) — with a section heading for clearer grouping.
        if (visible.installed.isNotEmpty()) {
            SectionHeading(s.pluginSectionInstalled)
        }
        visible.installed.forEach { item ->
            when (item.kind) {
                PluginKind.SOURCE -> sourceFor(item.packageName)?.let { src ->
                    PluginRow(
                        title = src.metadata.displayName,
                        typeLabel = s.pluginTabSourceLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = src.abiVersion,
                        configureLabel = s.pluginConfigure,
                        uninstallLabel = s.pluginUninstall,
                        onInfo = { viewModel.openInfoForInstalled(item) },
                        onConfigure = { tofuFor = src },
                        onUninstall = { uninstall(src.packageName) },
                    )
                }
                PluginKind.PRESET -> presetFor(item.packageName)?.let { p ->
                    PluginRow(
                        title = p.displayName,
                        typeLabel = s.pluginTabPresetLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = p.abiVersion,
                        configureLabel = s.pluginConfigure,
                        uninstallLabel = s.pluginUninstall,
                        onInfo = { viewModel.openInfoForInstalled(item) },
                        onConfigure = { presetDetailFor = p },
                        onUninstall = { uninstall(p.packageName) },
                    )
                }
                PluginKind.LANGUAGE -> languageFor(item.packageName)?.let { lang ->
                    DataPluginRow(
                        title = lang.displayName,
                        typeLabel = s.pluginTabLanguageLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = lang.abiVersion,
                        uninstallLabel = s.pluginUninstall,
                        onInfo = { viewModel.openInfoForInstalled(item) },
                        onUninstall = { uninstall(lang.packageName) },
                    )
                }
                PluginKind.READER_PRESET -> readerPresetFor(item.packageName)?.let { rp ->
                    DataPluginRow(
                        title = rp.displayName,
                        typeLabel = s.pluginTabReaderPresetLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = rp.abiVersion,
                        uninstallLabel = s.pluginUninstall,
                        onInfo = { viewModel.openInfoForInstalled(item) },
                        onUninstall = { uninstall(rp.packageName) },
                    )
                }
                PluginKind.UI_PACK -> uiPackFor(item.packageName)?.let { up ->
                    DataPluginRow(
                        title = up.displayName,
                        typeLabel = s.pluginTabUiPackLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = up.abiVersion,
                        uninstallLabel = s.pluginUninstall,
                        onInfo = { viewModel.openInfoForInstalled(item) },
                        onUninstall = { uninstall(up.packageName) },
                    )
                }
                PluginKind.PANEL_MODEL -> panelModelFor(item.packageName)?.let { model ->
                    val schema = remember(model.packageName) { viewModel.configSchemaFor(model.packageName) }
                    DataPluginRow(
                        title = model.displayName,
                        typeLabel = s.pluginTabPanelModelLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = model.abiVersion,
                        uninstallLabel = s.pluginUninstall,
                        onInfo = { viewModel.openInfoForInstalled(item) },
                        onUninstall = { uninstall(model.packageName) },
                        configureLabel = s.pluginConfigure,
                        onConfigure = if (schema != null && schema.fields.isNotEmpty()) {
                            { configTarget = model.packageName to schema }
                        } else null,
                    )
                }
                PluginKind.FONT -> fontFor(item.packageName)?.let { fp ->
                    DataPluginRow(
                        title = fp.displayName,
                        typeLabel = s.pluginTabFontLabel,
                        abiLabel = s.pluginAbiLabel,
                        abiVersion = fp.abiVersion,
                        uninstallLabel = s.pluginUninstall,
                        onInfo = { viewModel.openInfoForInstalled(item) },
                        onUninstall = { uninstall(fp.packageName) },
                    )
                }
            }
        }
        if (visible.showDivider) {
            SectionDivider()
        }
        if (loading) LoadingIndicator()
        // Discovered (bottom) — own section heading.
        if (visible.discovered.isNotEmpty()) {
            SectionHeading(s.pluginSectionAvailable)
        }
        visible.discovered.forEach { row ->
            RepoRow(row = row, onInfo = { viewModel.openInfo(row) }, onInstall = { viewModel.install(row) })
        }
    }

    val infoFor by viewModel.infoFor.collectAsState()
    val readmeState by viewModel.readmeState.collectAsState()
    infoFor?.let { row ->
        PluginInfoModal(row = row, readme = readmeState, onDismiss = { viewModel.closeInfo() })
    }

    if (showRepoManagement) {
        RepoManagementModal(
            repos = repos,
            onDismiss = onRepoManagementDismiss,
            onAdd = viewModel::addRepo,
            onRemove = viewModel::removeRepo,
            onToggleOfficial = viewModel::setOfficialEnabled,
            onPickApk = viewModel::installLocalApk,
        )
    }

    if (!showRepoManagement) {
        error?.let { code ->
            val msg = when (code) {
                "fingerprint" -> s.repoBrowserErrorFingerprint
                "download" -> s.repoBrowserErrorDownload
                "license_blocked" -> s.repoBrowserErrorLicenseBlocked
                else -> s.repoBrowserErrorInstall
            }
            AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.repoBrowserErrorTitle,
            button = DialogButtonSpec(s.close, onClick = { viewModel.dismissError() }),
            headerAction = {
                IconButton(onClick = { viewModel.dismissError() }) {
                    Icon(AppIcons.Close, contentDescription = s.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
                Text(msg, style = MaterialTheme.typography.bodyMedium)
            },
        ),
    )
        }
    }

    AddPluginSourceModals(
        trigger = tofuFor,
        onDismiss = { tofuFor = null },
        onAdd = { plugin, values -> viewModel.addPluginSource(plugin, values) },
    )
    presetDetailFor?.let { p ->
        AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.pluginPresetsTitle,
            button = DialogButtonSpec(s.close, onClick = { presetDetailFor = null }),
            headerAction = {
                IconButton(onClick = { presetDetailFor = null }) {
                    Icon(AppIcons.Close, contentDescription = s.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
            p.presets.forEach { spec ->
                PresetImportRow(
                    spec = spec,
                    imported = profiles.any { it.pluginPackage == p.packageName && it.name == spec.name },
                    importLabel = s.pluginPresetImport,
                    removeLabel = s.pluginPresetRemove,
                    importedLabel = s.pluginPresetImported,
                    onImport = { viewModel.importPreset(p.packageName, spec) },
                    onRemove = {
                        profiles.firstOrNull { it.pluginPackage == p.packageName && it.name == spec.name }
                            ?.let { viewModel.removeImportedProfile(it) }
                    },
                )
            }
        },
        ),
    )
    }

    configTarget?.let { (pkg, schema) ->
        val formState = rememberPluginFormState(schema)
        LaunchedEffect(pkg) {
            viewModel.savedConfig(pkg, schema).forEach { (k, v) -> formState.values[k] = v }
        }
        AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.pluginConfigure,
            dismissButton = DialogButtonSpec(s.cancel, onClick = { configTarget = null }),
            confirmButton = DialogButtonSpec(label = s.save, onClick = {
                scope.launch { viewModel.saveConfig(pkg, formState.snapshot()) }
                configTarget = null
            }),
            confirmEnabled = formState.isValid,
            content = {
            PluginConfigForm(formState)
        },
        ),
    )
    }
}

/** Section heading ("Installed"/"Available"): small, bold label row, muted. */
@Composable
private fun SectionHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/**
 * Divider between installed and discovered plugins: short, centered, bold bar with
 * generous spacing above/below — makes the section boundary clearer than a continuous hairline.
 */
@Composable
private fun SectionDivider() {
    // Less spacing at the bottom than at the top, because the following "Available" heading brings its own spacing.
    Box(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.55f)
                .height(EinkTokens.strongBorder)
                .clip(RoundedCornerShape(EinkTokens.strongBorder))
                .background(MaterialTheme.colorScheme.outline),
        )
    }
}

/** One plugin row: name + type label + ABI on the left, ℹ + ⚙ + 🗑 on the right. Flat, 1.5px border, no animation. */
@Composable
private fun PluginRow(
    title: String,
    typeLabel: String,
    abiLabel: String,
    abiVersion: Int,
    configureLabel: String,
    uninstallLabel: String,
    onInfo: () -> Unit,
    onConfigure: () -> Unit,
    onUninstall: () -> Unit,
) {
    val s = LocalStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                "$typeLabel · $abiLabel $abiVersion",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onConfigure) {
            Icon(AppIcons.Settings, contentDescription = configureLabel, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onInfo) {
            Icon(AppIcons.Info, contentDescription = s.pluginInfo, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onUninstall) {
            Icon(AppIcons.Delete, contentDescription = uninstallLabel, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * Plugin row for data-only plugins (language, reader preset, etc.): name + type label + ABI on the left,
 * ℹ + optional ⚙ + 🗑 on the right. The gear only appears when [onConfigure] is not null.
 * Flat, 1.5px border, no animation.
 */
@Composable
private fun DataPluginRow(
    title: String,
    typeLabel: String,
    abiLabel: String,
    abiVersion: Int,
    uninstallLabel: String,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    configureLabel: String? = null,
    onConfigure: (() -> Unit)? = null,
) {
    val s = LocalStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                "$typeLabel · $abiLabel $abiVersion",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onConfigure != null) {
            IconButton(onClick = onConfigure) {
                Icon(AppIcons.Settings, contentDescription = configureLabel ?: s.pluginConfigure, modifier = Modifier.size(22.dp))
            }
        }
        IconButton(onClick = onInfo) {
            Icon(AppIcons.Info, contentDescription = s.pluginInfo, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onUninstall) {
            Icon(AppIcons.Delete, contentDescription = uninstallLabel, modifier = Modifier.size(22.dp))
        }
    }
}

/** One preset in the detail modal: name on the left, import/remove action on the right. */
@Composable
private fun PresetImportRow(
    spec: ColorPresetSpec,
    imported: Boolean,
    importLabel: String,
    removeLabel: String,
    importedLabel: String,
    onImport: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(spec.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (imported) {
            Text(
                importedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
            IconButton(onClick = onRemove) {
                Icon(AppIcons.Delete, contentDescription = removeLabel, modifier = Modifier.size(20.dp))
            }
        } else {
            IconButton(onClick = onImport) {
                Icon(AppIcons.Download, contentDescription = importLabel, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * One browser row: name + type/version/ABI/repo subtitle on the left, install/update/status on the right.
 * Mirrors the flat 1.5px border style of [PluginRow]. No animation.
 */
@Composable
private fun RepoRow(row: BrowserRow, onInfo: () -> Unit, onInstall: () -> Unit) {
    val s = LocalStrings.current
    val typeLabel = when (row.item.kind) {
        PluginKind.SOURCE -> s.pluginTabSourceLabel
        PluginKind.PRESET -> s.pluginTabPresetLabel
        PluginKind.LANGUAGE -> s.pluginTabLanguageLabel
        PluginKind.READER_PRESET -> s.pluginTabReaderPresetLabel
        PluginKind.UI_PACK -> s.pluginTabUiPackLabel
        PluginKind.PANEL_MODEL -> s.pluginTabPanelModelLabel
        PluginKind.FONT -> s.pluginTabFontLabel
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.item.entry.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                "$typeLabel · v${row.item.entry.versionName} · ${s.pluginAbiLabel} ${row.item.entry.abiVersion} · ${row.item.repoName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onInfo) {
            Icon(AppIcons.Info, contentDescription = s.pluginInfo, modifier = Modifier.size(22.dp))
        }
        when {
            !row.compatible -> Text(
                s.repoBrowserIncompatible,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            row.state == InstallState.INSTALLED -> Text(
                s.pluginPresetImported,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            row.state == InstallState.UPDATE_AVAILABLE -> EinkOutlinedButton(onClick = onInstall) {
                Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(s.repoBrowserUpdate, modifier = Modifier.padding(start = 6.dp))
            }
            else -> IconButton(onClick = onInstall) {
                Icon(AppIcons.Download, contentDescription = s.repoBrowserInstall, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/**
 * Repo management as a close-only [EinkInfoDialog]: official repo on/off, list user repos
 * + remove them individually, add a new repo URL. Flat, no animation.
 */
@Composable
private fun RepoManagementModal(
    repos: List<RepoSource>,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (Long) -> Unit,
    onToggleOfficial: (Boolean) -> Unit,
    onPickApk: (Uri) -> Unit,
) {
    val s = LocalStrings.current
    var newUrl by remember { mutableStateOf("") }
    // SAF picker for a local plugin APK: a repo link and a file from a folder are the two ways to add
    // a plugin, so both live in this one menu. We accept the APK MIME plus octet-stream (some file
    // providers report .apk that way); the OS install dialog confirms the sideload.
    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onPickApk)
    }
    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.repoBrowserManage,
            button = DialogButtonSpec(s.close, onClick = onDismiss),
            headerAction = {
                IconButton(onClick = onDismiss) {
                    Icon(AppIcons.Close, contentDescription = s.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(s.repoBrowserOfficial, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            EinkToggle(
                checked = repos.any { it.official },
                onCheckedChange = onToggleOfficial,
            )
        }
        repos.filter { !it.official }.forEach { repo ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(repo.name.ifBlank { repo.url }, style = MaterialTheme.typography.bodyLarge)
                    if (repo.name.isNotBlank()) {
                        Text(
                            repo.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                repo.id?.let { id ->
                    IconButton(onClick = { onRemove(id) }) {
                        Icon(AppIcons.Delete, contentDescription = s.repoBrowserRemoveRepo, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        // Full row width, confirm as a right-arrow inside the field (no separate button anymore).
        EinkTextField(
            value = newUrl,
            onValueChange = { newUrl = it },
            label = s.repoBrowserRepoUrl,
            keyboardType = KeyboardType.Uri,
            confirmLabel = s.repoBrowserAddRepo,
            onConfirm = {
                if (newUrl.isNotBlank()) {
                    onAdd(newUrl.trim())
                    newUrl = ""
                }
            },
        )
        EinkOutlinedButton(
            onClick = {
                apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(s.pluginInstallLocalApk) }
    },
        ),
    )
}
