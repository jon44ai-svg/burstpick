package com.burstpick.camera.ui.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.burstpick.camera.ui.theme.BurstColors

/**
 * Runtime permission state for the camera screen.
 *
 * The manifest declares CAMERA, but a declaration alone grants nothing: on API
 * 23+ the system shows no prompt until the app asks, so a fresh install reached
 * the viewfinder with an unbound camera and no explanation. This gate is what
 * actually asks.
 */
private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Wraps [content] so it only renders once CAMERA is granted.
 *
 * @param content receives nothing: the camera screen re-derives capability state
 *   from CameraX itself, so the gate does not need to hand it a permission flag.
 */
@Composable
fun CameraPermissionGate(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasCameraPermission(context)) }
    var asked by remember { mutableStateOf(false) }
    // Tri-state: whether the system will still show a prompt. After a permanent
    // denial the only route left is the app's settings page, and asking again
    // does nothing, so the UI must say so instead of looping.
    var permanentlyDenied by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        granted = isGranted
        asked = true
        // A denial plus no "should show rationale" means the user chose "don't
        // allow" twice, or the OS denied silently.
        permanentlyDenied = !isGranted && context is androidx.activity.ComponentActivity &&
            !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                context,
                Manifest.permission.CAMERA,
            )
    }

    if (granted) {
        content()
        return
    }

    // Ask once on first composition; re-entering the screen must not re-prompt,
    // or a rotation would nag the user.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!asked && !permanentlyDenied) launcher.launch(Manifest.permission.CAMERA)
    }

    Box(
        modifier = modifier.fillMaxSize().background(BurstColors.Ink),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Camera access needed",
                style = MaterialTheme.typography.titleMedium,
                color = BurstColors.TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (permanentlyDenied) {
                    "Camera access is turned off for BurstPick. Turn it on in Settings to take photos."
                } else {
                    "BurstPick needs the camera to capture a burst of frames."
                },
                style = MaterialTheme.typography.bodySmall,
                color = BurstColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            val openSettings = {
                val intent = android.content.Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", context.packageName, null),
                )
                context.startActivity(intent)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(BurstColors.Accent)
                    .clickable {
                        if (permanentlyDenied) openSettings() else launcher.launch(Manifest.permission.CAMERA)
                    }
                    .padding(horizontal = 28.dp, vertical = 12.dp),
            ) {
                Text(
                    text = if (permanentlyDenied) "Open settings" else "Allow camera",
                    style = MaterialTheme.typography.labelLarge,
                    color = BurstColors.Ink,
                )
            }
        }
    }
}

/**
 * Requests READ_MEDIA_IMAGES for the gallery.
 *
 * Deliberately separate from the camera gate: the plan's M2 requires the gallery
 * to stay usable when photo access is refused, so this is a soft ask that leaves
 * the camera fully functional on "don't allow".
 */
@Composable
fun rememberGalleryPermission(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    // READ_MEDIA_IMAGES only exists on API 33+; below that the legacy
    // READ_EXTERNAL_STORAGE covers it and on API 34+ partial access is allowed.
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permission) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted = it }
    return granted to { launcher.launch(permission) }
}
