package com.inkleaf.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.Language
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.plugins.AddPluginSourceModals
import com.inkleaf.app.ui.plugins.PluginConfigModal
import com.inkleaf.plugin.host.DiscoveredPlugin
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.app.ui.components.FieldCaption
import com.inkleaf.app.ui.components.FolderPickerRow
import com.inkleaf.app.ui.components.HighlightText
import com.inkleaf.app.ui.components.PickerModal
import com.inkleaf.app.ui.components.PickerRow
import com.inkleaf.app.ui.components.SegmentOption
import com.inkleaf.app.ui.components.SegmentedChoiceRow
import com.inkleaf.app.ui.components.SettingsGroup
import com.inkleaf.app.ui.components.SettingsGroupIndent
import com.inkleaf.app.ui.components.SwitchRow
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.app.ui.theme.ThemeMode
import com.inkleaf.domain.model.DisplayMode
import com.inkleaf.domain.model.ScreenSaverMode
import com.inkleaf.domain.model.ExternalOpenBehavior
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig


/**
 * State of the connection modals. Exactly one modal at a time (E-Ink rule) →
 * a only nullable State controls the entire Flow:
 *
 * - [Add]  → Standard-Formular for Komga/OPDS
 * - [Edit] → Connection edit (Komga/OPDS)
 * - [EditPlugin] → Plugin-Source over her own Config-Form edit (preset), NOT the
 *   Komga/OPDS-Dialog: the writes only `baseUrl`/Komga-Auth + normalized the URL (`/api/v1/`)
 *   and fasst the Plugin-`extras` (of the Plugin his URL liest) never an.
 */
private sealed interface ConnectionModal {
    data object Add : ConnectionModal
    data class Edit(val config: ServerConfig) : ConnectionModal
    data class EditPlugin(val config: ServerConfig, val plugin: DiscoveredPlugin) : ConnectionModal
}

