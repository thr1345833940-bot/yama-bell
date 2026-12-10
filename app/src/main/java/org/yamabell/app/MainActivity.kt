package org.yamabell.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.yamabell.core.RunState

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

internal enum class Page(val title: Int) {
    REPORTS(R.string.history_tab), BELL(R.string.app_name), SETTINGS(R.string.settings_tab)
}

@Composable
internal fun YamaTheme(dark: Boolean, screen: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(
        primary = Color(0xFFE6C581), onPrimary = Color(0xFF222D24),
        secondaryContainer = Color(0xFF354C40), onSecondaryContainer = Color(0xFFF6E8CA),
        background = Color(0xFF152720), onBackground = Color(0xFFF4EBDA),
        surface = Color(0xFF1D3128), onSurface = Color(0xFFF4EBDA), onSurfaceVariant = Color(0xFFCBD8CB),
        surfaceVariant = Color(0xFF30463D), outline = Color(0xFF738B7D), outlineVariant = Color(0xFF566B5D),
    ) else lightColorScheme(
        primary = Color(0xFF264A3D), onPrimary = Color(0xFFFFF8E8),
        secondaryContainer = Color(0xFFE2EADA), onSecondaryContainer = Color(0xFF273C32),
        background = Color(0xFFF6F1E7), onBackground = Color(0xFF20382E),
        surface = Color(0xFFFFFBF1), onSurface = Color(0xFF20382E), onSurfaceVariant = Color(0xFF526357),
        surfaceVariant = Color(0xFFE5EBDF), outline = Color(0xFF7B8A7C), outlineVariant = Color(0xFFC1CBBF),
    )
    MaterialTheme(colorScheme = colors, typography = YamaTypography, content = screen)
}

@Composable
private fun Dashboard(
    state: BellState, store: BearStore, primary: () -> Unit, preview: (Tone, Float) -> Unit, notifications: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(Page.BELL) }
    val pages = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val updates = remember(store) { ReportUpdates(store) }
    BackHandler(page != Page.BELL) { page = Page.BELL }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.widthIn(max = 596.dp).fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ControlSpacing),
                ) {
                    Text(stringResource(page.title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    if (page == Page.BELL) {
                        Surface(shape = PanelShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(stringResource(state.statusLabel()), Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (page == Page.BELL) BellFooter(state, primary)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        for (tab in Page.entries) {
                            NavigationBarItem(
                                selected = page == tab,
                                onClick = { page = tab },
                                icon = {
                                    val running = tab == Page.BELL && state.status == RunState.RUNNING && state.restingUntil == 0L
                                    val description = stringResource(R.string.running)
                                    Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                                        NavMark(tab)
                                        if (running) Box(Modifier.align(Alignment.TopEnd).size(7.dp)
                                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                                            .semantics { contentDescription = description })
                                    }
                                },
                                label = {
                                    Text(stringResource(tab.title), maxLines = 2, textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelMedium)
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { insets ->
        pages.SaveableStateProvider(page.name) {
            Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 596.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(start = PagePadding, end = PagePadding, bottom = PagePadding),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (page) {
                        Page.BELL -> BellPage(state, preview)
                        Page.REPORTS -> HistoryPage(store, updates) { scope.launch { updates.refresh() } }
                        Page.SETTINGS -> SettingsPage(state.settings, notifications)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(settings: BellSettings, notifications: () -> Unit) {
    Panel {
        SectionLabel(R.string.language)
        val tags = listOf("", "ja", "zh-CN", "en")
        Choices(listOf(R.string.system, R.string.japanese, R.string.chinese, R.string.english).map { stringResource(it) },
            tags.indexOf(AppCompatDelegate.getApplicationLocales().toLanguageTags()), maxColumns = 2) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags[it]))
        }
        SectionLabel(R.string.style)
        Choices(listOf(R.string.system, R.string.light, R.string.dark).map { stringResource(it) }, settings.theme) {
            Control.change { config -> config.copy(theme = it) }
        }
    }
    Panel {
        SectionLabel(R.string.quick_controls)
        if (Build.VERSION.SDK_INT >= 33) {
            ActionButton(stringResource(R.string.notification_on), notifications, Modifier.fillMaxWidth())
        }
        Text(stringResource(R.string.widget_help), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.tile_help), style = MaterialTheme.typography.bodySmall)
    }
    Text(stringResource(R.string.use_notice), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
