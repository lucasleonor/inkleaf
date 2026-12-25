package com.inkleaf.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.slots.LocalResolvedSlots
import com.inkleaf.ui.slots.header
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens

/**
 * Reusable E-Ink-Building in Onyx-Look. See Skill `komga-eink-ui`.
 * All Components: flat, Hairline- or starker Frame instead Shadow, no Animation.
 */

/**
 * Tile with Hairline-Frame: Icon links, Title + Summary, optional Chevron for Drill-in.
 * Summary shows typically the current Value ("E-Ink · Light", "Deutsch").
 */
@Composable
fun SettingsTile(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showChevron: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(
                EinkTokens.hairline,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(EinkTokens.tileRadius),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showChevron) {
            Icon(
                AppIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Section-Header over a Group from Settings-Lines. **Dominant** (titleMedium, 18sp, Bold,
 * onSurface)  -  aware **larger and stronger** as the Lines-Labels below (bodyLarge, 16sp),
 * so the Hierarchy matches. Anti-Pattern (before real): Header smaller/paler as the Content  - 
 * then has the Screen how lose Buttons instead ordered Information.
 */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(bottom = 8.dp),
    )
}

/** Indentation the Groups-Content under the [SectionHeader]  -  does the Header to Anker. */
val SettingsGroupIndent = 4.dp

/**
 * Recurring Scaffold a Settings-Group: dominant [SectionHeader] → optional
 * explanatory Helper → slightly indented Content. **The** common Concept aller Settings-Tabs
 * (Connection, Reader, Color …)  -  same Hierarchy, same Spacing, so the Page how
 * a Concept and not how lose Lines has. [query] marked Search in Helper.
 *
 * [trailing] depends a Action right in same Header (e.g. a "+"-Button)  -  a
 * addressable Slot instead a copied Sonder-Headers (Direction modular UI). Default null =
 * unchanged Header for all existing Caller.
 */
@Composable
fun SettingsGroup(
    title: String,
    query: String,
    modifier: Modifier = Modifier,
    helper: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (trailing == null) {
            SectionHeader(title)
        } else {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(title, Modifier.weight(1f))
                trailing()
            }
        }
        if (helper != null) {
            HighlightText(
                helper, query, MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Column(Modifier.padding(start = SettingsGroupIndent)) { content() }
    }
}

/**
 * Quiet Under-Label over a Feld-Cluster (e.g. "Server", "Sign-in")  -  a Level
 * **under** [SectionHeader]: small, dimmed (labelMedium, onSurfaceVariant). Bundles
 * related Input optical, without with the Section-Header to compete.
 */
@Composable
fun FieldCaption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = 2.dp),
    )
}

/**
 * Uniform Settings-Row: Label (+ optional Helper below) left, a [trailing]-Control
 * right. **The** coherent Baseline of all Settings  -  Switch/Stepper/Value depend all here
 * attached, so each Row same aligned and same compact are. [query] marked Search.
 */
