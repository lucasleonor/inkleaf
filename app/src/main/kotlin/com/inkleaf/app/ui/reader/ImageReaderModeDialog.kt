package com.inkleaf.app.ui.reader

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.i18n.Strings
import com.inkleaf.domain.model.ImageReaderMode
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec

/**
 * Hyper-specific dialog (lives next to the reader UI, not reusable): shown when the reader
 * resolution is `InvalidNovel` — an image file (CBZ/CBR/PDF) whose series is marked NOVEL.
 * The user picks one of the [ImageReaderMode] options; the pick is applied and persisted by
 * the ViewModel. Built on the generic [AdaptiveDialog] from `:ui:catalog` with an
 * [AdaptiveDialogSpec.Info] spec (single Cancel button; back/outside tap also just closes),
 * which delegates the rendering to the E-Ink or smartphone variant based on the current UI type.
 */
@Composable
fun ImageReaderModeDialog(
    onSelect: (ImageReaderMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.readerModeDialogTitle,
            button = DialogButtonSpec(label = s.cancel, onClick = onDismiss),
            content = {
            Text(s.readerModeDialogBody, style = MaterialTheme.typography.bodyMedium)
            ImageReaderMode.entries.forEach { mode ->
                OutlinedButton(
                    onClick = { onSelect(mode) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(imageReaderModeLabel(s, mode))
                }
            }
            },
        ),
    )
}

private fun imageReaderModeLabel(s: Strings, mode: ImageReaderMode): String = when (mode) {
    ImageReaderMode.PAGED -> s.tagManga
    ImageReaderMode.WEBTOON -> s.tagWebtoon
    ImageReaderMode.COMIC -> s.tagComic
}
