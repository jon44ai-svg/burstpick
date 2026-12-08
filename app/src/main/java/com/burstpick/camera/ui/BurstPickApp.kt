package com.burstpick.camera.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.burstpick.camera.data.BurstSettings
import com.burstpick.camera.data.BurstSettingsCodec
import com.burstpick.camera.data.MediaOrdering
import com.burstpick.camera.navigation.Destination
import com.burstpick.camera.navigation.NavGraph
import com.burstpick.camera.review.ReviewState
import com.burstpick.camera.ui.camera.CameraScreen
import com.burstpick.camera.ui.dev.SettingsScreen
import com.burstpick.camera.ui.gallery.GalleryScreen
import com.burstpick.camera.ui.review.ReviewScreen

/**
 * Single-activity host (plan.md §4.2: `navigation/NavHost`).
 *
 * A plain state-based switch rather than navigation-compose: the graph has no
 * deep links and only one parameterised destination, so that dependency would be
 * more machinery than the plan needs. Swapping it in later is local to this file.
 */
@Composable
fun BurstPickApp(modifier: Modifier = Modifier) {
    var current by remember { mutableStateOf<Destination>(Destination.Camera) }
    var settings by remember { mutableStateOf(BurstSettings()) }
    var jsonText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    val galleryItems = remember { emptyList<MediaOrdering.Item>() }
    val review = remember { ReviewState.from(emptyList()) }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            NavigationBar {
                NavGraph.primary.forEach { destination ->
                    val label = primaryLabel(destination)
                    NavigationBarItem(
                        selected = current == destination,
                        onClick = { current = destination },
                        icon = { Text(label.take(1)) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        val content = Modifier.padding(innerPadding)
        // `Review` is a data class, so its branch needs `is`.
        when (val destination = current) {
            Destination.Camera -> CameraScreen(modifier = content)

            Destination.Gallery -> GalleryScreen(
                items = galleryItems,
                onOpen = { current = Destination.Review(it.id.toString()) },
                modifier = content,
            )

            Destination.Settings -> SettingsScreen(
                settings = settings,
                jsonText = jsonText,
                importError = importError,
                onSettingsChange = { settings = it },
                onJsonTextChange = { jsonText = it },
                onImport = { importError = null },
                onExport = { jsonText = BurstSettingsCodec.encode(settings) },
                modifier = content,
            )

            Destination.DevMode -> SettingsScreen(
                settings = settings,
                jsonText = jsonText,
                importError = importError,
                onSettingsChange = { settings = it },
                onJsonTextChange = { jsonText = it },
                onImport = { importError = null },
                onExport = { jsonText = BurstSettingsCodec.encode(settings) },
                modifier = content,
            )

            is Destination.Review -> ReviewScreen(
                state = review,
                onToggle = {},
                onSelectAll = {},
                onClearSelection = {},
                onSave = { current = Destination.Camera },
                onDiscard = { current = Destination.Camera },
                modifier = content,
            )
        }
    }
}

private fun primaryLabel(destination: Destination): String = when (destination) {
    Destination.Camera -> "Camera"
    Destination.Gallery -> "Gallery"
    Destination.Settings -> "Settings"
    Destination.DevMode -> "Dev"
    is Destination.Review -> "Review"
}
