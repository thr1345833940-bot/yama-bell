package org.yamabell.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

enum class Mode { MOTION, TIMER, MELODY }
enum class RunState { STOPPED, STARTING, RUNNING, PAUSED, INTERRUPTED }
enum class TimerStyle { FIXED, JITTER, RANDOM }
enum class MelodyStyle { FIXED, MOTION, GENERATED }

data class Hit(val intensity: Float, val pitch: Float)

/** Damped spring driven by linear acceleration, with a spherical collision wall. */
class Clapper(private val random: Random = Random.Default) {
    private val displacement = DoubleArray(3)
    private val velocity = DoubleArray(3)
    private val drive = DoubleArray(3)
    private var timeSinceHit = 1.0
    val lean: Float get() = (displacement[0] / WALL).toFloat().coerceIn(-1f, 1f)

    fun reset() {
        displacement.fill(0.0)
        velocity.fill(0.0)
        timeSinceHit = 1.0
    }

    fun step(ax: Double, ay: Double, az: Double, seconds: Double, sensitivity: Double = 1.0): Hit? {
        if (!ax.isFinite() || !ay.isFinite() || !az.isFinite() ||
            !seconds.isFinite() || !sensitivity.isFinite() || seconds <= 0) return null
        if (seconds > .3) reset()
        val dt = seconds.coerceAtMost(.08)
        val steps = ceil(dt / .005).toInt()
        val h = dt / steps
        val gain = sensitivity.coerceIn(.5, 2.0)
        drive[0] = ax.coerceIn(-40.0, 40.0) * gain
        drive[1] = ay.coerceIn(-40.0, 40.0) * gain
        drive[2] = az.coerceIn(-40.0, 40.0) * gain
        var strongest = 0.0

        repeat(steps) {
            timeSinceHit += h
            var squaredRadius = 0.0
            for (axis in 0..2) {
                velocity[axis] += (-115 * displacement[axis] - 9 * velocity[axis] - drive[axis]) * h
                displacement[axis] += velocity[axis] * h
                squaredRadius += displacement[axis] * displacement[axis]
            }
            if (squaredRadius > WALL * WALL) {
                val scale = WALL / sqrt(squaredRadius)
                for (axis in 0..2) displacement[axis] *= scale
                val outward = displacement.indices.sumOf { displacement[it] * velocity[it] } / WALL
                if (outward > 0) {
                    for (axis in 0..2) velocity[axis] -= 1.32 * outward * displacement[axis] / WALL
                    if (outward > .14 && timeSinceHit >= .13) {
                        strongest = max(strongest, outward)
                        timeSinceHit = 0.0
                    }
                }
            }
        }

        return if (strongest == 0.0) null else Hit(
            intensity = (sqrt(strongest / 1.4) * .85).coerceIn(.15, 1.0).toFloat(),
            pitch = (.97 + random.nextDouble() * .06).toFloat(),
        )
    }

    private companion object { const val WALL = .022 }
}

/** Gyroscope contribution approximates a lever arm inside the bell. */
class MotionInput {
    private val gravity = DoubleArray(3)
    private val spin = DoubleArray(3)
    private var calibrated = false

    fun reset() {
        gravity.fill(0.0)
        spin.fill(0.0)
        calibrated = false
    }

    fun rotation(x: Float, y: Float, z: Float) {
        spin[0] = x.toDouble()
        spin[1] = y.toDouble()
        spin[2] = z.toDouble()
    }

    fun drive(values: FloatArray, dt: Double, linear: Boolean, clapper: Clapper, gain: Double): Hit? {
        if (!linear && (!calibrated || dt > .3)) {
            for (i in 0..2) gravity[i] = values[i].toDouble()
            calibrated = true
            clapper.reset()
            return null
        }
        if (!linear) {
            val mix = dt.coerceAtLeast(0.0) / (.36 + dt.coerceAtLeast(0.0))
            for (i in 0..2) gravity[i] += mix * (values[i] - gravity[i])
        }
        return clapper.step(
            values[0] - gravity[0] + spin[1] * .17,
            values[1] - gravity[1] - spin[0] * .17,
            values[2] - gravity[2] + spin[2] * .08,
            dt, gain,
        )
    }
}

data class Note(val semitones: Int, val beats: Double = 1.0) {
    val rate: Float get() = 2.0.pow(semitones / 12.0).toFloat()
}

class Melody(private val random: Random = Random.Default) {
    private var index = 0
    private var lastNoteAt = Long.MIN_VALUE

    fun nextNote(nowMs: Long): Note {
        if (lastNoteAt != Long.MIN_VALUE && nowMs - lastNoteAt > 12_000) index = 0
        lastNoteAt = nowMs
        val note = walkingPhrase[index]
        index = (index + 1) % walkingPhrase.size
        return note
    }

    fun phrase(style: MelodyStyle): List<Note> = when (style) {
        MelodyStyle.FIXED, MelodyStyle.MOTION -> walkingPhrase
        MelodyStyle.GENERATED -> {
            val chord = listOf(0, 4, 7, 9)
            val first = chord.random(random)
            listOf(Note(0), Note(first, .5), Note(7, .5), Note(chord.random(random)),
                Note(9), Note(7, .5), Note(4, .5), Note(0, 2.0))
        }
    }

    fun reset() {
        index = 0
        lastNoteAt = Long.MIN_VALUE
    }

    private val walkingPhrase = listOf(Note(0), Note(2), Note(4), Note(7), Note(9, 1.5),
        Note(7, .5), Note(4), Note(2), Note(0, 2.0))
}

fun intervalMillis(baseSeconds: Int, style: TimerStyle, random: Random = Random.Default): Long {
    val factor = when (style) {
        TimerStyle.FIXED -> 1.0
        TimerStyle.JITTER -> random.nextDouble(.8, 1.2)
        TimerStyle.RANDOM -> random.nextDouble(.55, 1.55)
    }
    return (baseSeconds.coerceIn(1, 120) * 1000 * factor).toLong().coerceAtLeast(500)
}

data class DistanceMatch(val kind: Kind, val approximateKm: Int?) {
    enum class Kind { WITHIN, OVERLAPS, UNBOUNDED }
}

fun distanceMatch(distanceMeters: Double, deviceError: Float?, reportError: Int?, radiusMeters: Int): DistanceMatch? {
    val availableError = (deviceError ?: 0f) + (reportError ?: 0)
    if (distanceMeters - availableError > radiusMeters) return null
    if (deviceError == null || reportError == null) return DistanceMatch(DistanceMatch.Kind.UNBOUNDED, null)
    val match = if (distanceMeters + availableError <= radiusMeters) DistanceMatch.Kind.WITHIN else DistanceMatch.Kind.OVERLAPS
    val roundedKm = kotlin.math.round(distanceMeters / 1000.0).toInt()
    return DistanceMatch(match, roundedKm.takeIf { availableError <= 1000 })
}
