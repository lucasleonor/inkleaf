package com.inkleaf.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.inkleaf.domain.color.buildColorMatrix
import com.inkleaf.domain.model.ColorProfile

/**
 * App-further Color out the active [ColorProfile]. `null` = no Filter.
 * Becomes in MainActivity out the active Profile provided; all Picture-Wrapper read him.
 */
val LocalImageFilter = staticCompositionLocalOf<ColorFilter?> { null }

/** Converts a Profile in a ColorFilter (only linear Part)  -  or `null`, if linear neutral. */
fun ColorProfile.toColorFilterOrNull(): ColorFilter? =
    if (isLinearNeutral) null
    else ColorFilter.colorMatrix(ColorMatrix(buildColorMatrix(saturation, contrast, brightness)))

/**
 * Coil-`AsyncImage` with central E-Ink-Color. Drop-in-Ersatz for `AsyncImage`
 * an allen Cover-/Pages-Place. `colorFilterOverride` overrides the global Filter
 * (for the Live-Preview in Profile-Editor).
 */
@Composable
fun FilteredAsyncImage(
    model: ImageRequest,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    colorFilterOverride: ColorFilter? = null,
    useOverride: Boolean = false,
) {
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = contentScale,
        colorFilter = if (useOverride) colorFilterOverride else LocalImageFilter.current,
        modifier = modifier,
    )
}

/** Compose-`Image` (MuPDF-Bitmap) with central E-Ink-Color. */
@Composable
fun FilteredImage(
    bitmap: ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    Image(
        bitmap = bitmap,
        contentDescription = contentDescription,
        contentScale = contentScale,
        colorFilter = LocalImageFilter.current,
        modifier = modifier,
    )
}
