package com.burstpick.camera.ui.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.burstpick.camera.camera.HorizonLevel

/**
 * Reports the device roll in degrees while composed, or null when unavailable.
 *
 * Registered with `SENSOR_DELAY_UI` rather than `_GAME`: a level line does not
 * need 60 Hz, and a faster rate would burn battery for a guide the eye cannot
 * follow any faster.
 *
 * Devices without an accelerometer simply report null, so the level is hidden
 * rather than stuck at a made-up angle.
 */
@Composable
fun rememberHorizonRoll(): Float? {
    val context = LocalContext.current
    var roll by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (manager == null || sensor == null) {
            return@DisposableEffect onDispose { }
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                roll = HorizonLevel.rollDegrees(
                    event.values[0],
                    event.values[1],
                    event.values[2],
                )?.takeIf { !HorizonLevel.isBeyondUsefulRange(it) }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }
    return roll
}
