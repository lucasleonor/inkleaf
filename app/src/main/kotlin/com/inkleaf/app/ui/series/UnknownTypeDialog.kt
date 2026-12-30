package com.inkleaf.app.ui.series

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.i18n.Strings
import com.inkleaf.domain.model.BookFormat
import com.inkleaf.domain.model.ContentType
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec

/**
 * True when a tap-to-read must first ask the user what the series is: a non-EPUB file
 * (CBZ/CBR/PDF) whose series has no effective content type (no library default, no manual
 * override). EPUB always opens the novel reader and never prompts.
 */
internal fun needsUnknownTypePrompt(format: String, contentType: String?): Boolean =
    format != BookFormat.EPUB.name && contentType == null

/**
 * Hyper-specific dialog (lives next to the series UI, not reusable): shown on tap-to-read
 * when [needsUnknownTypePrompt] is true. The pick is persisted as the series content-type
 * override by the ViewModel, so the popup fires only once per series. Built on the generic
 * [AdaptiveDialog] from `:ui:catalog` with an [AdaptiveDialogSpec.Info] spec (single Cancel
 * button; back/outside tap also just closes), which delegates rendering to the E-Ink or
 * smartphone variant based on the current UI type.
 */
@Composable
fun UnknownTypeDialog(
    onSelect: (ContentType) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.unknownTypeDialogTitle,
            button = DialogButtonSpec(label = s.cancel, onClick = onDismiss),
            content = {
                Text(s.unknownTypeDialogBody, style = MaterialTheme.typography.bodyMedium)
                ContentType.entries.forEach { type ->
                    OutlinedButton(
                        onClick = { onSelect(type) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(contentTypeLabel(s, type))
                    }
                }
            },
        ),
    )
}

private fun contentTypeLabel(s: Strings, type: ContentType): String = when (type) {
    ContentType.MANGA -> s.tagManga
    ContentType.COMIC -> s.tagComic
    ContentType.WEBTOON -> s.tagWebtoon
    ContentType.NOVEL -> s.tagNovel
}
