package com.burstpick.camera.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.burstpick.camera.data.MediaOrdering
import com.burstpick.camera.ui.components.ContentImage
import com.burstpick.camera.ui.theme.BurstColors

/**
 * Saved-photos grid (plan.md M2), styled to match the camera chrome.
 *
 * Ordering comes from [MediaOrdering] already newest-first, so this renders the
 * list as given. Paging is the repository's job: a 5,000-photo gallery must not
 * materialise every URI, so [items] is one window of the cursor.
 */
@Composable
fun GalleryScreen(
    items: List<MediaOrdering.Item>,
    onOpen: (MediaOrdering.Item) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize().background(BurstColors.Ink),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "No photos yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = BurstColors.TextPrimary,
                )
                Text(
                    text = "Kept frames are saved to Pictures/BurstPick",
                    style = MaterialTheme.typography.labelSmall,
                    color = BurstColors.TextSecondary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = rememberLazyGridState(),
        modifier = modifier.fillMaxSize().background(BurstColors.Ink),
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(items, key = { it.id }) { item ->
            val uri = remember(item.id) {
                android.content.ContentUris.withAppendedId(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    item.id,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // Square cells: the reference grid is uniform, and mixed
                    // aspect ratios in a 3-up grid look broken rather than varied.
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.BottomStart,
            ) {
                ContentImage(
                    uri = uri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    maxPixels = 40_000,
                )
                Text(
                    text = shortDate(item.dateAdded),
                    style = MaterialTheme.typography.labelSmall,
                    color = BurstColors.TextPrimary,
                    modifier = Modifier
                        .background(BurstColors.Ink.copy(alpha = 0.5f))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/**
 * `Aug 12` style caption.
 *
 * MediaStore gives epoch seconds, and a full date on a 3-up cell is unreadable at
 * that size, so the grid shows month and day only.
 */
private fun shortDate(epochSeconds: Long): String =
    java.time.Instant.ofEpochSecond(epochSeconds)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MMM d"))
