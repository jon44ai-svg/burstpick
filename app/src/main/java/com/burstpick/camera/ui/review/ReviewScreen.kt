package com.burstpick.camera.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.burstpick.camera.review.ReviewState
import com.burstpick.camera.review.ScoredFrame

/**
 * Ranked review grid (plan.md M5).
 *
 * Renders rank order as given — [com.burstpick.camera.analysis.Scorer] already
 * sorted appended ties by recency, so the UI must not re-sort or the badges and
 * the grid could disagree.
 */
@Composable
fun ReviewScreen(
    state: ReviewState,
    onToggle: (Int) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${state.selectedCount} of ${state.frames.size} kept",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onSelectAll) { Text("All") }
                TextButton(onClick = onClearSelection) { Text("None") }
            }
        }

        if (state.frames.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No frames in this batch", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.frames, key = { it.score.frameIndex }) { frame ->
                    FrameTile(
                        frame = frame,
                        rank = state.frames.indexOf(frame) + 1,
                        isBest = frame.score.frameIndex == state.bestFrameIndex,
                        isKept = frame.score.frameIndex in state.selected,
                        onClick = { onToggle(frame.score.frameIndex) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                onClick = onDiscard,
                modifier = Modifier.weight(1f),
            ) { Text("Discard batch") }
            Button(
                onClick = onSave,
                enabled = state.canSave,
                modifier = Modifier.weight(1f),
            ) { Text("Save ${state.selectedCount}") }
        }
    }
}

/** One frame: thumbnail placeholder, rank number, Best badge, keep state. */
@Composable
private fun FrameTile(
    frame: ScoredFrame,
    rank: Int,
    isBest: Boolean,
    isKept: Boolean,
    onClick: () -> Unit,
) {
    Column {
        BadgedBox(
            badge = {
                if (isBest) {
                    Badge { Text("Best") }
                }
            },
        ) {
            Card(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // Thumbnail decoding lands with the Android adapter; the
                    // rank and metric badges are what carry the ranking.
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("#$rank", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "S ${(frame.score.sharpness * 100).toInt()}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Text(
                            text = if (frame.score.hasFace) "Face" else "No face",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
        FilterChip(
            selected = isKept,
            onClick = onClick,
            label = { Text(if (isKept) "Kept" else "Discarded") },
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