@Composable
fun ConnectionSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    // Local Folder (SourceKind.LOCAL) becomes under "Downloads" managed, not here  -  therefore
    // hide from the "Connected Server" list (UX: a local folder is not a server).
    val servers by viewModel.serverList.collectAsState()
    val displayedServers = servers.filter { it.kind != SourceKind.LOCAL }
    val sourcePlugins by viewModel.sourcePlugins.collectAsState()

    // Exact A Modal simultaneously: null = to (E-Ink-Invariant).
    var modal by remember { mutableStateOf<ConnectionModal?>(null) }
    // Plugin-Add-Flow: modal becomes on null set BEFORE pendingPlugin set becomes →
    // to no Point are AddConnectionModal and PluginTofuModal simultaneously visible.
    var pendingPlugin by remember { mutableStateOf<DiscoveredPlugin?>(null) }

    // Connected Server (several simultaneously, mixed)  -  "+" in Header opens the Modal,
    // each Row carries Gear (Edit) + Trash (Remove).
    SettingsGroup(
        s.connectedServers,
        query,
        trailing = {
            IconButton(onClick = { modal = ConnectionModal.Add }) {
                Icon(
                    AppIcons.Plus,
                    contentDescription = s.addServer,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        },
    ) {
        if (displayedServers.isEmpty()) {
            HighlightText(
                s.noServersHint, query, MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                displayedServers.forEach { cfg ->
                    // Plugin-Source over HER Config-Form edit (preset out the extras), not
                    // the Komga/OPDS-Dialog. Sind the Plugin not (more) installed, missing the Schema
                    // → no Edit possible (onEdit = null → no Gear, only Remove + new).
                    val pluginForRow =
                        if (cfg.kind == SourceKind.PLUGIN) {
                            sourcePlugins.firstOrNull { it.packageName == cfg.extras["__pkg"] }
                        } else {
                            null
                        }
                    val onEdit: (() -> Unit)? = when {
                        cfg.kind != SourceKind.PLUGIN -> ({ modal = ConnectionModal.Edit(cfg) })
                        pluginForRow != null -> ({ modal = ConnectionModal.EditPlugin(cfg, pluginForRow) })
                        else -> null
                    }
                    ServerRow(
                        config = cfg,
                        query = query,
                        editLabel = s.editServer,
                        removeLabel = s.removeServer,
                        onEdit = onEdit,
                        onRemove = { viewModel.removeServer(cfg.id) },
                    )
                }
            }
        }
    }

    when (val mode = modal) {
        is ConnectionModal.Add -> AddConnectionModal(
            onDismiss = { modal = null },
            onSave = { name, url, apiKey, username, password, kind, id ->
                viewModel.saveServer(name, url, apiKey, username, password, kind, id)
                modal = null
            },
            sourcePlugins = sourcePlugins,
            onPluginSelected = { plugin ->
                // AddConnectionModal close BEFORE pendingPlugin set becomes:
                // modal = null → no Overlap with PluginTofuModal.
                modal = null
                pendingPlugin = plugin
            },
        )
        is ConnectionModal.Edit -> EditConnectionModal(
            config = mode.config,
            onDismiss = { modal = null },
            onSave = { name, url, apiKey, username, password, kind, id ->
                viewModel.saveServer(name, url, apiKey, username, password, kind, id)
                modal = null
            },
        )
        is ConnectionModal.EditPlugin -> PluginConfigModal(
            plugin = mode.plugin,
            // Preset with the saved Plugin-Values (without the reserved __-Wiring-Keys).
            // Already trusted (Signature pinned) → no TOFU-Step; Upsert over the existing id.
            initialValues = mode.config.extras.filterKeys { !it.startsWith("__") },
            onDismiss = { modal = null },
            onSubmit = { values ->
                viewModel.addPluginSource(mode.plugin, values, mode.config.id)
                modal = null
            },
        )
        null -> Unit
    }

    // Plugin-TOFU→Config-Flow: runs only if modal == null, also never simultaneously
    // with AddConnectionModal or EditConnectionModal (E-Ink-Invariant: max. 1 Dialog).
    AddPluginSourceModals(
        trigger = pendingPlugin,
        onDismiss = { pendingPlugin = null },
        onAdd = { plugin, values ->
            viewModel.addPluginSource(plugin, values)
            pendingPlugin = null
        },
    )
}

@Composable
fun AppearanceSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    // Display-Mode (E-Ink ⟷ Smartphone) belongs to Representation  -  own Group quite top, over the
    // Appearance. Controls Motion/Accent (DisplayBehavior); orthogonal to Layout-Mode (Reader).
    val displayModeStr by viewModel.displayMode.collectAsState()
    val displayMode = runCatching { DisplayMode.valueOf(displayModeStr) }.getOrDefault(DisplayMode.EINK)
    val displayLabel: (DisplayMode) -> String = { dm ->
        when (dm) {
            DisplayMode.EINK -> s.displayEink
            DisplayMode.SMARTPHONE -> s.displaySmartphone
        }
    }
    val themeModeStr by viewModel.themeMode.collectAsState()
    val themeMode = runCatching { ThemeMode.valueOf(themeModeStr) }.getOrDefault(ThemeMode.SYSTEM)
    // External UI-Pack (L2): "Standard" + every installed data-only UI-Pack (analog Language-Picker).
    val activeUiPack by viewModel.activeUiPack.collectAsState()
    val uiPacks by viewModel.availableUiPacks.collectAsState()

    // UI-Pack: "Standard" + every installed data-only UI-Pack, as (key,label)-List for the Picker.
    val uiPackOptions = remember(uiPacks) {
        listOf("" to s.uiPackDefault) + uiPacks.map { it.packageName to it.displayName }
    }
    val uiPackLabel = uiPackOptions.firstOrNull { it.first == activeUiPack }?.second ?: s.uiPackDefault
    var showUiPackPicker by remember { mutableStateOf(false) }

    // Inline-Segment-Selectors instead vertical Selection-Listen (request 2026-06-17, Reader-Look):
    // Label links, Options as Buttons right. UI-Pack as Value+Picker-Modal (variable Length).
    Column(Modifier.padding(start = SettingsGroupIndent), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SegmentedChoiceRow(
            label = s.settingsDisplayMode,
            options = DisplayMode.entries.map { SegmentOption(it.name, displayLabel(it)) },
            selectedKey = displayMode.name,
            onSelect = { viewModel.setDisplayMode(it) },
            query = query,
        )
        SegmentedChoiceRow(
            label = s.settingsTheme,
            options = listOf(
                SegmentOption(ThemeMode.LIGHT.name, s.themeLight),
                SegmentOption(ThemeMode.DARK.name, s.themeDark),
                SegmentOption(ThemeMode.SYSTEM.name, s.themeSystem),
            ),
            selectedKey = themeMode.name,
            onSelect = { viewModel.setTheme(it) },
            query = query,
        )
        PickerRow(
            label = s.settingsUiPack,
            value = uiPackLabel,
            onClick = { showUiPackPicker = true },
            query = query,
        )

        // Screensaver: device standby image. E-Ink only (the Onyx SDK path); hidden otherwise.
        if (viewModel.hasScreenSaver) {
            ScreenSaverGroup(viewModel, query)
        }
    }

    if (showUiPackPicker) {
        PickerModal(
            title = s.settingsUiPack,
            options = uiPackOptions,
            selectedKey = activeUiPack,
            keyOf = { it.first },
            labelOf = { it.second },
            onSelect = { viewModel.setActiveUiPack(it) },
            onDismiss = { showUiPackPicker = false },
            closeLabel = s.close,
        )
    }
}

/**
 * Screensaver group: choose the device standby image  -  off, a user-picked custom image, or the
 * cover of the book currently being read (auto-refreshed each time a book opens). Picking an image
 * via SAF persists the URI (persistable read permission) and applies it at once.
 */
