package com.musicplayer.core.playback

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt
import kotlinx.coroutines.awaitCancellation

/** Liga o acelerômetro ao [ShakeDetector]. O detector é mantido entre faixas para o intervalo de descanso valer. */
internal class ShakeSensor(context: Context) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val detector = ShakeDetector()

    /** Escuta até a corrotina ser cancelada. Chamar na thread principal; [onShake] também chega nela. */
    suspend fun listen(onShake: () -> Unit) {
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values
                val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
                if (detector.onSample(g, event.timestamp / 1_000_000)) onShake()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        try {
            awaitCancellation()
        } finally {
            manager.unregisterListener(listener)
        }
    }
}
