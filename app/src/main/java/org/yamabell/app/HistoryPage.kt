package org.yamabell.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationManagerCompat
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.yamabell.core.DistanceMatch
import kotlin.coroutines.resume

@Composable
internal fun HistoryPage(store: BearStore) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val language = if (locale.language == "zh" && locale.script != "Hant" && locale.country !in setOf("TW", "HK", "MO"))
        "zh-Hans" else locale.language
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var areas by remember { mutableStateOf(emptyList<Area>()) }
    var area by rememberSaveable { mutableStateOf("19") }
    var window by rememberSaveable { mutableStateOf(HistoryWindow.YEAR) }
    var position by remember { mutableStateOf<UserPosition?>(null) }
    var kept by remember { mutableStateOf(rememberedPosition(context)) }
    var usesLastPosition by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var updateRunning by remember { mutableStateOf(false) }
    var locationError by remember { mutableStateOf(false) }
    var readError by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf<Int?>(null) }
    var dataVersion by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<HistoryResult?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var radius by rememberSaveable { mutableIntStateOf(5) }
    var areaMenu by remember { mutableStateOf(false) }

    fun locate() {
        if (locating) return
        locating = true
        locationError = false
        scope.launch {
            try {
                val found = try { askApproximatePosition(context) } catch (_: SecurityException) { null }
                if (found != null) {
                    usesLastPosition = false
                    position = found
                    kept = found
                    keepPosition(context, found)
                } else locationError = true
            } finally {
                locating = false
            }
        }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) locate() else locationError = true
    }

    LaunchedEffect(language, revision) {
        try {
            areas = store.areas(language)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            readError = true
        }
    }
    LaunchedEffect(area, position, radius, window, language, revision) {
        try {
            result = store.query(area.takeIf { position == null }, position, radius, window, language)
            readError = false
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            readError = true
        }
    }

    SectionLabel(R.string.history_tab)
    Text(stringResource(R.string.data_overview), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalButton(
            enabled = !updateRunning,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            onClick = {
                updateRunning = true
                updateStatus = null
                scope.launch {
                    try {
                        val updated = store.update()
                        dataVersion = updated
                        updateStatus = if (updated == null) R.string.data_current else R.string.data_updated
                        if (updated != null) revision++
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        updateStatus = R.string.data_failed
                    } finally {
                        updateRunning = false
                    }
                }
            },
        ) {
            Text(stringResource(if (updateRunning) R.string.checking_data else R.string.check_data))
        }
        updateStatus?.let { status ->
            Text(if (status == R.string.data_updated) stringResource(status, dataVersion.orEmpty()) else stringResource(status))
        }
    }
    Box {
        OutlinedButton(onClick = { areaMenu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (position != null) stringResource(R.string.position)
            else areas.firstOrNull { it.code == area }?.title ?: stringResource(R.string.area_select))
        }
        DropdownMenu(expanded = areaMenu, onDismissRequest = { areaMenu = false }) {
            val ordered = areas.filter { it.code.length == 2 }.flatMap { parent ->
                listOf(parent) + areas.filter { it.parent == parent.code }
            }
            for (entry in ordered) {
                DropdownMenuItem(text = { Text(entry.title) }, onClick = {
                    area = entry.code
                    position = null
                    areaMenu = false
                }, contentPadding = PaddingValues(horizontal = if (entry.code.length == 2) 16.dp else 33.dp))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) locate()
            else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }, enabled = !locating, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text(stringResource(if (locating) R.string.locating else R.string.near_me))
        }
        kept?.let { last ->
            TextButton(onClick = { position = last; usesLastPosition = true; locationError = false }) {
                Text(stringResource(R.string.last_position))
            }
        }
    }
    if (locationError) Text(stringResource(R.string.location_unavailable), color = MaterialTheme.colorScheme.error)
    position?.let { location ->
        val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale).format(Date(location.recordedAt))
        val stale = System.currentTimeMillis() - location.recordedAt > 20 * 60_000L
        Text(stringResource(if (stale || usesLastPosition) R.string.location_old else R.string.location_time, time))
        val error = location.error
        Text(if (error == null) stringResource(R.string.location_accuracy_unknown)
        else stringResource(R.string.location_accuracy, stringResource(R.string.km, (error / 1000).toInt().coerceAtLeast(1))))
        val radii = listOf(3, 5, 10, 20)
        SectionLabel(R.string.radius)
        Choices(radii.map { stringResource(R.string.km, it) }, radii.indexOf(radius)) { radius = radii[it] }
    }
    val periods = listOf(R.string.week, R.string.month, R.string.year, R.string.five_years, R.string.ten_years, R.string.all_time)
    Choices(periods.map { stringResource(it) }, window.ordinal) { window = HistoryWindow.entries[it] }

    if (readError) Text(stringResource(R.string.data_read_failed), color = MaterialTheme.colorScheme.error)
    result?.let { history ->
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(stringResource(R.string.report_count, history.count), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text(stringResource(when (history.coverage) {
                    "partial" -> R.string.coverage_partial
                    "none" -> R.string.coverage_none
                    else -> R.string.coverage_unknown
                }))
                history.through?.let { Text(stringResource(R.string.reports_latest, it)) }
                if (history.meshCount > 0) Text(stringResource(R.string.habitat_found, history.meshCount))
                Text(stringResource(R.string.alerts_unavailable), style = MaterialTheme.typography.bodySmall)
            }
        }
        for (note in history.coverageNotes) Text(note, style = MaterialTheme.typography.bodySmall)
        for (report in history.reports) {
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("${report.date}　${report.event}", fontWeight = FontWeight.Bold)
                if (report.place.isNotBlank()) Text(report.place)
                report.spatial?.let { spatial ->
                    val explanation = when (spatial.kind) {
                        DistanceMatch.Kind.UNBOUNDED -> stringResource(R.string.approx_near)
                        DistanceMatch.Kind.OVERLAPS -> stringResource(R.string.possible_near)
                        DistanceMatch.Kind.WITHIN -> spatial.approximateKm?.takeIf { it > 0 }?.let { stringResource(R.string.km, it) }
                            ?: stringResource(R.string.approx_near)
                    }
                    Text(explanation, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                report.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                TextButton(onClick = { uriHandler.openUri(report.url) }) { Text(report.source) }
            }
            HorizontalDivider()
        }
        Text(stringResource(R.string.reports_note), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.data_version, history.version), style = MaterialTheme.typography.labelLarge)
        SectionLabel(R.string.source_attribution)
        for (source in history.sources) {
            Text(source.attribution, style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = { uriHandler.openUri(source.url) }) { Text(stringResource(R.string.source_original)) }
                TextButton(onClick = { uriHandler.openUri(source.license) }) { Text("CC BY 4.0") }
            }
        }
    }
}

