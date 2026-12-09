package com.burstpick.camera.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Camera chrome glyphs, backed by `material-icons-extended`.
 *
 * Thin named wrappers rather than bare `Icons.Filled.*` at each call site: the
 * camera screens read as intent ("grid toggle") instead of icon-class names, and
 * there is one place to swap a glyph that reads badly at 24dp without touching
 * every screen.
 *
 * Signatures match the previous hand-drawn Canvas versions, so call sites did not
 * move when the backing changed.
 */
@Composable
fun FlashOffIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(Icons.Filled.FlashOff, contentDescription = "Flash off", tint = color, modifier = modifier)
}

@Composable
fun FlashOnIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(Icons.Filled.FlashOn, contentDescription = "Flash on", tint = color, modifier = modifier)
}

@Composable
fun GridIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(Icons.Filled.GridOn, contentDescription = "Composition grid", tint = color, modifier = modifier)
}

@Composable
fun SettingsGearIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = color, modifier = modifier)
}

@Composable
fun CloseIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(Icons.Filled.Close, contentDescription = "Close", tint = color, modifier = modifier)
}

@Composable
fun FlipCameraIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch camera", tint = color, modifier = modifier)
}

@Composable
fun ChevronRightIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = color, modifier = modifier)
}

@Composable
fun CheckIcon(color: Color, modifier: Modifier = Modifier) {
    Icon(Icons.Filled.Check, contentDescription = "Kept", tint = color, modifier = modifier)
}
