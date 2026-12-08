package com.burstpick.camera

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.burstpick.camera.ui.BurstPickApp
import com.burstpick.camera.ui.theme.BurstPickTheme

/**
 * Single activity (plan.md §4.1: "Single-activity Compose UI").
 *
 * All navigation happens inside [BurstPickApp]; this class owns nothing but the
 * window and the theme.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BurstPickTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    BurstPickApp()
                }
            }
        }
    }
}