@android.annotation.SuppressLint("MissingPermission")
private suspend fun askApproximatePosition(context: Context): UserPosition? {
    if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val manager = context.getSystemService(LocationManager::class.java)
    val provider = listOf("fused", LocationManager.NETWORK_PROVIDER).firstOrNull {
        it in manager.allProviders && manager.isProviderEnabled(it)
    } ?: return null
    return withTimeoutOrNull(10_000) {
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, context.mainExecutor) { location ->
                if (continuation.isActive) {
                    continuation.resume(location?.let {
                        UserPosition(it.latitude, it.longitude, it.accuracy.takeIf { _ -> it.hasAccuracy() }, it.time)
                    })
                }
            }
        }
    }
}

private fun keepPosition(context: Context, position: UserPosition) {
    context.getSharedPreferences("last_position", Context.MODE_PRIVATE).edit()
        .putLong("lat", position.latitude.toBits()).putLong("lon", position.longitude.toBits())
        .putFloat("accuracy", position.error ?: -1f).putLong("when", position.recordedAt).apply()
}

private fun rememberedPosition(context: Context): UserPosition? {
    val prefs = context.getSharedPreferences("last_position", Context.MODE_PRIVATE)
    val time = prefs.getLong("when", 0L)
    if (time <= 0L) return null
    return UserPosition(
        Double.fromBits(prefs.getLong("lat", 0L)), Double.fromBits(prefs.getLong("lon", 0L)),
        prefs.getFloat("accuracy", -1f).takeIf { it >= 0f }, time,
    )
}