@Composable
private fun ScreenSaverGroup(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val modeStr by viewModel.screenSaverMode.collectAsState()
    val mode = runCatching { ScreenSaverMode.valueOf(modeStr) }.getOrDefault(ScreenSaverMode.OFF)
    val fillCrop by viewModel.screenSaverFillCrop.collectAsState()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.setScreenSaverCustomImage(uri)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SegmentedChoiceRow(
            label = s.settingsScreenSaver,
            options = listOf(
                SegmentOption(ScreenSaverMode.OFF.name, s.screenSaverOff),
                SegmentOption(ScreenSaverMode.CUSTOM.name, s.screenSaverCustomShort),
                SegmentOption(ScreenSaverMode.BOOK_COVER.name, s.screenSaverBookCoverShort),
            ),
            selectedKey = mode.name,
            onSelect = { viewModel.setScreenSaverMode(it) },
            query = query,
        )
        if (mode == ScreenSaverMode.CUSTOM) {
            EinkOutlinedButton(
                onClick = { picker.launch(arrayOf("image/*")) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(s.screenSaverPickImage) }
        }
        if (mode != ScreenSaverMode.OFF) {
            SwitchRow(
                label = s.screenSaverFillCrop,
                helper = s.screenSaverFillCropHelper,
                checked = fillCrop,
                onCheckedChange = { viewModel.setScreenSaverFillCrop(it) },
                query = query,
            )
        }
    }
}


/**
 * Converts a SAF-Tree-URI in a full qualified, readable Path
 * (e.g. `/storage/emulated/0/Download/LocalTest`). Best-effort: at unknown
 * Volume/Format falls it on the raw URI-String back.
 */
internal fun treeUriToDisplayPath(uriString: String): String = runCatching {
    val docId = DocumentsContract.getTreeDocumentId(Uri.parse(uriString))
    val parts = docId.split(":", limit = 2)
    val volume = parts[0]
    val relative = parts.getOrElse(1) { "" }
    val base = if (volume.equals("primary", ignoreCase = true)) "/storage/emulated/0" else "/storage/$volume"
    if (relative.isEmpty()) base else "$base/$relative"
}.getOrElse { uriString }

@Composable
fun DownloadsSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val downloadDir by viewModel.downloadDir.collectAsState()
    val localFolder by viewModel.localFolderUri.collectAsState()

    fun takeTreePermission(uri: Uri) = ctx.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    )
    fun folderName(uri: Uri): String =
        androidx.documentfile.provider.DocumentFile.fromTreeUri(ctx, uri)?.name ?: "Local"

    // A only Folder for Server-Downloads AND devices-local Works (intern: Download-Folder +
    // the LOCAL-Source, jointly set). The User maintains only this a Folder.
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            takeTreePermission(uri)
            viewModel.setBothFolders(folderName(uri), uri.toString())
        }
    }
    val externalOpenBehavior by viewModel.externalOpenBehavior.collectAsState()

    // Both are together set; falls on the each other back (Alt-State).
    val folderPath = (downloadDir ?: localFolder)?.let { treeUriToDisplayPath(it) } ?: s.defaultFolder
    val folderSet = downloadDir != null || localFolder != null

    Column(verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap)) {
        SettingsGroup(s.downloadFolder, query) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FolderPickerRow(
                    path = folderPath,
                    onClick = { folderPicker.launch(null) },
                    onReset = if (folderSet) ({ viewModel.clearBothFolders() }) else null,
                )
                FieldCaption(s.sameFolderForBothHelp)
            }
        }

        SettingsGroup(s.externalOpenSetting, query) {
            SegmentedChoiceRow(
                label = s.externalOpenSetting,
                options = listOf(
                    SegmentOption(ExternalOpenBehavior.ASK.name, s.externalOpenAsk),
                    SegmentOption(ExternalOpenBehavior.IMPORT.name, s.externalOpenImport),
                    SegmentOption(ExternalOpenBehavior.READ_ONLY.name, s.externalOpenReadOnly),
                ),
                selectedKey = externalOpenBehavior,
                onSelect = { viewModel.setExternalOpenBehavior(it) },
                query = query,
            )
        }
    }
}

@Composable
fun LanguageSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val languageStr by viewModel.language.collectAsState()
    val installed by viewModel.availableLanguages.collectAsState()
    SettingsGroup(s.settingsLanguage, query) {
        Language.entries.forEach { lang ->
            val label = when (lang) {
                Language.AUTO -> s.languageSystem
                Language.DE -> "Deutsch"
                Language.EN -> "English"
            }
            ChoiceRow(label, selected = lang.code == languageStr, query = query, dense = true) {
                viewModel.setLanguage(lang.code)
            }
        }
        // Built-in-Codes (auto/de/en) not double show, that a Plugin they shadows.
        installed.filterNot { it.code == Language.AUTO.code || it.code == Language.DE.code || it.code == Language.EN.code }.forEach { spec ->
            ChoiceRow(spec.name, selected = spec.code == languageStr, query = query, dense = true) {
                viewModel.setLanguage(spec.code)
            }
        }
    }
}