@Composable
fun SettingsRow(
    label: String,
    modifier: Modifier = Modifier,
    helper: String? = null,
    query: String = "",
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            HighlightText(label, query, MaterialTheme.typography.bodyLarge)
            if (helper != null) {
                HighlightText(
                    helper, query, MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        trailing()
    }
}

/** Settings-Row with An/Out-Switch right  -  encapsulates the before inline built Switch-Lines. */
@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    helper: String? = null,
    query: String = "",
) {
    SettingsRow(label, modifier, helper, query) {
        EinkToggle(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Flat E-Ink-Toggle: 1.5px-Frame instead Shadow, maximal Contrast, **no Motion**
 * (the Button jumps immediately  -  on E-Ink animated nothing). Replaces the Material-`Switch`:
 * AN = filled Pill in Device-**Accent** (mono = black, Kaleido/LCD = Color),
 * Button right; OUT = empty Pill, neutral Button left. The filled State is a
 * **active** State → Accent over [LocalDesignTokens], never hard `onSurface` (Stream C).
 */
@Composable
fun EinkToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = LocalDesignTokens.current
    val border = if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
    val track = if (checked) tokens.accent else MaterialTheme.colorScheme.surface
    val knob = if (checked) tokens.onAccent else MaterialTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .size(width = 48.dp, height = 28.dp)
            .border(EinkTokens.hairline, border, RoundedCornerShape(14.dp))
            .background(track, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(20.dp).background(if (enabled) knob else border, CircleShape))
    }
}

/**
 * Single-line Folder-Selection: **left** the Lucide-Folder-Icon, **right** the current Path  - 
 * the whole Row is tappable and opens the SAF-Folder. Replaces the earlier
 * "Folder select"-Button + separate Path-Helper through a compact Tile. [onReset] (optional)
 * depends right a small Reset-Icon on  -  only show, if a Folder set is.
 */
@Composable
fun FolderPickerRow(
    path: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onReset: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(
                EinkTokens.hairline,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(EinkTokens.tileRadius),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            AppIcons.Folder,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            path,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onReset != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                AppIcons.Delete,
                contentDescription = null,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onReset)
                    .padding(6.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Prominent Section-Header for **Reader-Panels** (Typo/TOC/Search): `titleMedium` in
 * `onSurface`  -  aware **larger and stronger** as the Setting-Lines below
 * (`bodyLarge`), so the Hierarchy matches (Anti-Pattern: Title smaller as Content).
 * No dimmed Gray how [SectionHeader]  -  the Panel-Header carries the Outline.
 */
@Composable
fun PanelSectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/**
 * Selection with Checkmark right instead RadioButton-Kreis (calmer on E-Ink).
 * For Theme-/Language-/Mode-Selection. [query] marked Search in Label.
 */
@Composable
fun ChoiceRow(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    query: String = "",
    dense: Boolean = false,
    onSelect: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect)
            .padding(vertical = if (dense) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HighlightText(
            text = label,
            query = query,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        // Fester Checkmark-Slot: reserved the Wide also without Selection, so a optional
        // [trailing]-Element (e.g. Info-Button) cross-line aligned quite right sits.
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Icon(
                    AppIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    // Selection-Signal in the Device-Accent  -  how Sidebar-Bar & Segments.
                    // mono = Schwarz (accent = onSurface), Kaleido/LCD = dimmed/full Color.
                    tint = LocalDesignTokens.current.accent,
                )
            }
        }
        trailing?.invoke()
    }
}

/**
 * Row with ±-Steppers for a numeric Value  -  E-Ink-suitable (no Slider,
 * the on E-Ink bad draws). Label links, [−] Value [+] right. [display]
 * formatted the Value (e.g. "25 %").
 */
@Composable
fun StepperRow(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
    display: (Int) -> String = { it.toString() },
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        StepperButton(AppIcons.Minus, enabled = canDecrement, contentDescription = "−", onClick = onDecrement)
        Text(
            text = display(value),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(64.dp).padding(horizontal = 8.dp),
        )
        StepperButton(AppIcons.Plus, enabled = canIncrement, contentDescription = "+", onClick = onIncrement)
    }
}

@Composable
private fun StepperButton(
    icon: ImageVector,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .size(48.dp)
            .border(EinkTokens.hairline, tint, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/**
 * Scaffold for a Settings-Bottom: Top with Title + Back-Arrow,
 * scrolling Body with Screen-Padding.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubPageScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    content: @Composable () -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = { LocalResolvedSlots.current.header(title, onBack) {} },
    ) { padding ->
        val base = Modifier
            .padding(padding)
            .fillMaxSize()
        val body = if (scrollable) base.verticalScroll(rememberScrollState()) else base
        Column(
            modifier = body.padding(EinkTokens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap),
        ) {
            content()
        }
    }
}

/** Content-Padding-Helfer, that a Bottom own Scroll-/Listen-Layout needs. */
val SubPageContentPadding = PaddingValues(EinkTokens.screenPadding)

/**
 * Discrete ±-Rule (no continuous Slider  -  jerky on E-Ink). Label links,
 * current Value centered, − / + Buttons right. [enabled] locks e.g. at Built-in-Profiles.
 */
@Composable
fun StepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        IconButton(onClick = onDecrement, enabled = enabled) {
            Icon(AppIcons.Minus, contentDescription = "−", modifier = Modifier.size(22.dp))
        }
        Text(
            valueText,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.width(56.dp),
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = onIncrement, enabled = enabled) {
            Icon(AppIcons.Plus, contentDescription = "+", modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * Compact ±-Rule (≈40 dp) for Settings-Groups  -  tighter as [StepperRow]
 * (the 48-dp-IconButtons uses). Label links, Value centered (as formatted String),
 * − / + as small tappable Icon (36 dp Touch-Area). Becomes in Color-Settings
 * **and** in the Roman-Typography-Section the Reader-Settings used.
 */
@Composable
fun CompactStepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        CompactIconButton(AppIcons.Minus, "−", onDecrement)
        Text(
            valueText,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.width(52.dp),
            textAlign = TextAlign.Center,
        )
        CompactIconButton(AppIcons.Plus, "+", onIncrement)
    }
}

/**
 * Tappable Icon with small Touch-Area (36 dp) instead the 48-dp-IconButton  -  for
 * tight Lines how [CompactStepperRow]. Shared Building: used from [CompactStepperRow]
 * as the Settings-Contents (Color, Roman-Typography).
 */
@Composable
fun CompactIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    Icon(
        icon,
        contentDescription = contentDescription,
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(6.dp),
        tint = MaterialTheme.colorScheme.onSurface,
    )
}
