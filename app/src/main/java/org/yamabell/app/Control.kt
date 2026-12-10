package org.yamabell.app

import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.TileService
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.yamabell.core.MelodyStyle
import org.yamabell.core.Mode
import org.yamabell.core.RunState
import org.yamabell.core.TimerStyle

enum class Tone(val raw: Int, @param:StringRes val title: Int) {
    BRASS(R.raw.brass, R.string.brass),
    COW(R.raw.cow, R.string.cow),
    BRIGHT(R.raw.bright, R.string.bright),
    CHIME(R.raw.chime, R.string.chime),
    RETRO(R.raw.retro, R.string.retro);
}

data class BellSettings(
    val mode: Mode = Mode.MOTION,
    val tone: Tone = Tone.BRASS,
    val volume: Int = 70,
    val sensitivity: Int = 1,
    val interval: Int = 5,
    val timer: TimerStyle = TimerStyle.JITTER,
    val burst: Boolean = false,
    val fallback: Int = 0,
    val melody: MelodyStyle = MelodyStyle.MOTION,
    val theme: Int = 0,
) {
    val respondsToMovement get() = mode == Mode.MOTION || mode == Mode.MELODY && melody == MelodyStyle.MOTION
}

enum class SoundRoute { HEADPHONES, EXTERNAL, DEVICE }
enum class BellAction { TOGGLE, STOP, MODE, TONE, LOUDER, QUIETER, INTERVAL, REST }

data class BellState(
    val status: RunState = RunState.STOPPED,
    val settings: BellSettings = BellSettings(),
    val route: SoundRoute = SoundRoute.DEVICE,
    val muted: Boolean = false,
    val mediaVolume: Int = 0,
    @param:StringRes val error: Int? = null,
    val restingUntil: Long = 0,
    val runningSince: Long = 0,
)

class YamaBellApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Control.initialize(this)
    }
}

internal val bellAttributes: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
    .build()

object Control {
    const val START = "org.yamabell.app.START"
    const val COMMAND = "org.yamabell.app.COMMAND"
    const val SESSION = "session"
    private lateinit var app: Context
    private val mutable = MutableStateFlow(BellState())
    val states = mutable.asStateFlow()
    val state get() = mutable.value
    private var generation = 0L
    private var service: BellService? = null
    private val prefs get() = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private lateinit var audioManager: AudioManager

