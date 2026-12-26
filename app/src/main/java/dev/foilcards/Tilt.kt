package dev.foilcards

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2

/**
 * Follows how the phone has moved since [recenter], so that the light can stay still in the room.
 * [onMove] gets the lean to the right and to the top, about -1..1, and the turn on the screen's plane
 * in radians.
 */
class Tilt(context: Context, private val onMove: (Float, Float, Float) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    // The first one uses no compass, so metal nearby can't disturb it.
    private val sensor = listOf(
        Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
    ).firstNotNullOfOrNull(sensors::getDefaultSensor)

    private val now = FloatArray(9)
    private var start: FloatArray? = null

    fun start() {
        recenter()
        sensor?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() = sensors.unregisterListener(this)

    /** Makes the way the phone is held now the neutral position. */
    fun recenter() { start = null }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(now, event.values)
        val from = start ?: now.copyOf().also { start = it }
        val move = movement(from, now)
        onMove(move[0], move[1], move[2])
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** Lean to the right, lean to the top and turn between two rotation matrices (phone to room, row by row). */
fun movement(from: FloatArray, now: FloatArray): FloatArray {
    // Column c of the starting pose, seen from the phone as it is now.
    fun seen(row: Int, c: Int) = now[row] * from[c] + now[3 + row] * from[3 + c] + now[6 + row] * from[6 + c]
    return floatArrayOf(
        (seen(0, 2) * RANGE).coerceIn(-1f, 1f),
        (seen(1, 2) * RANGE).coerceIn(-1f, 1f),
        atan2(seen(1, 0) - seen(0, 1), seen(0, 0) + seen(1, 1)),
    )
}

/** Full effect at about 25 degrees of lean. */
private const val RANGE = 2.4f
