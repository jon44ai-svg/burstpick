package com.burstpick.camera.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Camera-app palette, taken from the reference screenshots.
 *
 * The app is dark-first: a viewfinder is a photo, and a light chrome around it
 * would fight the image and blow out the user's night vision. The single accent
 * is amber — it is the only saturated colour that stays legible on both a bright
 * sky and a dark room, which is why every camera app converges on it.
 */
object BurstColors {
    /** True black chrome so OLED panels do not glow around the preview. */
    val Ink = Color(0xFF000000)

    /** Elevated surfaces: pills, chips, bottom bars. */
    val Surface = Color(0xFF1C1C1E)
    val SurfaceRaised = Color(0xFF2A2A2C)

    /** Hairline separation on dark; never a full grey border. */
    val Divider = Color(0xFF3A3A3C)

    /** The accent: active mode, active zoom, HDR-on. */
    val Accent = Color(0xFFFFC107)
    val AccentPressed = Color(0xFFFFD54F)

    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB0B0B4)
    val TextDisabled = Color(0xFF6E6E73)

    /** Shutter: pure white disc, like the reference. */
    val Shutter = Color(0xFFFFFFFF)
    val ShutterRing = Color(0x66FFFFFF)
}

private val DarkColors = darkColorScheme(
    primary = BurstColors.Accent,
    onPrimary = BurstColors.Ink,
    secondary = BurstColors.Accent,
    background = BurstColors.Ink,
    onBackground = BurstColors.TextPrimary,
    surface = BurstColors.Surface,
    onSurface = BurstColors.TextPrimary,
    surfaceVariant = BurstColors.SurfaceRaised,
    onSurfaceVariant = BurstColors.TextSecondary,
    outline = BurstColors.Divider,
    error = Color(0xFFFF453A),
)

/**
 * Light scheme is only used by the settings screen; the camera never renders in
 * light mode. Kept mapped to the same accent so nothing looks unrelated.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFFB8860B),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFFB8860B),
    surface = Color(0xFFF7F7F9),
    onSurface = Color(0xFF141416),
    surfaceVariant = Color(0xFFECECEF),
    onSurfaceVariant = Color(0xFF5A5A5F),
    outline = Color(0xFFC9C9CE),
)

/**
 * Type scale for a camera UI.
 *
 * Mode and ratio labels are uppercase with wide tracking so they read as
 * controls rather than body copy — matching the reference, where `PHOTO` and
 * `Full` are visually distinct from surrounding text.
 */
private val CameraTypography = Typography(
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        letterSpacing = 1.2.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 1.0.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.8.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 0.6.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        letterSpacing = 0.2.sp,
    ),
)

@Composable
fun BurstPickTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        // The camera experience is designed dark; light mode only affects
        // secondary screens, so system preference is respected but the camera
        // surface paints its own Ink background regardless.
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = CameraTypography,
        content = content,
    )
}
