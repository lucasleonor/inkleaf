package com.inkleaf.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.inkleaf.app.color.ColorPipelineTransformation
import com.inkleaf.domain.color.applyPixelPipeline
import com.inkleaf.domain.model.ColorProfile

/**
 * Active Profile for the Reader-Path. Becomes in MainActivity provided. Cover read further
 * [LocalImageFilter] (only GPU-Matrix); Reader-Wrapper read THIS, to the full Pixel-Pipeline
 * to decide.
 */
val LocalColorProfile = staticCompositionLocalOf { ColorProfile.OFF }

/**
 * Coil-`AsyncImage` for **Reader-Pages**. If the active Profile [ColorProfile.needsPixelPipeline]
 * requires, runs the full Pixel-Pipeline as Coil-Transformation (colorFilter = null, there the
 * Kernel the linear Level joins). Otherwise only the cheap GPU-Matrix (how Cover).
 * [profileOverride] overrides the active Profile (Live-Preview in Editor).
 * [onState] reports the Coil-Loading (e.g. so the Webtoon-Reader the Placeholder-
 * Height only after successful Load on the real Picture releases).
 */
@Composable
fun FilteredReaderAsyncImage(
    model: ImageRequest,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    profileOverride: ColorProfile? = null,
    onState: ((AsyncImagePainter.State) -> Unit)? = null,
) {
    val profile = profileOverride ?: LocalColorProfile.current
    if (profile.needsPixelPipeline) {
        val req = remember(model, profile) {
            model.newBuilder().transformations(ColorPipelineTransformation(profile)).build()
        }
        AsyncImage(model = req, contentDescription = contentDescription, contentScale = contentScale, colorFilter = null, onState = onState, modifier = modifier)
    } else {
        AsyncImage(model = model, contentDescription = contentDescription, contentScale = contentScale, colorFilter = profile.toColorFilterOrNull(), onState = onState, modifier = modifier)
    }
}

/**
 * Compose-`Image` for **MuPDF-Reader-Pages** (EPUB/PDF). Processed the Bitmap pixel-by-pixel,
 * if the active Profile it requires; otherwise GPU-Matrix. Processing is on (Bitmap, Profile)
 * remembered  -  no Recalculate per Recomposition.
 */
@Composable
fun FilteredReaderImage(
    bitmap: Bitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    profileOverride: ColorProfile? = null,
) {
    val profile = profileOverride ?: LocalColorProfile.current
    if (profile.needsPixelPipeline) {
        val processed = remember(bitmap, profile) {
            val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            val w = out.width; val h = out.height
            val px = IntArray(w * h)
            out.getPixels(px, 0, w, 0, 0, w, h)
            applyPixelPipeline(px, w, h, profile)
            out.setPixels(px, 0, w, 0, 0, w, h)
            out.asImageBitmap()
        }
        Image(bitmap = processed, contentDescription = contentDescription, contentScale = contentScale, colorFilter = null, modifier = modifier)
    } else {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = contentDescription, contentScale = contentScale, colorFilter = profile.toColorFilterOrNull(), modifier = modifier)
    }
}
