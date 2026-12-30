// NOTE: CredentialsFields still uses the deprecated AutofillNode/AutofillType API on purpose.
// The replacement (semantics-based contentType) changes autofill behavior and needs on-device
// autofill testing before migrating — until then the DEPRECATION warnings in this file are known
// and intentionally not suppressed.

package com.inkleaf.app.ui.settings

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
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.EinkModal
import com.inkleaf.app.ui.components.EinkTextField
import com.inkleaf.app.ui.components.FieldCaption
import com.inkleaf.app.ui.components.HighlightText
import com.inkleaf.app.ui.components.SegmentOption
import com.inkleaf.app.ui.components.SegmentedChoiceRow
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.plugin.host.DiscoveredPlugin
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens

/**
 * The connection modals of the settings section "Connection" (add/edit server,
 * credential fields, server row). Extracted from [ConnectionSettingsContent] (SettingsContent.kt)
 * (R4: god-screen split), `internal` because used across files. Purely
 * behaviour-preserving move — the UI structure is unchanged.
 */

/**
 * Modal "Add server": Komga/OPDS form (segment selector) plus a "Plugin" segment
 * for discovered source plugins. In the plugin path, a tap on a plugin row calls
 * [onPluginSelected] — the modal closes in the parent before the TOFU→config dialog
 * appears (E-Ink invariant: max. 1 dialog at a time).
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
        // Plugin path: no saving via the EinkModal button — onPluginSelected takes over the
        // saving and closing. (The local folder is managed under "Downloads", not here.)
        confirmEnabled = kindInput != SourceKind.PLUGIN &&
            nameInput.isNotBlank() && urlInput.isNotBlank(),
    ) {
        // Source kind: Komga (REST), OPDS (feed) or plugin as a segment selector.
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
            // Plugin path: list of discovered source plugins; empty → hint.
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
            // Komga/OPDS path: normal form.

            // Server identity: name + URL belong together.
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

            // Login (all optional): username → password → API key, plainly stacked.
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
 * Modal "Edit connection" for **Komga/OPDS**. Plugin sources are instead edited
 * via [PluginConfigModal] through [ConnectionModal.EditPlugin] (prefilled plugin config form), because this
 * Komga/OPDS dialog never writes the plugin `extras` and would Komga-normalize the URL.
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

/** Username/password fields including the autofill wiring — as one block. */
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
 * One row of the server list: name + source kind + URL on the left, on the right two neutral icon actions
 * — gear (Edit) left of the trash can (Remove). Flat with 1.5px border
 * (E-Ink design language), no shadow. Action icons neutral (`onSurface`), no accent.
 *
 * [onEdit] `null` = not editable → no gear (e.g. a plugin source whose plugin is no longer
 * installed: without a schema there is no config form to edit).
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
