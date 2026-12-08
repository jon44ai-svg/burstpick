package com.burstpick.camera.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.burstpick.camera.analysis.FrameScore
import com.burstpick.camera.review.ReviewState
import com.burstpick.camera.review.ScoredFrame
import com.burstpick.camera.ui.components.CheckIcon
import com.burstpick.camera.ui.components.CloseIcon
import com.burstpick.camera.ui.components.LocalImage
import com.burstpick.camera.ui.theme.BurstColors

/**
 * Burst review screen, modelled on the reference photo viewer.
 *
 * Layout: header (close / title / count), the focused frame large, a horizontal
 * thumbnail strip for the batch, then the action row. The reference's Share /
 * Edit / Delete bar becomes Keep / Discard here, because this screen's job is
 * choosing frames rather than acting on one.
 *
 * Rank order comes from [ReviewState] already sorted, so this file never re-sorts
 * — otherwise the Best badge and the strip position could disagree.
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
    focusedIndex: Int? = null,
) {
    val frames = state.frames
    // Default focus is the Best frame: that is the one the user most likely wants
    // to inspect first.
    val focus = focusedIndex ?: state.bestFrameIndex ?: frames.firstOrNull()?.score?.frameIndex

    Column(modifier = modifier.fillMaxSize().background(BurstColors.Ink)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(28.dp).clickable(onClick = onDiscard)) {
                CloseIcon(color = BurstColors.TextPrimary, modifier = Modifier.fillMaxSize())
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Burst",
                    style = MaterialTheme.typography.titleMedium,
                    color = BurstColors.TextPrimary,
                )
                Text(
                    text = "${state.selectedCount} of ${frames.size} kept",
                    style = MaterialTheme.typography.labelSmall,
                    color = BurstColors.TextSecondary,
                )
            }
            // Symmetric spacer keeps the title optically centred.
            Spacer(Modifier.width(28.dp))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val focused = frames.firstOrNull { it.score.frameIndex == focus }
            if (focused == null) {
                Text(
                    text = "No frames in this batch",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BurstColors.TextSecondary,
                )
            } else {
                FramePreview(
                    frame = focused,
                    isBest = focused.score.frameIndex == state.bestFrameIndex,
                    isKept = focused.score.frameIndex in state.selected,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (frames.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                items(frames, key = { it.score.frameIndex }) { frame ->
                    Thumbnail(
                        frame = frame,
                        rank = frames.indexOf(frame) + 1,
                        isBest = frame.score.frameIndex == state.bestFrameIndex,
                        isKept = frame.score.frameIndex in state.selected,
                        isFocused = frame.score.frameIndex == focus,
                        onClick = { onToggle(frame.score.frameIndex) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onClearSelection, enabled = frames.isNotEmpty()) {
                Text("None", color = BurstColors.TextSecondary)
            }
            TextButton(onClick = onSelectAll, enabled = frames.isNotEmpty()) {
                Text("All", color = BurstColors.TextSecondary)
            }
            Spacer(Modifier.weight(1f))
            // Save is the primary action: amber fill with ink text, matching the
            // reference's active-state treatment.
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(if (state.canSave) BurstColors.Accent else BurstColors.SurfaceRaised)
                    .clickable(enabled = state.canSave, onClick = onSave)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "Keep ${state.selectedCount}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state.canSave) BurstColors.Ink else BurstColors.TextDisabled,
                )
            }
        }
    }
}

/** Large preview of the focused frame. */
@Composable
private fun FramePreview(
    frame: ScoredFrame,
    isBest: Boolean,
    isKept: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(BurstColors.Surface),
        contentAlignment = Alignment.Center,
    ) {
        // The frame itself, decoded from the batch cache.
        LocalImage(
            source = frame.path,
            contentDescription = "Frame ${frame.score.frameIndex + 1}",
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
            maxPixels = 900_000,
            fallbackText = "#${frame.score.frameIndex + 1}",
        )

        // Metric readout sits over the photo in a scrim band, as in the reference
        // where capture metadata is legible against the image.
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(BurstColors.Ink.copy(alpha = 0.62f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = "#${frame.score.frameIndex + 1}",
                style = MaterialTheme.typography.labelLarge,
                color = BurstColors.TextPrimary,
            )
            Text(
                text = frame.score.summaryLine(),
                style = MaterialTheme.typography.labelSmall,
                color = BurstColors.TextSecondary,
                textAlign = TextAlign.Start,
            )
        }

        if (isBest) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(BurstColors.Accent)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "BEST",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = BurstColors.Ink,
                )
            }
        }

        if (isKept) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(BurstColors.Accent),
                contentAlignment = Alignment.Center,
            ) {
                CheckIcon(color = BurstColors.Ink, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** One thumbnail: kept state, rank, Best marker, focus ring. */
@Composable
private fun Thumbnail(
    frame: ScoredFrame,
    rank: Int,
    isBest: Boolean,
    isKept: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(62.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isKept) BurstColors.SurfaceRaised else BurstColors.Surface)
            .border(
                width = when {
                    isFocused || isKept -> 2.dp
                    else -> 1.dp
                },
                color = when {
                    isFocused -> BurstColors.TextPrimary
                    isKept -> BurstColors.Accent
                    else -> BurstColors.Divider
                },
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // Thumbnail: sampled small, since a 15-frame strip at full resolution
        // would allocate hundreds of MB.
        LocalImage(
            source = frame.path,
            contentDescription = "Frame $rank",
            modifier = Modifier.fillMaxSize(),
            maxPixels = 20_000,
        )
        if (!isKept) {
            // Dim discarded frames so the strip reads at a glance, the way the
            // reference's unselected thumbnails recede.
            Box(Modifier.fillMaxSize().background(BurstColors.Ink.copy(alpha = 0.55f)))
        }
        Text(
            text = "$rank",
            style = MaterialTheme.typography.labelMedium,
            color = if (isKept) BurstColors.TextPrimary else BurstColors.TextSecondary,
        )
        if (isBest) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(BurstColors.Accent),
            )
        }
    }
}

/** One-line metric summary for the preview. */
private fun FrameScore.summaryLine(): String {
    val sharp = "Sharp ${(sharpness * 100).toInt()}"
    val expo = "Expo ${(exposure * 100).toInt()}"
    return if (hasFace) {
        "$sharp · $expo · Smile ${((smile ?: 0f) * 100).toInt()}%"
    } else {
        "$sharp · $expo · no face"
    }
}