    fun initialize(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val initial = when {
            prefs.getBoolean("paused", false) -> RunState.PAUSED
            prefs.getBoolean("active", false) -> RunState.INTERRUPTED
            else -> RunState.STOPPED
        }
        val defaultTimer = if (prefs.getBoolean("jitter", true)) TimerStyle.JITTER else TimerStyle.FIXED
        val settings = BellSettings(
            mode = Mode.entries.getOrElse(prefs.getInt("mode", 0)) { Mode.MOTION },
            tone = Tone.entries.getOrElse(prefs.getInt("tone", 0)) { Tone.BRASS },
            volume = prefs.getInt("volume", 70).coerceIn(0, 100),
            sensitivity = prefs.getInt("sensitivity", 1).coerceIn(0, 2),
            interval = prefs.getInt("interval", 5).coerceIn(1, 120),
            timer = TimerStyle.entries.getOrElse(prefs.getInt("timer_style", defaultTimer.ordinal)) { defaultTimer },
            burst = prefs.getBoolean("burst", false),
            fallback = prefs.getInt("fallback", 0).coerceIn(0, 120),
            melody = MelodyStyle.entries.getOrElse(prefs.getInt("melody_style", 1)) { MelodyStyle.MOTION },
            theme = prefs.getInt("theme", 0).coerceIn(0, 2),
        )
        mutable.value = BellState(initial, settings)
        audioManager = app.getSystemService(AudioManager::class.java)
        updateRoute()
        audioManager.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = updateRoute()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = updateRoute()
        }, android.os.Handler(android.os.Looper.getMainLooper()))
    }

    fun updateRoute() {
        val devices = if (Build.VERSION.SDK_INT >= 33) {
            runCatching { audioManager.getAudioDevicesForAttributes(bellAttributes) }.getOrNull()
        } else null
        val outputs = devices ?: audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        val route = when {
            outputs.any { it.type in headphones } -> SoundRoute.HEADPHONES
            outputs.any { it.type in external } -> SoundRoute.EXTERNAL
            else -> SoundRoute.DEVICE
        }
        mutable.value = state.copy(route = route)
        updateMediaVolume()
    }

    fun updateMediaVolume() {
        val stream = AudioManager.STREAM_MUSIC
        val level = if (audioManager.isStreamMute(stream)) 0 else audioManager.getStreamVolume(stream)
        val maximum = audioManager.getStreamMaxVolume(stream).coerceAtLeast(1)
        mutable.value = state.copy(muted = level == 0, mediaVolume = ((100 * level) / maximum).coerceIn(0, 100))
    }

    fun change(transform: (BellSettings) -> BellSettings) {
        val before = state.settings
        val settings = transform(before)
        if (before == settings) return
        prefs.edit().putInt("mode", settings.mode.ordinal).putInt("tone", settings.tone.ordinal)
            .putInt("volume", settings.volume).putInt("sensitivity", settings.sensitivity)
            .putInt("interval", settings.interval).putInt("timer_style", settings.timer.ordinal)
            .putBoolean("burst", settings.burst).putInt("fallback", settings.fallback)
            .putInt("melody_style", settings.melody.ordinal).putInt("theme", settings.theme).apply()
        mutable.value = state.copy(settings = settings)
        service?.settingsChanged(before, settings)
        refresh()
    }

    fun send(context: Context, action: BellAction, widgetId: Int? = null) {
        when (action) {
            BellAction.TOGGLE -> when (state.status) {
                RunState.RUNNING -> service?.pause()
                RunState.STARTING -> Unit
                else -> {
                    val intent = Intent(context, BellService::class.java).setAction(START)
                        .putExtra(SESSION, ++generation)
                    mutable.value = state.copy(status = RunState.STARTING, error = null)
                    refresh()
                    try {
                        ContextCompat.startForegroundService(context, intent)
                    } catch (_: IllegalStateException) {
                        setStatus(RunState.INTERRUPTED, R.string.start_failed)
                    } catch (_: SecurityException) {
                        setStatus(RunState.INTERRUPTED, R.string.start_failed)
                    }
                }
            }
            BellAction.STOP -> {
                generation++
                service?.stop() ?: setStatus(RunState.STOPPED)
            }
            BellAction.MODE -> change { it.copy(mode = Mode.entries[(it.mode.ordinal + 1) % Mode.entries.size]) }
            BellAction.TONE -> {
                val mask = if (widgetId == null) -1 else WidgetPreferences.toneMask(app, widgetId)
                val choices = Tone.entries.filter { tone -> mask and (1 shl tone.ordinal) != 0 }
                if (choices.isEmpty()) return
                change {
                    val selected = choices.getOrNull((choices.indexOf(it.tone) + 1) % choices.size) ?: it.tone
                    it.copy(tone = selected)
                }
            }
            BellAction.LOUDER -> change { it.copy(volume = (it.volume + 10).coerceAtMost(100)) }
            BellAction.QUIETER -> change { it.copy(volume = (it.volume - 10).coerceAtLeast(0)) }
            BellAction.INTERVAL -> change {
                if (it.settingsInterval) {
                    it.copy(interval = intervalPresets.firstOrNull { seconds -> seconds > it.interval } ?: intervalPresets.first())
                } else {
                    it.copy(sensitivity = (it.sensitivity + 1) % 3)
                }
            }
            BellAction.REST -> service?.restFiveMinutes()
        }
    }

    private val BellSettings.settingsInterval get() = !respondsToMovement
    private val intervalPresets = listOf(3, 5, 10, 20, 30, 60)

    fun acceptStart(instance: BellService, token: Long): Boolean {
        if (token != generation || state.status != RunState.STARTING) return false
        service = instance
        setStatus(RunState.RUNNING)
        return true
    }

    fun failStart(token: Long) {
        if (token == generation) setStatus(RunState.INTERRUPTED, R.string.start_failed)
    }

    fun detached(instance: BellService, status: RunState, @StringRes error: Int? = null) {
        if (service !== instance) return
        service = null
        setStatus(status, error)
    }

    fun previewInService(tone: Tone, pitch: Float): Boolean {
        val running = service ?: return false
        running.preview(tone, pitch)
        return true
    }

    fun setRest(until: Long) {
        mutable.value = state.copy(restingUntil = until)
        refresh()
    }

    private fun setStatus(status: RunState, @StringRes error: Int? = null) {
        prefs.edit().putBoolean("active", status == RunState.RUNNING || status == RunState.INTERRUPTED)
            .putBoolean("paused", status == RunState.PAUSED).apply()
        mutable.value = state.copy(status = status, error = error, restingUntil = 0,
            runningSince = if (status == RunState.RUNNING) SystemClock.elapsedRealtime() else 0)
        refresh()
    }

    fun refresh() {
        BellWidget.updateAll(app)
        TileService.requestListeningState(app, ComponentName(app, BellTile::class.java))
        BellNotifications.update(app, state)
    }

    fun pending(context: Context, action: BellAction, widgetId: Int? = null): PendingIntent {
        val intent = Intent(context, BellWidget::class.java).setAction(COMMAND)
            .setData(Uri.parse("yamabell://control/${widgetId ?: "notification"}/${action.name}"))
            .putExtra("action", action.name)
        if (widgetId != null) intent.putExtra("widget_id", widgetId)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private val headphones = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID)
    private val external = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_HDMI)
}

internal fun languageContext(context: Context) = ContextCompat.getContextForLanguage(context)

@StringRes internal fun Mode.label() = when (this) {
    Mode.MOTION -> R.string.motion
    Mode.TIMER -> R.string.timer
    Mode.MELODY -> R.string.melody
}

@StringRes internal fun BellState.statusLabel() = when {
    restingUntil > 0 -> R.string.resting
    status == RunState.RUNNING -> R.string.running
    status == RunState.STARTING -> R.string.starting
    status == RunState.PAUSED -> R.string.paused
    status == RunState.INTERRUPTED -> R.string.interrupted
    else -> R.string.stopped
}

@StringRes internal fun BellState.primaryLabel() = when {
    restingUntil > 0 -> R.string.resume
    status == RunState.RUNNING -> R.string.pause
    status == RunState.PAUSED -> R.string.resume
    status == RunState.STARTING -> R.string.starting
    else -> R.string.start
}
