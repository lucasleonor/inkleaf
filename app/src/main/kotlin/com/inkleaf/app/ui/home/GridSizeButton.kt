package com.inkleaf.app.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.EinkSliderRow
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.app.ui.components.SliderLandmark
import com.inkleaf.app.ui.library.LibraryViewModel
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec
import com.inkleaf.ui.icons.AppIcons
import java.util.Locale
import kotlin.math.roundToInt

private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 2.0f
private const val ZOOM_STEP = 0.1f
private const val ZOOM_STEPS = 15 // positions 0..15 -> 0.5x..2.0x in 0.1x steps

/** Maps a zoom multiplier to the discrete slider position (0..[ZOOM_STEPS]), clamped. */
internal fun zoomToSliderPosition(zoom: Float): Int =
    ((zoom - MIN_ZOOM) / ZOOM_STEP).roundToInt().coerceIn(0, ZOOM_STEPS)

/** Maps a discrete slider position back to a zoom multiplier in [MIN_ZOOM]..[MAX_ZOOM]. */
internal fun sliderPositionToZoom(position: Int): Float =
    MIN_ZOOM + position.coerceIn(0, ZOOM_STEPS) * ZOOM_STEP

/** Snaps an arbitrary slider value to the nearest 0.1x zoom step within range. */
internal fun sliderValueToZoom(value: Float): Float =
    sliderPositionToZoom(((value - MIN_ZOOM) / ZOOM_STEP).roundToInt())

/**
 * Header button that opens a zoom slider for the library book tiles. The dialog adapts to the
 * form factor: the E-Ink modal with [EinkSliderRow] on E-Ink devices, a Material3 dialog with a
 * [Slider] on smartphones.
 */
@Composable
fun GridSizeButton(libraryVm: LibraryViewModel) {
    val gridZoom by libraryVm.gridZoom.collectAsState()
    GridSizeButton(gridZoom = gridZoom, onZoom = libraryVm::setGridZoom)
}

/** Zoom button for tabs whose ViewModel is not [LibraryViewModel] (e.g. the curated library). */
@Composable
fun GridSizeButton(
    gridZoom: Float,
    onZoom: (Float) -> Unit,
) {
    var zoomDialogOpen by remember { mutableStateOf(false) }
    val eink = LocalEinkMode.current

    IconButton(onClick = { zoomDialogOpen = true }) {
        Icon(AppIcons.GridView, contentDescription = LocalStrings.current.libraryGridZoomButton)
    }

    if (zoomDialogOpen) {
        if (eink) {
            EinkZoomDialog(
                gridZoom = gridZoom,
                onZoom = onZoom,
                onClose = { zoomDialogOpen = false },
            )
        } else {
            SmartphoneZoomDialog(
                gridZoom = gridZoom,
                onZoom = onZoom,
                onDismiss = { zoomDialogOpen = false },
            )
        }
    }
}

@Composable
private fun EinkZoomDialog(
    gridZoom: Float,
    onZoom: (Float) -> Unit,
    onClose: () -> Unit,
) {
    val s = LocalStrings.current
    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.libraryGridZoomTitle,
            button = DialogButtonSpec(label = s.close, onClick = onClose),
            content = {
        EinkSliderRow(
            label = s.libraryGridZoomLabel,
            valueText = "x" + String.format(Locale.ROOT, "%.1f", gridZoom),
            position = zoomToSliderPosition(gridZoom),
            stepCount = ZOOM_STEPS,
            onPosition = { newPos -> onZoom(sliderPositionToZoom(newPos)) },
            landmarks = listOf(
                SliderLandmark(0, "0.5"),
                SliderLandmark(5, "1.0"),
                SliderLandmark(15, "2.0"),
            ),
        )
    },
        ),
    )
}

@Composable
private fun SmartphoneZoomDialog(
    gridZoom: Float,
    onZoom: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AdaptiveDialog(
        AdaptiveDialogSpec.Info(
            title = s.libraryGridZoomTitle,
            button = DialogButtonSpec(s.close, onClick = onDismiss),
            content = {
                Text("x" + String.format(Locale.ROOT, "%.1f", gridZoom))
                Slider(
                    value = gridZoom,
                    onValueChange = { raw -> onZoom(sliderValueToZoom(raw)) },
                    valueRange = MIN_ZOOM..MAX_ZOOM,
                    steps = ZOOM_STEPS,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ),
    )
}
