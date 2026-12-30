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
 * Which user decision a tap-to-read needs before the reader can open. Both cases are the
 * same flow on the series screen — only the dialog text differs.
 */
enum class TypePromptKind {
    /** Non-EPUB file, series has no effective content type (no library default, no override, no auto). */
    UNKNOWN,

    /** Non-EPUB file, series is marked NOVEL — an invalid combination. */
    INVALID,
}

/**
 * The prompt a tap-to-read needs, or null when the reader can open directly. EPUB always
 * opens the novel reader and never prompts; a known image type (MANGA/COMIC/WEBTOON) opens
 * directly too.
 */
internal fun typePromptFor(format: String, contentType: String?): TypePromptKind? = when {
    format == BookFormat.EPUB.name -> null
    contentType == null -> TypePromptKind.UNKNOWN
    contentType == ContentType.NOVEL.name -> TypePromptKind.INVALID
    else -> null
}

/**
 * Hyper-specific dialog (lives next to the series UI, not reusable): shown on tap-to-read
 * when [typePromptFor] returns a kind. The pick is persisted as the series content-type
 * override by the ViewModel, so the popup fires only once per series. NOVEL is never offered:
 * the file is non-EPUB and the novel reader only handles EPUB — picking it would recreate
 * the invalid combination. Built on the generic [AdaptiveDialog] from `:ui:catalog` with an
 * [AdaptiveDialogSpec.Info] spec (single Cancel button; back/outside tap also just closes),
 * which delegates rendering to the E-Ink or smartphone variant based on the current UI type.
 */
@Composable
fun TypePromptDialog(
    kind: TypePromptKind,
    format: String,
    onSelect: (ContentType) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val (title, body) = when (kind) {
        TypePromptKind.UNKNOWN -> s.unknownTypeDialogTitle to s.unknownTypeDialogBody
        TypePromptKind.INVALID -> s.invalidTypeDialogTitle to
            s.invalidTypeDialogBody.replace("{format}", format)
    }
    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = title,
            button = DialogButtonSpec(label = s.cancel, onClick = onDismiss),
            content = {
                Text(body, style = MaterialTheme.typography.bodyMedium)
                ContentType.entries.filter { it != ContentType.NOVEL }.forEach { type ->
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
