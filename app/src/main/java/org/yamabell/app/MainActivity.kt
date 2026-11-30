package org.yamabell.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.yamabell.core.Melody
import org.yamabell.core.MelodyStyle
import org.yamabell.core.Mode
import org.yamabell.core.RunState
import org.yamabell.core.TimerStyle

class MainActivity : AppCompatActivity() {
    private val store by lazy { BearStore(applicationContext) }
    private var preview: BellAudio? = null
    private var startFromPermission = false

    private val notification = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (startFromPermission && Control.state.status != RunState.RUNNING) Control.send(this, BellAction.TOGGLE)
        startFromPermission = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        setContent {
            val state by Control.states.collectAsStateWithLifecycle()
            val dark = when (state.settings.theme) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.Transparent.toArgb())
                else SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
                enableEdgeToEdge(style, style)
            }
            LaunchedEffect(state.status) {
                if (state.status == RunState.STARTING || state.status == RunState.RUNNING) {
                    preview?.close()
                    preview = null
                }
            }
            YamaTheme(dark) {
                Dashboard(state, store, ::primary, ::previewSound, ::enableNotifications)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        tileStart()
    }

    override fun onPostResume() {
        super.onPostResume()
        Control.updateRoute()
        tileStart()
    }

    private fun tileStart() {
        if (!intent.getBooleanExtra(BellTile.EXTRA_TILE_START, false)) return
        intent.removeExtra(BellTile.EXTRA_TILE_START)
        if (Control.state.status != RunState.RUNNING) Control.send(this, BellAction.TOGGLE)
    }

    private fun primary() {
        Control.updateRoute()
        val status = Control.state.status
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        if (status != RunState.RUNNING && status != RunState.STARTING && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("asked_notification", false)) {
            prefs.edit().putBoolean("asked_notification", true).apply()
            startFromPermission = true
            notification.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else Control.send(this, BellAction.TOGGLE)
    }

    private fun enableNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            startFromPermission = false
            notification.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    internal fun previewSound(tone: Tone, rate: Float) {
        Control.updateRoute()
        if (Control.state.status == RunState.STARTING) return
        if (Control.previewInService(tone, rate)) return
        val bank = preview ?: BellAudio(this).also { preview = it }
        bank.play(tone, Control.state.settings.volume / 100f * .75f, rate)
    }

    override fun onStop() {
        preview?.close()
        preview = null
        super.onStop()
    }
}

private enum class Page(val title: Int) {
    BELL(R.string.bell_tab), SOUNDS(R.string.sounds_tab), REPORTS(R.string.history_tab), SETTINGS(R.string.settings_tab)
}

@Composable
internal fun YamaTheme(dark: Boolean, screen: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(
        primary = Color(0xFFE6C581), onPrimary = Color(0xFF222D24),
        secondaryContainer = Color(0xFF354C40), onSecondaryContainer = Color(0xFFF6E8CA),
        background = Color(0xFF152720), onBackground = Color(0xFFF4EBDA),
        surface = Color(0xFF1D3128), onSurface = Color(0xFFF4EBDA), onSurfaceVariant = Color(0xFFCBD8CB),
        surfaceVariant = Color(0xFF30463D), outline = Color(0xFF738B7D),
    ) else lightColorScheme(
        primary = Color(0xFF264A3D), onPrimary = Color(0xFFFFF8E8),
        secondaryContainer = Color(0xFFE2EADA), onSecondaryContainer = Color(0xFF273C32),
        background = Color(0xFFF6F1E7), onBackground = Color(0xFF20382E),
        surface = Color(0xFFFFFBF1), onSurface = Color(0xFF20382E), onSurfaceVariant = Color(0xFF526357),
        surfaceVariant = Color(0xFFE5EBDF), outline = Color(0xFF7B8A7C),
    )
    MaterialTheme(colorScheme = colors, content = screen)
}

