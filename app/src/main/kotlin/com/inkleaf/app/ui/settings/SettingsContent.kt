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
import com.inkleaf.app.i18n.Strings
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
import com.inkleaf.domain.model.ScreenSaverOrientation
import com.inkleaf.domain.model.ExternalOpenBehavior
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig


/**
 * Zustand des Verbindungs-Modals. Genau ein Modal gleichzeitig (E-Ink-Regel) →
 * ein einziger nullbarer State steuert den gesamten Fluss:
 *
 * - [Add]  → Standard-Formular für Komga/OPDS
 * - [Edit] → Verbindung bearbeiten (Komga/OPDS)
 * - [EditPlugin] → Plugin-Quelle über ihr eigenes Config-Form bearbeiten (vorbelegt), NICHT den
 *   Komga/OPDS-Dialog: der schreibt nur `baseUrl`/Komga-Auth + normalisiert die URL (`/api/v1/`)
 *   und fasst die Plugin-`extras` (woraus das Plugin seine URL liest) nie an.
 */
private sealed interface ConnectionModal {
    data object Add : ConnectionModal
    data class Edit(val config: ServerConfig) : ConnectionModal
    data class EditPlugin(val config: ServerConfig, val plugin: DiscoveredPlugin) : ConnectionModal
}

@Composable
fun ConnectionSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    // Lokaler Ordner (SourceKind.LOCAL) wird unter „Downloads" verwaltet, nicht hier — daher
    // aus der „Verbundene Server"-Liste ausblenden (UX: ein lokaler Ordner ist kein Server).
    val servers by viewModel.serverList.collectAsState()
    val displayedServers = servers.filter { it.kind != SourceKind.LOCAL }
    val sourcePlugins by viewModel.sourcePlugins.collectAsState()

    // Genau EIN Modal gleichzeitig: null = zu (E-Ink-Invariante).
    var modal by remember { mutableStateOf<ConnectionModal?>(null) }
    // Plugin-Add-Flow: modal wird auf null gesetzt BEVOR pendingPlugin gesetzt wird →
    // zu keinem Zeitpunkt sind AddConnectionModal und PluginTofuModal gleichzeitig sichtbar.
    var pendingPlugin by remember { mutableStateOf<DiscoveredPlugin?>(null) }

    // Verbundene Server (mehrere gleichzeitig, gemischt) — „+" im Kopf öffnet das Modal,
    // jede Zeile trägt Zahnrad (Bearbeiten) + Papierkorb (Entfernen).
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
                    // Plugin-Quelle über IHR Config-Form bearbeiten (vorbelegt aus den extras), nicht
                    // den Komga/OPDS-Dialog. Ist das Plugin nicht (mehr) installiert, fehlt das Schema
                    // → kein Bearbeiten möglich (onEdit = null → kein Zahnrad, nur Entfernen + neu).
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
                // AddConnectionModal schließen BEVOR pendingPlugin gesetzt wird:
                // modal = null → keine Überschneidung mit PluginTofuModal.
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
            // Vorbelegt mit den gespeicherten Plugin-Werten (ohne die reservierten __-Wiring-Keys).
            // Schon getrusted (Signatur gepinnt) → kein TOFU-Schritt; Upsert über die bestehende id.
            initialValues = mode.config.extras.filterKeys { !it.startsWith("__") },
            onDismiss = { modal = null },
            onSubmit = { values ->
                viewModel.addPluginSource(mode.plugin, values, mode.config.id)
                modal = null
            },
        )
        null -> Unit
    }

    // Plugin-TOFU→Config-Flow: läuft erst wenn modal == null, also nie gleichzeitig
    // mit AddConnectionModal oder EditConnectionModal (E-Ink-Invariante: max. 1 Dialog).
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
    // Anzeige-Modus (E-Ink ⟷ Smartphone) gehört zur Darstellung — eigene Gruppe ganz oben, über dem
    // Erscheinungsbild. Steuert Bewegung/Akzentfarbe (DisplayBehavior); orthogonal zum Layout-Modus (Reader).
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
    // Externer UI-Pack (L2): „Standard" + jeder installierte data-only UI-Pack (analog Sprach-Picker).
    val activeUiPack by viewModel.activeUiPack.collectAsState()
    val uiPacks by viewModel.availableUiPacks.collectAsState()

    // UI-Pack: „Standard" + jeder installierte data-only UI-Pack, als (key,label)-Liste für den Picker.
    val uiPackOptions = remember(uiPacks) {
        listOf("" to s.uiPackDefault) + uiPacks.map { it.packageName to it.displayName }
    }
    val uiPackLabel = uiPackOptions.firstOrNull { it.first == activeUiPack }?.second ?: s.uiPackDefault
    var showUiPackPicker by remember { mutableStateOf(false) }

    // Inline-Segment-Selektoren statt vertikaler Auswahl-Listen (request 2026-06-17, Reader-Look):
    // Label links, Optionen als Buttons rechts. UI-Pack als Wert+Picker-Modal (variable Länge).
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

private fun screenSaverOrientationLabel(s: Strings, o: ScreenSaverOrientation): String = when (o) {
    ScreenSaverOrientation.DEVICE -> s.screenSaverOrientationDevice
    ScreenSaverOrientation.PORTRAIT -> s.screenSaverOrientationPortrait
    ScreenSaverOrientation.LANDSCAPE -> s.screenSaverOrientationLandscape
    ScreenSaverOrientation.AUTO -> s.screenSaverOrientationAuto
}

/**
 * Screensaver group: choose the device standby image — off, a user-picked custom image, or the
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
            val orientationStr by viewModel.screenSaverOrientation.collectAsState()
            val orientation = runCatching { ScreenSaverOrientation.valueOf(orientationStr) }
                .getOrDefault(ScreenSaverOrientation.DEFAULT)
            SegmentedChoiceRow(
                label = s.screenSaverOrientation,
                options = ScreenSaverOrientation.entries.map { SegmentOption(it.name, screenSaverOrientationLabel(s, it)) },
                selectedKey = orientation.name,
                onSelect = { viewModel.setScreenSaverOrientation(it) },
                query = query,
            )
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
 * Wandelt einen SAF-Tree-URI in einen voll qualifizierten, lesbaren Pfad
 * (z. B. `/storage/emulated/0/Download/LocalTest`). Best-effort: bei unbekanntem
 * Volume/Format fällt es auf den rohen URI-String zurück.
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

    // Ein einziger Ordner für Server-Downloads UND geräte-lokale Werke (intern: Download-Ordner +
    // die LOCAL-Quelle, gemeinsam gesetzt). Der Nutzer pflegt nur diesen einen Ordner.
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            takeTreePermission(uri)
            viewModel.setBothFolders(folderName(uri), uri.toString())
        }
    }
    val externalOpenBehavior by viewModel.externalOpenBehavior.collectAsState()

    // Beide werden zusammen gesetzt; fällt auf den jeweils anderen zurück (Alt-Zustand).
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
        // Built-in-Codes (auto/de/en) nicht doppelt zeigen, falls ein Plugin sie shadowt.
        installed.filterNot { it.code == Language.AUTO.code || it.code == Language.DE.code || it.code == Language.EN.code }.forEach { spec ->
            ChoiceRow(spec.name, selected = spec.code == languageStr, query = query, dense = true) {
                viewModel.setLanguage(spec.code)
            }
        }
    }
}
