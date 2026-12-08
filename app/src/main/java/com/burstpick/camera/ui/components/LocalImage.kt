package com.burstpick.camera.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.burstpick.camera.ui.theme.BurstColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Minimal local-image loader.
 *
 * Deliberately not Coil/Glide: every image this app displays is a file already on
 * the device (a burst frame in cache, or a MediaStore row), so an async network
 * image pipeline with its own cache and thread pool is dead weight. This decodes
 * with `inSampleSize`, off the main thread, and releases the bitmap when the
 * composable leaves.
 *
 * @param maxPixels decode budget. A 12 MP photo at thumbnail size would allocate
 *   ~48 MB per tile; sampling first keeps a full grid inside a few MB.
 */
@Composable
fun LocalImage(
    source: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxPixels: Int = 250_000,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackText: String? = null,
) {
    val bitmap = produceState<Bitmap?>(initialValue = null, source, maxPixels) {
        value = source?.let { path ->
            withContext(Dispatchers.IO) { decodeSampled(path, maxPixels) }
        }
    }.value

    Box(modifier = modifier.background(BurstColors.SurfaceRaised)) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
            // A missing frame is a real state (cache cleaned, file moved), so it
            // renders as an explicit placeholder rather than an empty box.
            fallbackText != null -> Text(
                text = fallbackText,
                style = MaterialTheme.typography.labelSmall,
                color = BurstColors.TextDisabled,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/**
 * Same loader for a `content://` URI (gallery rows).
 *
 * Separate entry point because MediaStore images have no filesystem path on
 * modern Android — `decodeFile` would simply fail on a content URI.
 */
@Composable
fun ContentImage(
    uri: android.net.Uri?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxPixels: Int = 60_000,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackText: String? = null,
    context: android.content.Context = androidx.compose.ui.platform.LocalContext.current,
) {
    val bitmap = produceState<Bitmap?>(initialValue = null, uri, maxPixels) {
        value = uri?.let { u ->
            withContext(Dispatchers.IO) { decodeSampledUri(context, u, maxPixels) }
        }
    }.value

    Box(modifier = modifier.background(BurstColors.SurfaceRaised)) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
            fallbackText != null -> Text(
                text = fallbackText,
                style = MaterialTheme.typography.labelSmall,
                color = BurstColors.TextDisabled,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/** Decodes a content URI at or below [maxPixels]. */
private fun decodeSampledUri(
    context: android.content.Context,
    uri: android.net.Uri,
    maxPixels: Int,
): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while ((bounds.outWidth / sample) * (bounds.outHeight / sample) > maxPixels) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }
} catch (e: Exception) {
    // Revoked permission or a deleted row: show a placeholder, never crash.
    null
}

/**
 * Decodes [path] at or below [maxPixels].
 *
 * Two passes: bounds first (no allocation), then a sampled decode. This is the
 * pattern that keeps a scrolling grid from throwing OutOfMemoryError.
 */
private fun decodeSampled(path: String, maxPixels: Int): Bitmap? {
    return try {
        if (path.isBlank()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // Power-of-two sampling: BitmapFactory only honours powers of two, so
        // stepping by any other factor would silently decode at full size.
        var sample = 1
        while ((bounds.outWidth / sample) * (bounds.outHeight / sample) > maxPixels) {
            sample *= 2
        }

        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, opts)
    } catch (e: Exception) {
        // Corrupt or unreadable file: a tile without a picture is survivable, a
        // crash while scrolling is not.
        null
    }
}
