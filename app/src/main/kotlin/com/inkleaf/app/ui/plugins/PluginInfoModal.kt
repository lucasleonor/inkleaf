package com.inkleaf.app.ui.plugins

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.FilteredAsyncImage
import com.inkleaf.app.ui.components.LoadingIndicator
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.data.plugin.repo.BrowserRow
import com.inkleaf.data.plugin.repo.PluginKind
import com.inkleaf.data.plugin.repo.resolveRepoUrl
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec
import com.inkleaf.ui.icons.AppIcons
import com.mikepenz.markdown.coil2.Coil2ImageTransformerImpl
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.model.markdownAnimations

/**
 * Plugin info modal for a discovered repo entry: header (name/type/version + optional license),
 * optional preview image, and the rendered README (remote images enabled) with a description
 * fallback. Onyx look via [EinkInfoDialog]; motion is host-gated (no content-size animation on
 * E-Ink, no image crossfade).
 */
@Composable
fun PluginInfoModal(
    row: BrowserRow,
    readme: ReadmeState,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val eink = LocalEinkMode.current
    val entry = row.item.entry
    val typeLabel = when (row.item.kind) {
        PluginKind.SOURCE -> s.pluginTabSourceLabel
        PluginKind.PRESET -> s.pluginTabPresetLabel
        PluginKind.LANGUAGE -> s.pluginTabLanguageLabel
        PluginKind.READER_PRESET -> s.pluginTabReaderPresetLabel
        PluginKind.UI_PACK -> s.pluginTabUiPackLabel
        PluginKind.PANEL_MODEL -> s.pluginTabPanelModelLabel
        PluginKind.FONT -> s.pluginTabFontLabel
    }

    // Synthesized installed entries (not in any repo) have a blank version -> show the type only.
    val header = if (entry.versionName.isBlank()) typeLabel else "$typeLabel · v${entry.versionName}"

    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = entry.name,
            button = DialogButtonSpec(s.close, onClick = onDismiss),
            headerAction = {
                IconButton(onClick = onDismiss) {
                    Icon(AppIcons.Close, contentDescription = s.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
        Text(
            header,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (entry.license.isNotBlank()) {
            Text(
                "${s.pluginInfoLicense}: ${entry.license}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (entry.previewUrl.isNotBlank()) {
            val url = resolveRepoUrl(row.item.repoUrl, entry.previewUrl)
            FilteredAsyncImage(
                model = ImageRequest.Builder(ctx).data(url).crossfade(false).build(),
                contentDescription = entry.name,
                modifier = Modifier.fillMaxWidth().height(120.dp),
            )
        }
        when (readme) {
            is ReadmeState.Loading -> LoadingIndicator()
            is ReadmeState.Loaded -> Markdown(
                content = readme.markdown,
                imageTransformer = Coil2ImageTransformerImpl,
                animations = markdownAnimations(animateTextSize = { if (eink) this else animateContentSize() }),
                modifier = Modifier.fillMaxWidth(),
            )
            is ReadmeState.Empty -> Text(
                entry.description.ifBlank { s.pluginInfoNoDescription },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    },
        ),
    )
}
