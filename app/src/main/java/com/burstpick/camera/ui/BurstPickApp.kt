package com.burstpick.camera.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.burstpick.camera.camera.BurstSession
import com.burstpick.camera.data.BurstSettings
import com.burstpick.camera.data.BurstSettingsCodec
import com.burstpick.camera.data.GalleryRepository
import com.burstpick.camera.data.MediaOrdering
import com.burstpick.camera.data.BurstRecord
import com.burstpick.camera.data.MediaStoreRepo
import com.burstpick.camera.data.SavePlan
import com.burstpick.camera.navigation.Destination
import com.burstpick.camera.review.ReviewReducer
import com.burstpick.camera.review.ReviewState
import com.burstpick.camera.review.ScoredFrame
import com.burstpick.camera.ui.camera.CameraScreen
import com.burstpick.camera.ui.camera.rememberGalleryPermission
import com.burstpick.camera.ui.dev.SettingsScreen
import com.burstpick.camera.ui.gallery.GalleryScreen
import com.burstpick.camera.ui.review.ReviewScreen
import com.burstpick.camera.ui.theme.BurstColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App host: camera → review → save → gallery.
 *
 * The camera owns the whole window — no bottom navigation — because the reference
 * design is a full-bleed viewfinder with its own chrome. Gallery and settings are
 * reached from that chrome and carry a minimal back header. Review is a step
 * inside the capture flow, not a tab.
 */
