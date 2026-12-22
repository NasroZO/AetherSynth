package com.antigravity.aether.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lifecycle-aware Android accelerometer tilt sensor controller with EMA smoothing
 * and manual XY override support for flat-surface or emulator play.
 */
class TiltSensorController(context: Context) : SensorEventListener {

    data class TiltVector(
        val x: Float = 0f, // [-1, 1] left/right roll
        val y: Float = 0f, // [-1, 1] forward/back pitch
        val sensorActive: Boolean = false
    )

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _tilt = MutableStateFlow(TiltVector())
    val tilt: StateFlow<TiltVector> = _tilt.asStateFlow()

    private var smoothX = 0f
    private var smoothY = 0f
    private var manualBiasX = 0f
    private var manualBiasY = 0f

    fun start() {
        val sensor = accelerometer ?: return
        sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    fun setManualBias(bx: Float, by: Float) {
        manualBiasX = bx.coerceIn(-1f, 1f)
        manualBiasY = by.coerceIn(-1f, 1f)
        _tilt.value = TiltVector(
            x = (smoothX + manualBiasX).coerceIn(-1f, 1f),
            y = (smoothY + manualBiasY).coerceIn(-1f, 1f),
            sensorActive = accelerometer != null
        )
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val e = event ?: return
        if (e.sensor.type != Sensor.TYPE_ACCELEROMETER) return

        // In portrait orientation: -values[0] tilts right (+x), values[1] tilts down (+y)
        val rawX = (-e.values[0] / 6.5f).coerceIn(-1f, 1f)
        val rawY = ((e.values[1] - 3.5f) / 6.5f).coerceIn(-1f, 1f)

        smoothX += (rawX - smoothX) * 0.14f
        smoothY += (rawY - smoothY) * 0.14f

        _tilt.value = TiltVector(
            x = (smoothX + manualBiasX).coerceIn(-1f, 1f),
            y = (smoothY + manualBiasY).coerceIn(-1f, 1f),
            sensorActive = true
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