@Composable
private fun Dashboard(
    state: BellState, store: BearStore, primary: () -> Unit, preview: (Tone, Float) -> Unit, notifications: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(Page.BELL) }
    BackHandler(page != Page.BELL) { page = Page.BELL }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 23.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold)
                if (page == Page.BELL) StatusPill(state)
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                for (tab in Page.entries) {
                    NavigationBarItem(
                        selected = page == tab, onClick = { page = tab },
                        icon = { NavMark(tab.ordinal) },
                        label = { Text(stringResource(tab.title), maxLines = 1) },
                    )
                }
            }
        },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 596.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 22.dp, end = 22.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (page) {
                    Page.BELL -> BellPage(state, primary, preview)
                    Page.SOUNDS -> TonesPage(state.settings, preview)
                    Page.REPORTS -> HistoryPage(store)
                    Page.SETTINGS -> SettingsPage(state.settings, notifications)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(state: BellState) {
    Surface(shape = RoundedCornerShape(100.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(stringResource(state.statusLabel()), Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun BellPage(state: BellState, primary: () -> Unit, preview: (Tone, Float) -> Unit) {
    val context = LocalContext.current
    val settings = state.settings
    val scope = rememberCoroutineScope()
    var previewJob by remember { mutableStateOf<Job?>(null) }
    var remaining by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.restingUntil) {
        while (state.restingUntil > 0) {
            remaining = (state.restingUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0) / 1000
            delay(1000)
        }
    }

    BellStage(settings.tone) {
        previewJob?.cancel()
        preview(settings.tone, 1f)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = primary, enabled = state.status != RunState.STARTING,
            modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)) {
            Text(stringResource(state.primaryLabel()), fontWeight = FontWeight.Bold)
        }
        if (state.status != RunState.STOPPED) {
            OutlinedButton(onClick = { Control.send(context, BellAction.STOP) },
                modifier = Modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)) {
                Text(stringResource(R.string.stop))
            }
        }
    }
    if (state.restingUntil > 0L) {
        Text(stringResource(R.string.rest_remaining, "%d:%02d".format(remaining / 60, remaining % 60)),
            style = MaterialTheme.typography.bodyMedium)
    }
    state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    val routeMessage = when {
        state.muted -> R.string.media_muted
        state.route == SoundRoute.HEADPHONES -> R.string.headphones
        state.route == SoundRoute.EXTERNAL -> R.string.external_route
        else -> null
    }
    routeMessage?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }

    Choices(Mode.entries.map { stringResource(it.label()) }, settings.mode.ordinal) {
        Control.change { setting -> setting.copy(mode = Mode.entries[it]) }
    }
    if (settings.mode == Mode.MELODY) {
        Choices(listOf(R.string.fixed_melody, R.string.motion_melody, R.string.generated_melody).map { stringResource(it) },
            settings.melody.ordinal) { Control.change { config -> config.copy(melody = MelodyStyle.entries[it]) } }
        TextButton(onClick = {
            previewJob?.cancel()
            previewJob = scope.launch {
                for (note in Melody().phrase(settings.melody)) {
                    preview(settings.tone, note.rate)
                    delay((note.beats * 340).toLong())
                }
            }
        }) { Text(stringResource(R.string.preview_phrase)) }
    }
    if (settings.respondsToMovement) {
        SectionLabel(R.string.sensitivity)
        Choices(listOf(R.string.low, R.string.medium, R.string.high).map { stringResource(it) }, settings.sensitivity) {
            Control.change { config -> config.copy(sensitivity = it) }
        }
    } else {
        NumberSlider(R.string.interval, settings.interval, 1..120, { stringResource(R.string.seconds, it) }) {
            Control.change { config -> config.copy(interval = it) }
        }
    }
    NumberSlider(R.string.volume, settings.volume, 0..100, { stringResource(R.string.percent, it) }) {
        Control.change { config -> config.copy(volume = it) }
    }
    if (state.status == RunState.RUNNING && state.restingUntil == 0L) {
        OutlinedButton(onClick = { Control.send(context, BellAction.REST) },
            modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.rest_five)) }
    }
}

@Composable
private fun TonesPage(settings: BellSettings, preview: (Tone, Float) -> Unit) {
    SectionLabel(R.string.sounds_tab)
    for (tone in Tone.entries) {
        Surface(
            shape = RoundedCornerShape(15.dp),
            color = if (settings.tone == tone) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 9.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = settings.tone == tone, onClick = { Control.change { it.copy(tone = tone) } })
                Text(stringResource(tone.title), modifier = Modifier.weight(1f))
                TextButton(onClick = { preview(tone, 1f) }) {
                    Text(stringResource(R.string.sound_preview))
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(settings: BellSettings, notifications: () -> Unit) {
    SectionLabel(R.string.timer_style)
    Choices(listOf(R.string.fixed, R.string.jitter, R.string.random).map { stringResource(it) }, settings.timer.ordinal) {
        Control.change { config -> config.copy(timer = TimerStyle.entries[it]) }
    }
    Choices(listOf(R.string.single, R.string.burst).map { stringResource(it) }, if (settings.burst) 1 else 0) {
        Control.change { config -> config.copy(burst = it == 1) }
    }
    SectionLabel(R.string.fallback)
    val fallbackValues = listOf(0, 15, 30, 60)
    Choices(fallbackValues.map { if (it == 0) stringResource(R.string.off) else stringResource(R.string.seconds, it) },
        fallbackValues.indexOf(settings.fallback)) {
        Control.change { config -> config.copy(fallback = fallbackValues[it]) }
    }
    HorizontalDivider()
    SectionLabel(R.string.language)
    val tags = listOf("", "ja", "zh-CN", "en")
    Choices(listOf(R.string.system, R.string.japanese, R.string.chinese, R.string.english).map { stringResource(it) },
        tags.indexOf(AppCompatDelegate.getApplicationLocales().toLanguageTags())) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags[it]))
    }
    SectionLabel(R.string.style)
    Choices(listOf(R.string.system, R.string.light, R.string.dark).map { stringResource(it) }, settings.theme) {
        Control.change { config -> config.copy(theme = it) }
    }
    if (Build.VERSION.SDK_INT >= 33) OutlinedButton(onClick = notifications) {
        Text(stringResource(R.string.notification_on))
    }
    HorizontalDivider()
    Text(stringResource(R.string.widget_help))
    Text(stringResource(R.string.tile_help))
    Text(stringResource(R.string.use_notice), color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Choices(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        labels.forEachIndexed { index, label ->
            FilterChip(selected = selected == index, onClick = { onSelect(index) }, label = { Text(label) },
                modifier = Modifier.heightIn(min = 48.dp))
        }
    }
}

@Composable
internal fun SectionLabel(resource: Int) {
    Text(stringResource(resource), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun NumberSlider(label: Int, current: Int, range: IntRange, formatted: @Composable (Int) -> String, update: (Int) -> Unit) {
    var progress by remember(current) { mutableFloatStateOf(current.toFloat()) }
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            SectionLabel(label)
            Text(formatted(progress.toInt()), style = MaterialTheme.typography.labelLarge)
        }
        Slider(value = progress, onValueChange = { progress = it },
            onValueChangeFinished = { update(progress.toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat())
    }
}