@Composable
fun BurstPickApp(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var current by remember { mutableStateOf<Destination>(Destination.Camera) }
    var settings by remember { mutableStateOf(BurstSettings()) }
    var jsonText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }

    var galleryItems by remember { mutableStateOf<List<MediaOrdering.Item>>(emptyList()) }
    var review by remember { mutableStateOf(ReviewState.from(emptyList())) }
    var activeBatchId by remember { mutableStateOf("") }
    var activeBatchDir by remember { mutableStateOf<java.io.File?>(null) }
    var focusedReviewIndex by remember { mutableStateOf<Int?>(null) }

    val galleryRepo = remember { GalleryRepository(context.contentResolver) }
    val mediaStore = remember { MediaStoreRepo(context.contentResolver) }
    // App-private storage, not cache: the archive is the only thing left pointing
    // at a burst's ranking once its frames have been copied out and the cache
    // directory is deleted.
    val archiveStore = remember {
        com.burstpick.camera.data.BurstArchiveStore(
            java.io.File(context.filesDir, "bursts/index.json"),
        )
    }

    suspend fun refreshGallery() {
        galleryItems = withContext(Dispatchers.IO) { galleryRepo.queryPage(limit = 60, offset = 0) }
    }

    LaunchedEffect(current) {
        if (current == Destination.Gallery) refreshGallery()
    }

    Scaffold(
        modifier = modifier,
        containerColor = BurstColors.Ink,
    ) { innerPadding ->
        val content = Modifier.padding(innerPadding)
        when (current) {
            // Full-bleed: the screen draws its own chrome over the preview.
            Destination.Camera -> CameraScreen(
                settings = settings,
                onBurstComplete = { outcome: BurstSession.Outcome ->
                    val analysis = outcome.analysis
                    if (analysis != null) {
                        // Paths are index-aligned with report.frames; ranking is
                        // already applied, so nothing is re-sorted here.
                        val frames = analysis.report.frames.mapIndexed { index, score ->
                            ScoredFrame(score = score, path = analysis.rankedPaths[index])
                        }
                        review = ReviewState.from(frames)
                        activeBatchId = outcome.batchId
                        activeBatchDir = analysis.rankedPaths.firstOrNull()
                            ?.let { java.io.File(it).parentFile }
                        focusedReviewIndex = analysis.report.bestFrameIndex
                        current = Destination.Review(outcome.batchId)
                    }
                },
                onOpenSettings = { current = Destination.Settings },
                onOpenGallery = { current = Destination.Gallery },
                modifier = content,
            )

            Destination.Gallery -> {
                // Gallery access is a separate, softer permission: refusing it
                // must not block the camera, so it is asked for on arrival here.
                val (canReadPhotos, requestPhotos) = rememberGalleryPermission()
                LaunchedEffect(canReadPhotos) {
                    if (canReadPhotos) refreshGallery() else requestPhotos()
                }
                Column {
                    SimpleTopBar(
                        title = "BurstPick",
                        onBack = { current = Destination.Camera },
                        // The in-app roll shows only this app's frames, so the route
                        // to everything else must be explicit rather than implied.
                        trailing = {
                            TextButton(onClick = { openSystemGallery(context) }) {
                                Text("All photos", color = BurstColors.Accent)
                            }
                        },
                    )
                    if (canReadPhotos) {
                        GalleryScreen(
                            items = galleryItems,
                            // Tapping a tile shares it: the in-app roll is a
                            // camera roll, and getting a frame out is the action
                            // people reach for first.
                            onOpen = { item ->
                                com.burstpick.camera.ui.gallery.shareFrame(
                                    context,
                                    item.id,
                                    "",
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        GalleryNeedsAccess(
                            onRequest = requestPhotos,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Destination.Settings, Destination.DevMode -> Column {
                SimpleTopBar(title = "Settings", onBack = { current = Destination.Camera })
                SettingsScreen(
                    settings = settings,
                    jsonText = jsonText,
                    importError = importError,
                    onSettingsChange = { settings = it },
                    onJsonTextChange = { jsonText = it },
                    onImport = {
                        // A real decode: a bad blob surfaces its error and leaves
                        // the current settings untouched.
                        val result = BurstSettingsCodec.decode(jsonText)
                        if (result.settings != null) {
                            settings = result.settings
                            importError = null
                        } else {
                            importError = result.error
                        }
                    },
                    onExport = { jsonText = BurstSettingsCodec.encode(settings) },
                    modifier = Modifier.weight(1f),
                )
            }

            is Destination.Review -> ReviewScreen(
                state = review,
                focusedIndex = focusedReviewIndex,
                onToggle = { index ->
                    // Tapping a thumbnail focuses it as well as toggling it,
                    // matching the reference where the strip drives the big view.
                    focusedReviewIndex = index
                    review = ReviewReducer.toggle(review, index)
                },
                onSelectAll = { review = ReviewReducer.selectAll(review) },
                onClearSelection = { review = ReviewReducer.clearSelection(review) },
                onSave = {
                    val kept = review.framesToSave
                    val plan = SavePlan.forKeptFrames(
                        kept = kept.map { it.score.frameIndex to it.path },
                        batchId = activeBatchId,
                    )
                    val targetDir = activeBatchDir
                    // Snapshot the ranking before the review state is cleared: the
                    // archive is what makes the burst reachable after its cache is
                    // deleted.
                    val record = BurstRecord(
                        batchId = activeBatchId,
                        createdAt = System.currentTimeMillis(),
                        rankedFrameIndices = review.frames.map { it.score.frameIndex },
                        bestFrameIndex = review.bestFrameIndex,
                        keptFrameIndices = kept.map { it.score.frameIndex },
                        savedDisplayNames = plan.writes.map { it.displayName },
                    )
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) { mediaStore.saveAll(plan.writes) }
                        // Clear the cache only when every write succeeded; a
                        // partial failure keeps the frames for a retry.
                        if (SavePlan.canClearCache(plan.writes.size, saved)) {
                            withContext(Dispatchers.IO) { targetDir?.deleteRecursively() }
                            Toast.makeText(context, "Saved $saved", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(
                                context,
                                "Saved $saved of ${plan.writes.size} — frames kept",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                        // Recorded even on a partial save: the frames that did land
                        // are in the gallery and their ranking should not be lost.
                        if (saved > 0) {
                            withContext(Dispatchers.IO) { archiveStore.add(record) }
                        }
                        review = ReviewState.from(emptyList())
                        focusedReviewIndex = null
                        activeBatchDir = null
                        current = Destination.Gallery
                    }
                },
                onDiscard = {
                    val dir = activeBatchDir
                    scope.launch {
                        withContext(Dispatchers.IO) { dir?.deleteRecursively() }
                        review = ReviewState.from(emptyList())
                        focusedReviewIndex = null
                        activeBatchDir = null
                        current = Destination.Camera
                    }
                },
                modifier = content,
            )
        }
    }
}

/** Shown when photo access is refused: the camera still works, the gallery does not. */
@Composable
private fun GalleryNeedsAccess(onRequest: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Gallery access needed",
            style = MaterialTheme.typography.titleMedium,
            color = BurstColors.TextPrimary,
        )
        Text(
            text = "Allow photo access to see saved frames.",
            style = MaterialTheme.typography.bodySmall,
            color = BurstColors.TextSecondary,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        TextButton(onClick = onRequest) {
            Text("Allow photos", color = BurstColors.Accent)
        }
    }
}

/** Minimal back header for secondary screens. */
@Composable
private fun SimpleTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BurstColors.Ink)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack) {
            Text("Back", color = BurstColors.Accent)
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = BurstColors.TextPrimary,
            modifier = Modifier.padding(end = 12.dp),
        )
        trailing?.invoke()
    }
}

/**
 * Opens the device's own gallery app.
 *
 * The in-app roll is deliberately scoped to BurstPick's directory, so this is the
 * only route to the rest of the user's photos. `ACTION_VIEW` on the MediaStore
 * collection lets the system pick whichever gallery app the user prefers, rather
 * than this app trying to be one.
 */
private fun openSystemGallery(context: android.content.Context) {
    val intent = android.content.Intent(
        android.content.Intent.ACTION_VIEW,
        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    // A device with no gallery app must not crash the camera.
    runCatching { context.startActivity(intent) }
}
