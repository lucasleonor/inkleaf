package com.inkleaf.app.ui.reader.novel

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.SegmentedChoiceRow
import com.inkleaf.app.ui.components.SegmentOption
import com.inkleaf.domain.render.HyphenationLanguages
import com.inkleaf.domain.render.HyphenationMode
import com.inkleaf.domain.render.hyphenationModeOf
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec
import com.inkleaf.ui.icons.AppIcons
import java.util.Locale

private const val LANGUAGE_KEY = "__language__"

/** Localized, capitalized display name for a hyphenation language code (e.g. "it" -> "Italian"). */
internal fun hyphenationLanguageName(code: String): String =
    Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault())
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }

/**
 * Shared hyphenation control: Off / Automatic chips plus a Language chip that opens a modal of all
 * supported languages. Used in both the settings screen and the in-reader typography panel
 * (shared-structure-before-variants). [value] is the stored setting ("auto" | "" | a language code).
 */
@Composable
fun HyphenationPicker(value: String, onValue: (String) -> Unit, query: String = "") {
    val strings = LocalStrings.current
    var modalOpen by remember { mutableStateOf(false) }
    val mode = hyphenationModeOf(value)
    val languageLabel =
        if (mode == HyphenationMode.LANGUAGE) hyphenationLanguageName(value) else strings.novelHyphenationLanguage

    SegmentedChoiceRow(
        label = strings.novelHyphenation,
        options = listOf(
            SegmentOption("", strings.novelHyphenationOff),
            SegmentOption("auto", strings.novelHyphenationAuto),
            SegmentOption(LANGUAGE_KEY, languageLabel),
        ),
        selectedKey = if (mode == HyphenationMode.LANGUAGE) LANGUAGE_KEY else value,
        onSelect = { key -> if (key == LANGUAGE_KEY) modalOpen = true else onValue(key) },
        query = query,
    )

    if (modalOpen) {
        HyphenationLanguageModal(
            current = value.takeIf { mode == HyphenationMode.LANGUAGE },
            onPick = { onValue(it); modalOpen = false },
            onDismiss = { modalOpen = false },
        )
    }
}

@Composable
private fun HyphenationLanguageModal(current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val strings = LocalStrings.current
    val items = remember {
        HyphenationLanguages.SUPPORTED
            .map { it to hyphenationLanguageName(it) }
            .sortedBy { it.second }
    }
    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = strings.hyphenationLanguageTitle,
            button = DialogButtonSpec(strings.close, onClick = onDismiss),
            headerAction = {
                IconButton(onClick = onDismiss) {
                    Icon(AppIcons.Close, contentDescription = strings.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
        items.forEach { (code, name) ->
            ChoiceRow(label = name, selected = code == current, dense = true, onSelect = { onPick(code) })
        }
    },
        ),
    )
}
