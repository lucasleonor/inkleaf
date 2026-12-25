package com.inkleaf.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens

/**
 * A selectable Option a [SegmentedChoiceRow]: stable [key] (persisted Value) +
 * displayable [label]. Sources-/devices-neutral  -  no i18n-Force in Model.
 */
data class SegmentOption(val key: String, val label: String)

/**
 * **Dominant Scope-Header** for the scope-grouped Hierarchy the Reader-Settings
 * ("General", "Roman-Reader", "Webtoon", "Comic"). Aware stronger as the
 * [SectionHeader] a Subgroup: fetter Title + thin Divider (Hairline,
 * `outlineVariant`) below, the the Scope optical from previous bounds. Flat,
 * monochrom, E-Ink-conforming  -  no Shadow, no Accent (neutral Chrome).
 *
 * Independent, parameterized Building (modular-UI-Direction): a UI-Pack could
 * the Scope-Header against a Alternative exchange, without the Screen to.
 */
@Composable
fun ScopeHeader(title: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Box(
            Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .height(EinkTokens.hairline)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

/**
 * **Label + horizontal Segment-Selector**: the Options lie same wide
 * (`weight(1f)`) side-by-side, the selected Segment is **active filled**. Generalized
 * the `DitherSelectorRow`-Muster out the Color-Settings  -  same Accent-/Selection-Look,
 * so the App consistent remains.
 *
 * **Device-Discipline:** the active State uses `LocalDesignTokens.accent` /
 * `onAccent` (mono = schwarz/knows, Kaleido/LCD = Color)  -  never hardcoded, never an Motion
 * coupled. Unselected Segments carry a Hairline-Frame, neutral `onSurface`.
 * [query] lifts Hit in Label emphasizes.
 */
@Composable
fun SegmentedChoiceRow(
    label: String,
    options: List<SegmentOption>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    query: String = "",
) {
    val tokens = LocalDesignTokens.current
    Row(
        // Tighter than the old 8dp so settings rows don't read too far apart (request 2026-06-16).
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HighlightText(
            text = label,
            query = query,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Row(
            modifier = Modifier.weight(1.4f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { option ->
                val isActive = option.key == selectedKey
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (isActive) Modifier.background(tokens.accent)
                            else Modifier.border(
                                EinkTokens.hairline,
                                MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(6.dp),
                            ),
                        )
                        .clickable { onSelect(option.key) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = if (isActive) tokens.onAccent else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * **Tappable Value-Row:** Label links, current [value] + Chevron right. Opens a
 * Selection-Dialog ([PickerModal]). Neutral Chrome (`onSurface`/`onSurfaceVariant`)  -  no
 * Accent, no active State (the Selection itself happens in Modal). [query] lifts Hit
 * in Label emphasizes. For long/rare Selection (Font, Display-Mode), the as
 * Segments to wide would.
 */
@Composable
fun PickerRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    query: String = "",
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HighlightText(
            text = label,
            query = query,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            AppIcons.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * **Selection-Dialog** for a [PickerRow]: Title + vertical List simple-selectable Options
 * ([ChoiceRow] with Checkmark). Tap selects and closes immediately (exact **a** Modal simultaneously,
 * E-Ink-Invariant). Appears without Animation. Builds on [EinkInfoDialog] (read-only-Frame with
 * X)  -  the Selection is the only Action, a Confirm-Button would superfluous.
 *
 * Generic over [T]: [options] arbitrary Values, [keyOf]/[labelOf] mappen on
 * Persistence-Key + Display. [descriptionOf] are optional  -  if set and not
 * null, becomes a smaller secondary Row under the Option-Label rendered (only in open
 * Picker visible, not in the collapsed [PickerRow]).
 *
 * [labelFontFamilyOf] is optional  -  when provided, each option's label is rendered in the
 * returned [FontFamily] (live font sample). That back to the theme default when the resolver
 * returns null. When non-null, [ChoiceRow] is bypassed so the label [Text] can carry a
 * custom [fontFamily] (ChoiceRow delegates to HighlightText which has no fontFamily slot).
 * All existing callers pass null implicitly and are unaffected.
 */
@Composable
fun <T> PickerModal(
    title: String,
    options: List<T>,
    selectedKey: String,
    keyOf: (T) -> String,
    labelOf: (T) -> String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    closeLabel: String,
    descriptionOf: ((T) -> String?)? = null,
    labelFontFamilyOf: ((T) -> FontFamily?)? = null,
) {
    val accentTint = LocalDesignTokens.current.accent
    EinkInfoDialog(title = title, onDismiss = onDismiss, closeLabel = closeLabel) {
        options.forEach { option ->
            val key = keyOf(option)
            val description = descriptionOf?.invoke(option)
            val customFont = labelFontFamilyOf?.invoke(option)
            if (customFont != null) {
                // Render label in the option's own font face  -  mirrors FontPickerRow in
                // NovelTypographyControls. ChoiceRow/HighlightText has no fontFamily slot,
                // so we use a flat Row that mirrors ChoiceRow's dense Onyx-look.
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = key == selectedKey, onClick = {
                                onSelect(key)
                                onDismiss()
                            })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = labelOf(option),
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = customFont,
                            modifier = Modifier.weight(1f),
                        )
                        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                            if (key == selectedKey) {
                                Icon(
                                    AppIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                    tint = accentTint,
                                )
                            }
                        }
                    }
                    if (description != null) {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
            } else if (description != null) {
                Column {
                    ChoiceRow(
                        label = labelOf(option),
                        selected = key == selectedKey,
                        dense = true,
                        onSelect = {
                            onSelect(key)
                            onDismiss()
                        },
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            } else {
                ChoiceRow(
                    label = labelOf(option),
                    selected = key == selectedKey,
                    dense = true,
                    onSelect = {
                        onSelect(key)
                        onDismiss()
                    },
                )
            }
        }
    }
}
