package com.komgareader.app.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.ChoiceRow
import com.komgareader.app.ui.components.EinkModal
import com.komgareader.app.ui.components.EinkTextField
import com.komgareader.app.ui.components.FieldCaption
import com.komgareader.app.ui.components.HighlightText
import com.komgareader.app.ui.components.SegmentOption
import com.komgareader.app.ui.components.SegmentedChoiceRow
import com.komgareader.domain.model.SourceKind
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.plugin.host.DiscoveredPlugin
import com.komgareader.ui.icons.AppIcons
import com.komgareader.ui.theme.EinkTokens

/**
 * Die Verbindungs-Modals des Einstellungs-Bereichs „Verbindung" (Server hinzufügen/bearbeiten,
 * Credentials-Felder, Server-Zeile). Aus [ConnectionSettingsContent] (SettingsContent.kt) heraus
 * extrahiert (R4: God-Screen-Split), `internal` weil dateiübergreifend genutzt. Reines
 * Verhaltens-erhaltendes Verschieben — die UI-Struktur ist unverändert.
 */

/**
 * Modal „Server hinzufügen": Komga/OPDS-Formular (Segment-Selektor) plus „Plugin"-Segment
 * für entdeckte Quellen-Plugins. Im Plugin-Pfad ruft ein Tap auf eine Plugin-Zeile
 * [onPluginSelected] — das Modal schließt sich im Elternteil, bevor der TOFU→Config-Dialog
 * erscheint (E-Ink-Invariante: max. 1 Dialog gleichzeitig).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun AddConnectionModal(
    onDismiss: () -> Unit,
    onSave: (
        name: String, url: String, apiKey: String,
        username: String, password: String, kind: SourceKind, id: Long,
    ) -> Unit,
    sourcePlugins: List<DiscoveredPlugin>,
    onPluginSelected: (DiscoveredPlugin) -> Unit,
) {
    val s = LocalStrings.current

    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var kindInput by remember { mutableStateOf(SourceKind.KOMGA) }

    EinkModal(
        title = s.addServer,
        onDismiss = onDismiss,
        confirmLabel = s.save,
        onConfirm = {
            onSave(nameInput, urlInput, apiKeyInput, usernameInput, passwordInput, kindInput, 0L)
        },
        dismissLabel = s.cancel,
        // Plugin-Pfad: kein Speichern über EinkModal-Button — onPluginSelected übernimmt das
        // Speichern und Schließen. (Lokaler Ordner wird unter „Downloads" verwaltet, nicht hier.)
        confirmEnabled = kindInput != SourceKind.PLUGIN &&
            nameInput.isNotBlank() && urlInput.isNotBlank(),
    ) {
        // Quellenart: Komga (REST), OPDS (Feed) oder Plugin als Segment-Selektor.
        SegmentedChoiceRow(
            label = s.serverSectionKind,
            options = listOf(
                SegmentOption(SourceKind.KOMGA.name, "Komga"),
                SegmentOption(SourceKind.OPDS.name, "OPDS"),
                SegmentOption(SourceKind.PLUGIN.name, s.serverKindPlugin),
            ),
            selectedKey = kindInput.name,
            onSelect = { kindInput = SourceKind.valueOf(it) },
        )

        if (kindInput == SourceKind.PLUGIN) {
            // Plugin-Pfad: Liste entdeckter Quellen-Plugins; leer → Hinweis.
            if (sourcePlugins.isEmpty()) {
                Text(
                    s.addServerNoSourcePlugins,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FieldCaption(s.addServerSelectPlugin)
                    sourcePlugins.forEach { plugin ->
                        ChoiceRow(
                            label = plugin.metadata.displayName,
                            selected = false,
                            query = "",
                            dense = true,
                            onSelect = { onPluginSelected(plugin) },
                        )
                    }
                }
            }
        } else {
            // Komga/OPDS-Pfad: normales Formular.

            // Server-Identität: Name + URL gehören zusammen.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldCaption(s.serverSectionServer)
                EinkTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = s.serverDisplayName,
                )
                EinkTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = s.serverUrl,
                    placeholder = s.serverUrlHint,
                    supportingText = s.serverUrlHelper,
                    keyboardType = KeyboardType.Uri,
                )
            }

            // Anmeldung (alle optional): Benutzer → Passwort → API-Schlüssel, schlicht gestapelt.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldCaption(s.serverSectionAuth)
                CredentialsFields(
                    username = usernameInput,
                    password = passwordInput,
                    onUsername = { usernameInput = it },
                    onPassword = { passwordInput = it },
                    usernameLabel = s.serverUsername,
                    passwordLabel = s.serverPassword,
                )
                EinkTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = s.serverApiKeyOptional,
                    isPassword = true,
                )
            }
        }
    }
}

/**
 * Modal „Verbindung bearbeiten" für **Komga/OPDS**. Plugin-Quellen bearbeitet stattdessen
 * [PluginConfigModal] über [ConnectionModal.EditPlugin] (vorbelegtes Plugin-Config-Form), da dieser
 * Komga/OPDS-Dialog die Plugin-`extras` nie schreibt und die URL Komga-normalisieren würde.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun EditConnectionModal(
    config: ServerConfig,
    onDismiss: () -> Unit,
    onSave: (
        name: String, url: String, apiKey: String,
        username: String, password: String, kind: SourceKind, id: Long,
    ) -> Unit,
) {
    val s = LocalStrings.current
    val id = config.id

    var nameInput by remember { mutableStateOf(config.name) }
    var urlInput by remember { mutableStateOf(config.baseUrl) }
    var apiKeyInput by remember { mutableStateOf(config.apiKey.orEmpty()) }
    var usernameInput by remember { mutableStateOf(config.username.orEmpty()) }
    var passwordInput by remember { mutableStateOf(config.password.orEmpty()) }
    var kindInput by remember { mutableStateOf(config.kind) }

    EinkModal(
        title = s.editServer,
        onDismiss = onDismiss,
        confirmLabel = s.save,
        onConfirm = {
            onSave(nameInput, urlInput, apiKeyInput, usernameInput, passwordInput, kindInput, id)
        },
        dismissLabel = s.cancel,
        confirmEnabled = nameInput.isNotBlank() && urlInput.isNotBlank(),
    ) {
        SegmentedChoiceRow(
            label = s.serverSectionKind,
            options = listOf(
                SegmentOption(SourceKind.KOMGA.name, "Komga"),
                SegmentOption(SourceKind.OPDS.name, "OPDS"),
            ),
            selectedKey = kindInput.name,
            onSelect = { kindInput = SourceKind.valueOf(it) },
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldCaption(s.serverSectionServer)
            EinkTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                label = s.serverDisplayName,
            )
            EinkTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = s.serverUrl,
                placeholder = s.serverUrlHint,
                supportingText = s.serverUrlHelper,
                keyboardType = KeyboardType.Uri,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldCaption(s.serverSectionAuth)
            CredentialsFields(
                username = usernameInput,
                password = passwordInput,
                onUsername = { usernameInput = it },
                onPassword = { passwordInput = it },
                usernameLabel = s.serverUsername,
                passwordLabel = s.serverPassword,
            )
            EinkTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = s.serverApiKeyOptional,
                isPassword = true,
            )
        }
    }
}

/** Benutzername-/Passwort-Felder samt Autofill-Verdrahtung — als ein Block. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CredentialsFields(
    username: String,
    password: String,
    onUsername: (String) -> Unit,
    onPassword: (String) -> Unit,
    usernameLabel: String,
    passwordLabel: String,
) {
    val autofill = LocalAutofill.current
    val autofillTree = LocalAutofillTree.current

    val usernameNode = remember(onUsername) {
        AutofillNode(autofillTypes = listOf(AutofillType.Username), onFill = onUsername)
    }
    autofillTree += usernameNode
    EinkTextField(
        value = username,
        onValueChange = onUsername,
        label = usernameLabel,
        modifier = Modifier
            .onGloballyPositioned { usernameNode.boundingBox = it.boundsInWindow() }
            .onFocusChanged { focus ->
                autofill?.run {
                    if (focus.isFocused) requestAutofillForNode(usernameNode)
                    else cancelAutofillForNode(usernameNode)
                }
            },
    )

    val passwordNode = remember(onPassword) {
        AutofillNode(autofillTypes = listOf(AutofillType.Password), onFill = onPassword)
    }
    autofillTree += passwordNode
    EinkTextField(
        value = password,
        onValueChange = onPassword,
        label = passwordLabel,
        modifier = Modifier
            .onGloballyPositioned { passwordNode.boundingBox = it.boundsInWindow() }
            .onFocusChanged { focus ->
                autofill?.run {
                    if (focus.isFocused) requestAutofillForNode(passwordNode)
                    else cancelAutofillForNode(passwordNode)
                }
            },
        isPassword = true,
    )
}

/**
 * Eine Zeile der Server-Liste: Name + Quellenart + URL links, rechts zwei neutrale Icon-Aktionen
 * — Zahnrad (Bearbeiten) links vom Papierkorb (Entfernen). Flach mit 1.5px-Border
 * (E-Ink-Designsprache), kein Schatten. Aktions-Icons neutral (`onSurface`), kein Akzent.
 *
 * [onEdit] `null` = nicht bearbeitbar → kein Zahnrad (z.B. Plugin-Quelle, deren Plugin nicht mehr
 * installiert ist: ohne Schema gibt es kein Config-Form zum Bearbeiten).
 */
@Composable
internal fun ServerRow(
    config: ServerConfig,
    query: String,
    editLabel: String,
    removeLabel: String,
    onEdit: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val kindLabel = when (config.kind) {
            SourceKind.KOMGA -> "Komga"
            SourceKind.OPDS -> "OPDS"
            else -> config.kind.name
        }
        Column(Modifier.weight(1f)) {
            HighlightText("${config.name}  ·  $kindLabel", query, MaterialTheme.typography.bodyLarge)
            HighlightText(config.baseUrl, query, MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(8.dp))
        if (onEdit != null) {
            IconButton(onClick = onEdit) {
                Icon(
                    AppIcons.Settings,
                    contentDescription = editLabel,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(
                AppIcons.Delete,
                contentDescription = removeLabel,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
