package org.yamabell.app

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.yamabell.core.Melody
import org.yamabell.core.MelodyStyle
import org.yamabell.core.Mode
import org.yamabell.core.RunState
import org.yamabell.core.TimerStyle

@Composable
internal fun BellPage(state: BellState, preview: (Tone, Float) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val settings = state.settings
    val scope = rememberCoroutineScope()
    var toneSheet by rememberSaveable { mutableStateOf(false) }
    var previewJob by remember { mutableStateOf<Job?>(null) }
    var clock by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(lifecycle, state.runningSince) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                Control.updateMediaVolume()
                if (state.runningSince > 0) clock = SystemClock.elapsedRealtime()
                delay(1000)
            }
        }
    }

    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BellStage(settings.tone) {
                previewJob?.cancel()
                preview(settings.tone, 1f)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.tone), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                ActionButton(stringResource(settings.tone.title), { toneSheet = true }, Modifier.fillMaxWidth())
                Text(stringResource(R.string.preview), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (toneSheet) ToneSheet(settings.tone, { tone ->
        previewJob?.cancel()
        Control.change { it.copy(tone = tone) }
        toneSheet = false
    }, { tone ->
        previewJob?.cancel()
        preview(tone, 1f)
    }, { toneSheet = false })

    Column(verticalArrangement = Arrangement.spacedBy(ControlSpacing)) {
        SectionLabel(R.string.mode_heading)
        Choices(Mode.entries.map { stringResource(it.label()) }, settings.mode.ordinal) {
            Control.change { config -> config.copy(mode = Mode.entries[it]) }
        }
        Text(stringResource(when (settings.mode) {
            Mode.MOTION -> R.string.motion_help
            Mode.TIMER -> R.string.timer_help
            Mode.MELODY -> R.string.melody_help
        }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Panel {
        if (settings.mode == Mode.MELODY) {
            SectionLabel(R.string.melody_style)
            Choices(listOf(R.string.fixed_melody, R.string.motion_melody, R.string.generated_melody).map { stringResource(it) },
                settings.melody.ordinal) { Control.change { config -> config.copy(melody = MelodyStyle.entries[it]) } }
            TextAction(stringResource(R.string.preview_phrase), {
                previewJob?.cancel()
                previewJob = scope.launch {
                    for (note in Melody().phrase(settings.melody)) {
                        preview(settings.tone, note.rate)
                        delay((note.beats * 340).toLong())
                    }
                }
            })
        }
        if (settings.respondsToMovement) {
            SectionLabel(R.string.sensitivity)
            Choices(listOf(R.string.low, R.string.medium, R.string.high).map { stringResource(it) }, settings.sensitivity) {
                Control.change { config -> config.copy(sensitivity = it) }
            }
            Text(stringResource(R.string.fallback), style = MaterialTheme.typography.titleSmall)
            val fallbacks = listOf(0, 15, 30, 60)
            Choices(fallbacks.map { if (it == 0) stringResource(R.string.off) else stringResource(R.string.seconds, it) },
                fallbacks.indexOf(settings.fallback), maxColumns = 4) {
                Control.change { config -> config.copy(fallback = fallbacks[it]) }
            }
        } else {
            NumberSlider(R.string.interval, settings.interval, 1..120, { stringResource(R.string.seconds, it) }) {
                Control.change { config -> config.copy(interval = it) }
            }
            Text(stringResource(R.string.timer_style), style = MaterialTheme.typography.titleSmall)
            Choices(listOf(R.string.fixed, R.string.jitter, R.string.random).map { stringResource(it) }, settings.timer.ordinal) {
                Control.change { config -> config.copy(timer = TimerStyle.entries[it]) }
            }
            if (settings.mode == Mode.TIMER) {
                Choices(listOf(R.string.single, R.string.burst).map { stringResource(it) }, if (settings.burst) 1 else 0,
                    maxColumns = 2) { Control.change { config -> config.copy(burst = it == 1) } }
            }
        }
    }

    Panel {
        NumberSlider(R.string.volume, settings.volume, 0..100, { stringResource(R.string.percent, it) }) {
            Control.change { config -> config.copy(volume = it) }
        }
        Text(stringResource(R.string.media_volume, state.mediaVolume), style = MaterialTheme.typography.bodySmall)
        if (settings.volume == 0) Text(stringResource(R.string.bell_volume_zero), style = MaterialTheme.typography.bodySmall)
        when (state.route) {
            SoundRoute.HEADPHONES -> Text(stringResource(R.string.headphones), style = MaterialTheme.typography.bodySmall)
            SoundRoute.EXTERNAL -> Text(stringResource(R.string.external_route), style = MaterialTheme.typography.bodySmall)
            SoundRoute.DEVICE -> Unit
        }
    }

    state.error?.let { Notice(stringResource(it), warning = true) }
    if (state.status == RunState.RUNNING) {
        Column {
            if (state.runningSince > 0) {
                val duration = elapsed((clock - state.runningSince).coerceAtLeast(0L))
                Text(stringResource(R.string.running_details, stringResource(settings.mode.label()), duration),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.restingUntil > 0L) {
                Text(stringResource(R.string.rest_remaining, elapsed((state.restingUntil - clock).coerceAtLeast(0L))),
                    style = MaterialTheme.typography.bodySmall)
                TextAction(stringResource(R.string.resume), { Control.send(context, BellAction.TOGGLE) })
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(ControlSpacing)) {
                    TextAction(stringResource(R.string.pause), { Control.send(context, BellAction.TOGGLE) }, Modifier.weight(1f))
                    TextAction(stringResource(R.string.rest_five), { Control.send(context, BellAction.REST) }, Modifier.weight(1f))
                }
            }
        }
    } else if (state.status == RunState.PAUSED || state.status == RunState.INTERRUPTED) {
        TextAction(stringResource(R.string.stop_bell), { Control.send(context, BellAction.STOP) })
    }
}

@Composable
internal fun BellFooter(state: BellState, primary: () -> Unit) {
    val context = LocalContext.current
    var settingsUnavailable by remember { mutableStateOf(false) }
    val stop = state.status == RunState.RUNNING
    val label = when (state.status) {
        RunState.RUNNING -> stringResource(R.string.stop_bell)
        RunState.STARTING -> stringResource(R.string.starting)
        RunState.PAUSED -> stringResource(R.string.resume)
        else -> stringResource(when (state.settings.mode) {
            Mode.MOTION -> R.string.start_motion
            Mode.TIMER -> R.string.start_timer
            Mode.MELODY -> R.string.start_melody
        })
    }
    Column(Modifier.widthIn(max = 596.dp).fillMaxWidth().padding(horizontal = PagePadding, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (state.muted) {
            Notice(stringResource(if (settingsUnavailable) R.string.media_volume_keys else R.string.media_silent),
                warning = true,
                action = if (settingsUnavailable) null else stringResource(R.string.media_settings) to {
                    settingsUnavailable = !context.openSystemSettings(Settings.ACTION_SOUND_SETTINGS)
                })
        }
        PrimaryAction(label, enabled = state.status != RunState.STARTING,
            onClick = { if (stop) Control.send(context, BellAction.STOP) else primary() })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToneSheet(selected: Tone, choose: (Tone) -> Unit, preview: (Tone) -> Unit, dismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = PagePadding, end = PagePadding, bottom = PagePadding)) {
            SectionLabel(R.string.tone)
            Column(Modifier.selectableGroup()) {
                for (tone in Tone.entries) {
                    Surface(color = if (tone == selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                        shape = PanelShape) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).heightIn(min = 48.dp)
                                .selectable(tone == selected, role = Role.RadioButton) { choose(tone) }.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                RadioButton(tone == selected, onClick = null)
                                Text(stringResource(tone.title), style = MaterialTheme.typography.bodyMedium)
                            }
                            TextAction(stringResource(R.string.sound_preview), { preview(tone) })
                        }
                    }
                }
            }
        }
    }
}

private fun elapsed(milliseconds: Long): String {
    val seconds = milliseconds / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
