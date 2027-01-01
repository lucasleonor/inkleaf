package com.inkleaf.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil.request.ImageRequest
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.CompactIconButton
import com.inkleaf.app.ui.components.CompactStepperRow
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.app.ui.components.FilteredReaderAsyncImage
import com.inkleaf.app.ui.components.SettingsGroup
import com.inkleaf.domain.model.ColorProfile
import com.inkleaf.domain.model.DitherMode
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens

private const val STEP = 0.05f

/** Fixed width of the arrow slots left/right — symmetric, so the cover stays exactly centered. */
private val NAV_SLOT = 56.dp

/** Height of the dropdown selector row = height of the "＋" button next to it (same row → same height). */
private val SELECTOR_HEIGHT = 44.dp

/**
 * Color-filter section in the master-detail settings host (no own scaffold — the host provides
 * title + scroll). Order: centered preview → profile selector (dropdown + create button)
 * → editor. The editor only opens via the gear or "New profile", not on selection.
 */
@Composable
fun ColorFilterSettingsContent(
    query: String = "",
    viewModel: ColorFilterViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val profiles by viewModel.profiles.collectAsState()
    val active by viewModel.active.collectAsState()
    val edit by viewModel.edit.collectAsState()
    val preview by viewModel.preview.collectAsState()
    val canGoBack by viewModel.canGoBack.collectAsState()
    val ctx = LocalContext.current

    var showSaveDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var infoProfile by remember { mutableStateOf<ColorProfile?>(null) }
    var showDitherInfo by remember { mutableStateOf(false) }
    var profilesExpanded by remember { mutableStateOf(false) }
    var selectorSize by remember { mutableStateOf(IntSize.Zero) }

    // Centered preview: cover in the middle, icon arrows in symmetric fixed slots next to it.
    val previewProfile = edit?.let {
        ColorProfile(
            id = it.baseProfileId, name = it.name,
            saturation = it.saturation, contrast = it.contrast, brightness = it.brightness,
            blackPoint = it.blackPoint, whitePoint = it.whitePoint, gamma = it.gamma,
            sharpenAmount = it.sharpenAmount, sharpenRadius = it.sharpenRadius,
            ditherMode = it.ditherMode, ditherLevels = it.ditherLevels, builtIn = it.builtIn,
        )
    } ?: active

    // Preview cover — stays pinned at the top (doesn't scroll away with the sliders).
    val cover: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(NAV_SLOT), contentAlignment = Alignment.Center) {
                if (canGoBack) {
                    CompactIconButton(AppIcons.Back, s.colorFilterPrevImage) {
                        viewModel.previousPreview()
                    }
                }
            }
            // Fixed, framed placeholder — visible immediately, before the image loads; the image fills it
            // afterwards (no layout shift, analogous to the cover tiles in the grid). Important on E-Ink.
            Box(
                Modifier
                    .height(240.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                preview?.let { p ->
                    val request = remember(p) {
                        ImageRequest.Builder(ctx).data(p)
                            .crossfade(false).build()
                    }
                    FilteredReaderAsyncImage(
                        model = request,
                        contentDescription = s.colorFilterPreview,
                        contentScale = ContentScale.Crop,
                        profileOverride = previewProfile,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Box(Modifier.width(NAV_SLOT), contentAlignment = Alignment.Center) {
                CompactIconButton(AppIcons.Forward, s.colorFilterNextImage) {
                    viewModel.nextPreview()
                }
            }
        }
    }

    // Profile selector + editor — can get long, hence the scrollable part.
    val controls: @Composable () -> Unit = {
        // Profile selector (between preview and editor): expandable dropdown + create button on the right.
        SettingsGroup(s.colorFilterProfiles, query) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                // Selector (collapsed); the expanded list lies as a popup ABOVE it (no layout shift).
                Box(modifier = Modifier.weight(1f).onGloballyPositioned { selectorSize = it.size }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(SELECTOR_HEIGHT)
                            .clip(RoundedCornerShape(8.dp))
                            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .clickable { profilesExpanded = !profilesExpanded }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(active.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        CompactIconButton(AppIcons.Info, active.name) { infoProfile = active }
                        Icon(
                            if (profilesExpanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                            contentDescription = null,
                        )
                    }
                    if (profilesExpanded) {
                        Popup(
                            alignment = Alignment.TopStart,
                            // directly under the selector; overlaps the content below instead of pushing it.
                            offset = IntOffset(0, selectorSize.height),
                            onDismissRequest = { profilesExpanded = false },
                            properties = PopupProperties(focusable = true),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .width(with(LocalDensity.current) { selectorSize.width.toDp() })
                                    .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                                    profiles.forEach { profile ->
                                        ProfileRow(
                                            name = profile.name,
                                            selected = profile.id == active.id,
                                            // Plugin profiles (pluginPackage != null) are locked like built-ins —
                                            // no editing/deleting in the color filter; management happens via the plugin tab.
                                            editable = !profile.builtIn && profile.pluginPackage == null,
                                            onInfo = { infoProfile = profile },
                                            onEdit = {
                                                viewModel.setActive(profile.id)
                                                viewModel.beginEdit(profile)
                                                profilesExpanded = false
                                            },
                                            onSelect = {
                                                // Selecting only activates — the editor opens only via the gear.
                                                viewModel.setActive(profile.id)
                                                viewModel.cancelEdit()
                                                profilesExpanded = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // Standalone "New profile" button on the right, top-aligned.
                Box(
                    modifier = Modifier
                        .height(SELECTOR_HEIGHT)
                        .width(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        .clickable { viewModel.beginNewProfile() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(AppIcons.Plus, contentDescription = s.colorFilterNewProfile, modifier = Modifier.size(24.dp))
                }
            }
        }

        // Editor (Adjust) — only appears on creation or via the gear. Tightly laid out.
        edit?.takeIf { !it.builtIn }?.let { e ->
            val isNewDraft = e.baseProfileId == 0L
            Column(verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap)) {
                SettingsGroup(s.colorFilterAdjust, query) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        CompactStepperRow(s.colorFilterSaturation, format(e.saturation),
                            { viewModel.updateSaturation(-STEP) }, { viewModel.updateSaturation(STEP) })
                        CompactStepperRow(s.colorFilterContrast, format(e.contrast),
                            { viewModel.updateContrast(-STEP) }, { viewModel.updateContrast(STEP) })
                        CompactStepperRow(s.colorFilterBrightness, format(e.brightness),
                            { viewModel.updateBrightness(-STEP) }, { viewModel.updateBrightness(STEP) })
                    }
                }
                SettingsGroup(s.colorFilterAdvanced, query) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        CompactStepperRow(s.colorFilterBlackPoint, format(e.blackPoint),
                            { viewModel.updateBlackPoint(-STEP) }, { viewModel.updateBlackPoint(STEP) })
                        CompactStepperRow(s.colorFilterWhitePoint, format(e.whitePoint),
                            { viewModel.updateWhitePoint(-STEP) }, { viewModel.updateWhitePoint(STEP) })
                        CompactStepperRow(s.colorFilterGamma, format(e.gamma),
                            { viewModel.updateGamma(-STEP) }, { viewModel.updateGamma(STEP) })
                        CompactStepperRow(s.colorFilterSharpen, format(e.sharpenAmount),
                            { viewModel.updateSharpen(-0.1f) }, { viewModel.updateSharpen(0.1f) })
                        CompactStepperRow(s.colorFilterSharpenRadius, e.sharpenRadius.toString(),
                            { viewModel.updateSharpenRadius(-1) }, { viewModel.updateSharpenRadius(1) })
                        DitherSelectorRow(
                            selected = e.ditherMode,
                            labels = Triple(s.colorFilterDitherNone, s.colorFilterDitherFloyd, s.colorFilterDitherOrdered),
                            label = s.colorFilterDither,
                            onInfo = { showDitherInfo = true },
                            onSelect = { viewModel.setDitherMode(it) },
                        )
                        if (e.ditherMode != DitherMode.NONE) {
                            CompactStepperRow(s.colorFilterDitherLevels, e.ditherLevels.toString(),
                                { viewModel.updateDitherLevels(-2) }, { viewModel.updateDitherLevels(2) })
                        }
                    }
                }
                Text(
                    s.colorFilterReaderOnlyHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                // Actions centered, as outlined buttons.
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    // Convention: secondary action (Cancel/Delete) on the left, primary (Save/Update) on the right.
                    if (isNewDraft) {
                        // Cancel: hide the editor, discard the draft — the active profile stays.
                        EinkOutlinedButton(onClick = { viewModel.cancelEdit() }) { Text(s.cancel) }
                        Button(onClick = { newName = ""; showSaveDialog = true }) { Text(s.save) }
                    } else {
                        EinkOutlinedButton(onClick = { viewModel.delete(e.baseProfileId) }) { Text(s.colorFilterDelete) }
                        Button(onClick = { viewModel.updateExisting() }) { Text(s.colorFilterUpdate) }
                    }
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxHeight == Dp.Infinity) {
            // Unlimited height (phone accordion in the scroll list): simple stack.
            Column(verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap)) {
                cover()
                controls()
            }
        } else {
            // Limited height (master-detail): cover pinned at the top, only the sliders scroll.
            Column(Modifier.fillMaxSize()) {
                cover()
                Spacer(Modifier.height(EinkTokens.sectionGap))
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap),
                ) {
                    controls()
                }
            }
        }
    }

    if (showSaveDialog) {
        AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.colorFilterSaveAsNew,
            dismissButton = DialogButtonSpec(s.cancel, onClick = { showSaveDialog = false }),
            confirmButton = DialogButtonSpec(label = s.save, onClick = { viewModel.saveAsNew(newName); showSaveDialog = false }),
            confirmEnabled = newName.isNotBlank(),
            content = {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text(s.colorFilterProfileName) },
                singleLine = true,
            )
        },
        ),
    )
    }

    // Read-only values view (also for locked presets like Go-7), only X to close.
    infoProfile?.let { p ->
        AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = p.name,
            button = DialogButtonSpec(s.close, onClick = { infoProfile = null }),
            headerAction = {
                IconButton(onClick = { infoProfile = null }) {
                    Icon(AppIcons.Close, contentDescription = s.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
            InfoValueRow(s.colorFilterSaturation, format(p.saturation))
            InfoValueRow(s.colorFilterContrast, format(p.contrast))
            InfoValueRow(s.colorFilterBrightness, format(p.brightness))
            InfoValueRow(s.colorFilterBlackPoint, format(p.blackPoint))
            InfoValueRow(s.colorFilterWhitePoint, format(p.whitePoint))
            InfoValueRow(s.colorFilterGamma, format(p.gamma))
            InfoValueRow(s.colorFilterSharpen, format(p.sharpenAmount))
            InfoValueRow(s.colorFilterSharpenRadius, p.sharpenRadius.toString())
            InfoValueRow(s.colorFilterDither, when (p.ditherMode) {
                DitherMode.NONE -> s.colorFilterDitherNone
                DitherMode.FLOYD_STEINBERG -> s.colorFilterDitherFloyd
                DitherMode.ORDERED -> s.colorFilterDitherOrdered
            })
            if (p.ditherMode != DitherMode.NONE) {
                InfoValueRow(s.colorFilterDitherLevels, p.ditherLevels.toString())
            }
        },
        ),
    )
    }

    // Read-only explanation of dithering + the modes (via the info icon of the dither row).
    if (showDitherInfo) {
        AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.colorFilterDither,
            button = DialogButtonSpec(s.close, onClick = { showDitherInfo = false }),
            headerAction = {
                IconButton(onClick = { showDitherInfo = false }) {
                    Icon(AppIcons.Close, contentDescription = s.close, modifier = Modifier.size(22.dp))
                }
            },
            content = {
            Text(s.colorFilterDitherAbout, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            DitherModeInfo(s.colorFilterDitherNone, s.colorFilterDitherNoneDesc)
            DitherModeInfo(s.colorFilterDitherFloyd, s.colorFilterDitherFloydDesc)
            DitherModeInfo(s.colorFilterDitherOrdered, s.colorFilterDitherOrderedDesc)
            Spacer(Modifier.height(4.dp))
            Text(
                s.colorFilterDitherLevelsAbout,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        ),
    )
    }
}

