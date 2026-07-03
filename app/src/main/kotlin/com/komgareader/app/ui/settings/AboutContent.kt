package com.komgareader.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.komgareader.app.BuildConfig
import com.komgareader.app.data.AppUpdateState
import com.komgareader.app.data.UpdateInstall
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.AnimatedAppIcon
import com.komgareader.app.ui.components.EinkOutlinedButton
import com.komgareader.app.ui.components.HighlightText
import com.komgareader.app.ui.components.IconAnimation
import com.komgareader.app.ui.components.SettingsGroup
import com.komgareader.data.update.ReleaseInfo
import com.komgareader.ui.icons.AppIcons
import com.komgareader.ui.theme.LocalDesignTokens

/**
 * Der „Über"-Abschnitt der Einstellungen (App-Info, Lizenz, Quellcode-Link, Update-Bereich). Aus
 * [SettingsContent.kt] (`ConnectionSettingsContent`/…) heraus extrahiert (R4: God-Screen-Split);
 * reines verhaltens-erhaltendes Verschieben — die UI-Struktur ist unverändert. Die Helfer bleiben
 * `private` (dieselbe Datei).
 */
@Composable
fun AboutContent(query: String, viewModel: AppUpdateViewModel = hiltViewModel()) {
    val s = LocalStrings.current
    val updateState by viewModel.state.collectAsState()
    val installing by viewModel.installing.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val installResult by viewModel.result.collectAsState()
    SettingsGroup(s.appName, query) {
        HighlightText(
            s.aboutDevice, query, MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        AboutRow(s.versionLabel, BuildConfig.VERSION_NAME, query)
        AboutRow(s.aboutLicense, "AGPL-3.0-or-later", query)
        // Source code: a real, clickable link to the repo (display without scheme, target with https).
        AboutLinkRow(s.aboutSourceCode, s.aboutSourceCodeUrl, query)
        Spacer(Modifier.height(16.dp))
        UpdateSection(
            state = updateState,
            installing = installing,
            progress = progress,
            result = installResult,
            query = query,
            onCheck = { viewModel.check() },
            onInstall = { viewModel.install(it) },
        )
    }
}

/** Label on the left · clickable, underlined link on the right (opens `https://<value>` in the browser). */
@Composable
private fun AboutLinkRow(label: String, displayUrl: String, query: String) {
    val uriHandler = LocalUriHandler.current
    val accent = LocalDesignTokens.current.accent
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        HighlightText(
            displayUrl, query,
            MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.Underline),
            color = accent,
            modifier = Modifier.clickable { uriHandler.openUri("https://$displayUrl") },
        )
    }
}

/**
 * Update area: "Check for updates" button + status. When an update is available, instead shows
 * "Install update" (downloads the release APK + starts the OS installer).
 */
@Composable
private fun UpdateSection(
    state: AppUpdateState,
    installing: Boolean,
    progress: Float?,
    result: UpdateInstall?,
    query: String,
    onCheck: () -> Unit,
    onInstall: (ReleaseInfo) -> Unit,
) {
    val s = LocalStrings.current
    // Buttons + status centered horizontally. When an update is available, ONLY the install button
    // (no extra "check" button — would be doubled); otherwise the "check" button + status.
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state is AppUpdateState.Available) {
            HighlightText(
                s.aboutUpdateAvailable(state.release.tag), query,
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(8.dp))
            // While downloading show "Lädt… NN %" (the APK is large — without the percent it looks frozen).
            val pct = progress?.let { " ${(it * 100).toInt()} %" }.orEmpty()
            if (installing) {
                // During download render a full-contrast progress row, NOT a disabled button — the
                // dimmed disabled content (alpha 0.38) is barely legible on E-Ink. The bobbing
                // icon keeps signalling that work is in flight.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedAppIcon(
                        imageVector = AppIcons.Download,
                        animation = IconAnimation.BobVertical,
                        running = true,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        s.aboutDownloading + pct,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                EinkOutlinedButton(onClick = { onInstall(state.release) }) {
                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.aboutInstallUpdate, fontWeight = FontWeight.Bold)
                }
            }
            // Surface the outcome so a failure / missing permission is never silent.
            if (!installing) {
                when (result) {
                    UpdateInstall.STARTED -> { Spacer(Modifier.height(8.dp)); UpdateStatusLine(s.aboutUpdateStarted, query) }
                    UpdateInstall.NO_APK -> { Spacer(Modifier.height(8.dp)); UpdateStatusLine(s.aboutUpdateNoApk, query) }
                    UpdateInstall.FAILED -> { Spacer(Modifier.height(8.dp)); UpdateStatusLine(s.aboutUpdateFailed, query) }
                    UpdateInstall.NEEDS_PERMISSION -> { Spacer(Modifier.height(8.dp)); UpdateStatusLine(s.aboutUpdateNeedsPermission, query) }
                    null -> Unit
                }
                // Multiple versions behind: one download still updates across all of them (Android
                // applies the version jump, Room migrations run cumulatively). Inform + show the
                // combined changelog of the skipped versions as text under the button — no modal.
                if (state.pendingCount > 1) {
                    Spacer(Modifier.height(8.dp))
                    UpdateStatusLine(s.aboutUpdateMultiple(state.pendingCount), query)
                }
                if (state.combinedNotes.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        s.aboutWhatsNewHeading,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        state.combinedNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            EinkOutlinedButton(onClick = onCheck, enabled = state != AppUpdateState.Checking) {
                AnimatedAppIcon(
                    imageVector = AppIcons.Refresh,
                    animation = IconAnimation.SpinClockwise,
                    running = state == AppUpdateState.Checking,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(s.aboutCheckUpdates, fontWeight = FontWeight.Bold)
            }
            when (state) {
                AppUpdateState.Checking -> { Spacer(Modifier.height(8.dp)); UpdateStatusLine(s.aboutChecking, query) }
                AppUpdateState.UpToDate -> { Spacer(Modifier.height(8.dp)); UpdateStatusLine(s.aboutUpToDate, query) }
                AppUpdateState.Unknown -> { Spacer(Modifier.height(8.dp)); UpdateStatusLine(s.aboutCheckFailed, query) }
                else -> Unit
            }
        }
    }
}

@Composable
private fun UpdateStatusLine(text: String, query: String) {
    HighlightText(
        text, query, MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Label-/Wert-Zeile im „Über"-Abschnitt: Label links (gedämpft), Wert rechts (suchbar). */
@Composable
private fun AboutRow(label: String, value: String, query: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        HighlightText(value, query, MaterialTheme.typography.bodyMedium)
    }
}
