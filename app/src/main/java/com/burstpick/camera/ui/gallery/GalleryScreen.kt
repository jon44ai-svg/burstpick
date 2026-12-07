package com.burstpick.camera.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.burstpick.camera.data.MediaOrdering

/**
 * Gallery grid (plan.md M2).
 *
 * Ordering comes from [MediaOrdering], already newest-first, so the grid renders
 * the list as given. Paging is the repository's job — a 5,000-image gallery must
 * not hold every URI in memory, so [items] here is one window of the cursor.
 */
@Composable
fun GalleryScreen(
    items: List<MediaOrdering.Item>,
    onOpen: (MediaOrdering.Item) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = LazyListState(),
) {
    Column(modifier = modifier.fillMaxSize()) {
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No photos yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Bursts you keep are saved to Pictures/BurstPick",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    Card(
                        onClick = { onOpen(item) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        // Thumbnail decode lands with the Android adapter; the
                        // id and capture time are what the grid needs to page
                        // and order correctly.
                        Column(Modifier.padding(12.dp)) {
                            Text("#${item.id}", style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = java.time.Instant.ofEpochMilli(item.dateAdded * 1000)
                                    .atZone(java.time.ZoneId.systemDefault())
                                    .toLocalDate()
                                    .toString(),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