/** One mode block in the dither info modal: bold name + description. */
@Composable
private fun DitherModeInfo(name: String, description: String) {
    Column(Modifier.padding(bottom = 10.dp)) {
        Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Compact profile row (≈40 dp). Gear opens the editor (only editable profiles), tapping only selects. */
@Composable
private fun ProfileRow(
    name: String,
    selected: Boolean,
    editable: Boolean,
    onInfo: () -> Unit,
    onEdit: () -> Unit,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(4.dp))
        if (editable) {
            CompactIconButton(AppIcons.Settings, name, onEdit)
            Spacer(Modifier.width(4.dp))
        }
        CompactIconButton(AppIcons.Info, name, onInfo)
    }
}


@Composable
private fun InfoValueRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun format(v: Float): String =
    java.util.Locale.US.let { "%.2f".format(it, v) }.trimEnd('0').trimEnd('.')

/** Dither selection as three outlined segments (Off / Floyd-Steinberg / Ordered) — E-Ink-flat. */
@Composable
private fun DitherSelectorRow(
    selected: DitherMode,
    labels: Triple<String, String, String>,
    label: String,
    onInfo: () -> Unit,
    onSelect: (DitherMode) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        CompactIconButton(AppIcons.Info, label, onInfo)
        Spacer(Modifier.weight(1f))
        val modes = listOf(
            DitherMode.NONE to labels.first,
            DitherMode.FLOYD_STEINBERG to labels.second,
            DitherMode.ORDERED to labels.third,
        )
        val tokens = LocalDesignTokens.current
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            modes.forEach { (mode, text) ->
                val isActive = mode == selected
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isActive) tokens.onAccent else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (isActive) Modifier.background(tokens.accent)
                            else Modifier.border(EinkTokens.hairline, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
                        )
                        .clickable { onSelect(mode) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
