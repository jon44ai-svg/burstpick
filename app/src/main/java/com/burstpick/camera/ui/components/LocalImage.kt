package com.burstpick.camera.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.burstpick.camera.ui.theme.BurstColors
import java.io.File

/**
 * Image loader for local photos, backed by Coil.
 *
 * Coil rather than raw `BitmapFactory`: this app renders a burst strip that
 * scrolls and a gallery that grows without limit, and doing that by hand means
 * re-implementing memory and disk caching, request cancellation on scroll, and
 * downsampling. `AsyncImage` handles all three and accepts a `File` or a
 * `content://` URI directly, which is what the MediaStore grid needs.
 */
@Composable
fun LocalImage(
    source: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackText: String? = null,
) {
    val hasImage = !source.isNullOrBlank()
    ImageFrame(modifier = modifier, fallbackText = fallbackText.takeIf { !hasImage }) {
        if (hasImage) {
            AsyncImage(
                model = File(source!!),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        }
    }
}

/**
 * Same loader for a `content://` URI (MediaStore rows).
 *
 * A separate entry point because `File` and `Uri` are distinct model types to
 * Coil; conflating them would mean sniffing the scheme at runtime.
 */
@Composable
fun ContentImage(
    uri: android.net.Uri?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackText: String? = null,
) {
    ImageFrame(modifier = modifier, fallbackText = fallbackText.takeIf { uri == null }) {
        if (uri != null) {
            AsyncImage(
                model = uri,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        }
    }
}

/** Shared surface so an empty or missing image still has a defined background. */
@Composable
private fun ImageFrame(
    modifier: Modifier,
    fallbackText: String?,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.background(BurstColors.SurfaceRaised)) {
        content()
        // A missing frame is a real state — cache cleared, file moved, access
        // revoked — so it gets an explicit label rather than a blank tile.
        if (fallbackText != null) {
            Text(
                text = fallbackText,
                style = MaterialTheme.typography.labelSmall,
                color = BurstColors.TextDisabled,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
