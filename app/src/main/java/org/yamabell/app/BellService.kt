package org.yamabell.app

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import org.yamabell.core.Clapper
import org.yamabell.core.Melody
import org.yamabell.core.Mode
import org.yamabell.core.MotionInput
import org.yamabell.core.RunState
import org.yamabell.core.intervalMillis

class BellService : Service(), SensorEventListener {
    private val handler = Handler(Looper.getMainLooper())
    private val clapper = Clapper()
    private val motion = MotionInput()
    private val melody = Melody()
    private lateinit var sensors: SensorManager
    private var sounds: BellAudio? = null
    private var wake: PowerManager.WakeLock? = null
    private var lastSample = 0L
    private var lastHit = 0L
    private var scheduledGeneration = 0
    private var startId = 0

    private val renewWake = object : Runnable {
        override fun run() {
            if (Control.state.status != RunState.RUNNING) return
            holdWake()
        }
    }

    private val bellTimer = object : Runnable {
        override fun run() {
            val settings = Control.state.settings
            if (!active() || settings.respondsToMovement) return
            val elapsed = if (settings.mode == Mode.MELODY) phrase(settings.tone) else {
                ring(1f)
                if (settings.burst) repeat(2) { index -> schedule(210L * (index + 1)) { ring(.8f) } }
                0L
            }
            scheduleTimer(elapsed)
        }
    }

    private val fallback = object : Runnable {
        override fun run() {
            val timeout = Control.state.settings.fallback * 1000L
            if (!active() || timeout == 0L) return
            val remaining = timeout - (SystemClock.elapsedRealtime() - lastHit)
            if (remaining > 0) handler.postDelayed(this, remaining)
            else {
                ring(.77f)
                lastHit = SystemClock.elapsedRealtime()
                handler.postDelayed(this, timeout)
            }
        }
    }

    private val endRest = Runnable { resumeFromRest() }

    override fun onCreate() {
        super.onCreate()
        sensors = getSystemService(SensorManager::class.java)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        this.startId = startId
        if (intent?.action != Control.START) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }

        val token = intent.getLongExtra(Control.SESSION, 0L)
        try {
            ServiceCompat.startForeground(this, BellNotifications.ID,
                BellNotifications.make(this, Control.state), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } catch (_: RuntimeException) {
            Control.failStart(token)
            stopSelfResult(startId)
            return START_NOT_STICKY
        }

        if (!Control.acceptStart(this, token)) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        try {
            sounds = BellAudio(this) { tone ->
                if (tone == Control.state.settings.tone) finish(RunState.INTERRUPTED, R.string.audio_failed)
            }
            holdWake()
            configure()
        } catch (_: RuntimeException) {
            finish(RunState.INTERRUPTED, R.string.audio_failed)
        }
        return START_NOT_STICKY
    }

    fun settingsChanged(before: BellSettings, after: BellSettings) {
        if (active() && (before.mode != after.mode || before.melody != after.melody ||
                before.interval != after.interval || before.timer != after.timer ||
                before.fallback != after.fallback || before.burst != after.burst)) configure()
    }

    fun pause() {
        if (Control.state.restingUntil > 0) resumeFromRest() else finish(RunState.PAUSED)
    }

    fun stop() = finish(RunState.STOPPED)

    fun restFiveMinutes() {
        if (!active()) return
        quiet()
        Control.setRest(SystemClock.elapsedRealtime() + REST_MILLIS)
        handler.postDelayed(endRest, REST_MILLIS)
    }

    fun preview(tone: Tone, pitch: Float) = ring(1f, tone, pitch)

    private fun resumeFromRest() {
        if (Control.state.restingUntil == 0L) return
        handler.removeCallbacks(endRest)
        Control.setRest(0L)
        configure()
    }

    private fun active(): Boolean = Control.state.status == RunState.RUNNING && Control.state.restingUntil == 0L

    private fun configure() {
        quiet()
        val settings = Control.state.settings
        if (!active()) return
        if (!settings.respondsToMovement) {
            handler.postDelayed(bellTimer, 180L)
            return
        }

        val sensor = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensor == null || !sensors.registerListener(this, sensor, 25_000, handler)) {
            finish(RunState.INTERRUPTED, R.string.no_sensor)
            return
        }
        sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sensors.registerListener(this, it, 40_000, handler) }
        lastHit = SystemClock.elapsedRealtime()
        if (settings.fallback > 0) handler.postDelayed(fallback, settings.fallback * 1000L)
    }

    private fun quiet() {
        handler.removeCallbacks(bellTimer)
        handler.removeCallbacks(fallback)
        scheduledGeneration++
        sensors.unregisterListener(this)
        sounds?.silence()
        lastSample = 0L
        clapper.reset()
        motion.reset()
        melody.reset()
    }

    private fun scheduleTimer(after: Long) {
        val settings = Control.state.settings
        handler.postDelayed(bellTimer, after + intervalMillis(settings.interval, settings.timer))
    }

    private fun schedule(after: Long, action: () -> Unit) {
        val generation = scheduledGeneration
        handler.postDelayed({ if (generation == scheduledGeneration && active()) action() }, after)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!active()) return
        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            motion.rotation(event.values[0], event.values[1], event.values[2])
            return
        }
        if (event.sensor.type != Sensor.TYPE_LINEAR_ACCELERATION && event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val dt = if (lastSample == 0L) .025 else (event.timestamp - lastSample) / 1e9
        lastSample = event.timestamp
        val settings = Control.state.settings
        val hit = motion.drive(event.values, dt, event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION, clapper,
            SENSITIVITY[settings.sensitivity]) ?: return
        lastHit = SystemClock.elapsedRealtime()
        val pitch = if (settings.mode == Mode.MELODY) melody.nextNote(lastHit).rate else hit.pitch
        ring(hit.intensity, pitch = pitch)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun ring(intensity: Float, tone: Tone = Control.state.settings.tone, pitch: Float = 1f) {
        sounds?.play(tone, Control.state.settings.volume / 100f * intensity * .75f, pitch)
    }

    private fun phrase(tone: Tone): Long {
        val notes = melody.phrase(Control.state.settings.melody)
        var delay = 0L
        for (note in notes) {
            schedule(delay) { ring(.85f, tone, note.rate) }
            delay += (note.beats * 340).toLong()
        }
        return delay
    }

    private fun holdWake() {
        val lock = wake ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "YamaBell:ActivePlayback")
            .apply { setReferenceCounted(false); wake = this }
        lock.acquire(12 * 60_000L)
        handler.removeCallbacks(renewWake)
        handler.postDelayed(renewWake, 6 * 60_000L)
    }

    private fun cleanup() {
        handler.removeCallbacksAndMessages(null)
        quiet()
        wake?.let { if (it.isHeld) it.release() }
        wake = null
        sounds?.close()
        sounds = null
    }

    private fun finish(status: RunState, error: Int? = null) {
        cleanup()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        Control.detached(this, status, error)
        stopSelfResult(startId)
    }

    override fun onDestroy() {
        cleanup()
        Control.detached(this, RunState.INTERRUPTED)
        super.onDestroy()
    }

    private companion object {
        val SENSITIVITY = doubleArrayOf(.65, 1.0, 1.6)
        const val REST_MILLIS = 5 * 60_000L
    }
}
