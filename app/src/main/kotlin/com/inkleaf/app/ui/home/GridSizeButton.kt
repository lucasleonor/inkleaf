package com.inkleaf.app.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.EinkModal
import com.inkleaf.app.ui.components.EinkSliderRow
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.app.ui.components.SliderLandmark
import com.inkleaf.app.ui.library.LibraryViewModel
import com.inkleaf.ui.icons.AppIcons
import java.util.Locale
import kotlin.math.roundToInt

private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 2.0f
private const val ZOOM_STEP = 0.1f
private const val ZOOM_STEPS = 15 // positions 0..15 -> 0.5x..2.0x in 0.1x steps

/**
 * Header button that opens a zoom slider for the library book tiles. The dialog adapts to the
 * form factor: the E-Ink modal with [EinkSliderRow] on E-Ink devices, a Material3 dialog with a
 * [Slider] on smartphones.
 */
@Composable
fun GridSizeButton(libraryVm: LibraryViewModel) {
    var zoomDialogOpen by remember { mutableStateOf(false) }
    val gridZoom by libraryVm.gridZoom.collectAsState()
    val eink = LocalEinkMode.current

    IconButton(onClick = { zoomDialogOpen = true }) {
        Icon(AppIcons.GridView, contentDescription = LocalStrings.current.libraryGridZoomButton)
    }

    if (zoomDialogOpen) {
        if (eink) {
            EinkZoomDialog(
                gridZoom = gridZoom,
                onZoom = { libraryVm.setGridZoom(it) },
                onDismiss = { zoomDialogOpen = false },
            )
        } else {
            SmartphoneZoomDialog(
                gridZoom = gridZoom,
                onZoom = { libraryVm.setGridZoom(it) },
                onDismiss = { zoomDialogOpen = false },
            )
        }
    }
}

@Composable
private fun EinkZoomDialog(
    gridZoom: Float,
    onZoom: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    EinkModal(
        title = s.libraryGridZoomTitle,
        onDismiss = onDismiss,
        confirmLabel = s.close,
        onConfirm = onDismiss,
        // No dismissLabel → single full-width close button instead of two identical ones
    ) {
        EinkSliderRow(
            label = s.libraryGridZoomLabel,
            valueText = "x" + String.format(Locale.ROOT, "%.1f", gridZoom),
            position = ((gridZoom - MIN_ZOOM) / ZOOM_STEP).roundToInt().coerceIn(0, ZOOM_STEPS),
            stepCount = ZOOM_STEPS,
            onPosition = { newPos -> onZoom(MIN_ZOOM + newPos * ZOOM_STEP) },
            landmarks = listOf(
                SliderLandmark(0, "0.5"),
                SliderLandmark(5, "1.0"),
                SliderLandmark(15, "2.0"),
            ),
        )
    }
}

@Composable
private fun SmartphoneZoomDialog(
    gridZoom: Float,
    onZoom: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.libraryGridZoomTitle) },
        text = {
            Column {
                Text("x" + String.format(Locale.ROOT, "%.1f", gridZoom))
                Slider(
                    value = gridZoom,
                    onValueChange = { raw -> onZoom((raw / ZOOM_STEP).roundToInt() * ZOOM_STEP) },
                    valueRange = MIN_ZOOM..MAX_ZOOM,
                    steps = ZOOM_STEPS,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.close) }
        },
    )
}
