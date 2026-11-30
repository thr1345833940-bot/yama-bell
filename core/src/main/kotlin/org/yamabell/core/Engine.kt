package org.yamabell.core

import kotlin.math.*
import kotlin.random.Random

enum class Mode { MOTION, TIMER, MELODY }
enum class RunState { STOPPED, RUNNING, PAUSED, INTERRUPTED }
enum class Command { START, PAUSE, RESUME, STOP, INTERRUPT }
fun transition(state: RunState, command: Command): RunState = when(command) {
    Command.START -> RunState.RUNNING
    Command.PAUSE -> if (state == RunState.RUNNING) RunState.PAUSED else state
    Command.RESUME -> if (state == RunState.PAUSED) RunState.RUNNING else state
    Command.STOP -> RunState.STOPPED
    Command.INTERRUPT -> if (state == RunState.RUNNING || state == RunState.PAUSED) RunState.INTERRUPTED else state
}
data class Hit(val intensity: Float, val pitch: Float)
/** Three orthogonal clapper axes. Input is linear acceleration in m/s².
 * Semi-implicit Euler, damped spring and restitution at fixed bell walls.
 * This is a simplified relative motion model, not a calibrated real bell. */
class Clapper(private val random: Random = Random.Default) {
    private val x = DoubleArray(3)
    private val v = DoubleArray(3)
    private var lastHit = -10.0
    private var time = 0.0
    fun reset() { x.fill(0.0); v.fill(0.0); lastHit = -10.0; time = 0.0 }
    fun step(ax: Double, ay: Double, az: Double, seconds: Double, sensitivity: Double = 1.0): Hit? {
        if (!listOf(ax,ay,az,seconds,sensitivity).all { it.isFinite() } || seconds <= 0) return null
        val dt = seconds.coerceAtMost(0.08)
        val steps = ceil(dt / 0.005).toInt(); val h = dt/steps
        val a = doubleArrayOf(ax,ay,az); var strongest = 0.0
        repeat(steps) {
            time += h
            for (i in 0..2) {
                v[i] += (-115*x[i] - 9*v[i] - a[i].coerceIn(-40.0,40.0)*sensitivity.coerceIn(.5,2.0))*h
                x[i] += v[i]*h
                if (abs(x[i]) > 0.022) {
                    val speed = abs(v[i]); x[i] = sign(x[i])*0.022; v[i] *= -0.32
                    if (speed > 0.14 && time-lastHit >= 0.115) strongest = max(strongest,speed)
                }
            }
            if (strongest > 0.0) lastHit = time
        }
        return if (strongest > 0) Hit((sqrt(strongest/1.4)*.85).coerceIn(.12,1.0).toFloat(), (0.97+random.nextDouble()*.06).toFloat()) else null
    }
}
class Melody {
    private var index = 0
    // Original short pentatonic phrase, MIDI offsets from C.
    private val notes = intArrayOf(0,2,4,7,9,7,4,2,0,4,7,4)
    fun nextRate(): Float = 2.0.pow(notes[index++ % notes.size]/12.0).toFloat()
    fun reset() { index = 0 }
}
fun intervalMillis(baseSeconds: Int, jitter: Boolean, random: Random = Random.Default): Long =
    (baseSeconds.coerceIn(1,120)*1000L*(if(jitter) random.nextDouble(.75,1.25) else 1.0)).toLong()
