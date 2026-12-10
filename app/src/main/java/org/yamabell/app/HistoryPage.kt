package org.yamabell.app

import android.Manifest
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val nearbySaver = listSaver<NearbyQuery?, Any>(
    save = {
        it?.let { (position, origin) ->
            listOf(position.latitude, position.longitude, position.error ?: -1f, position.recordedAt, origin.name)
        }.orEmpty()
    },
    restore = { NearbyQuery(UserPosition(it[0] as Double, it[1] as Double, (it[2] as Float).takeIf { error -> error > 0 },
        it[3] as Long), PositionOrigin.valueOf(it[4] as String)) },
)

@Composable
internal fun HistoryPage(store: BearStore, updates: ReportUpdates, checkUpdates: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val language = if (locale.language == "zh" && locale.script != "Hant" && locale.country !in setOf("TW", "HK", "MO"))
        "zh-Hans" else locale.language
    val scope = rememberCoroutineScope()
    val locator = remember(context) { NearbyLocator(context) }
    val adminNames = remember(context) { AdminNames(context) }
    val update by updates.data.collectAsStateWithLifecycle()
    var areaCode by rememberSaveable { mutableStateOf("19") }
    var window by rememberSaveable { mutableStateOf(HistoryWindow.YEAR) }
    var radius by rememberSaveable { mutableIntStateOf(5) }
    var nearby by rememberSaveable(stateSaver = nearbySaver) { mutableStateOf<NearbyQuery?>(null) }
    var kept by remember { mutableStateOf(rememberedPosition(context)) }
    var areaMenu by remember { mutableStateOf(false) }
    var locationJob by remember { mutableStateOf<Job?>(null) }
    var locating by remember { mutableStateOf(false) }
    var permissionPending by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<LocationProblem?>(null) }
    var retry by remember { mutableIntStateOf(0) }

    fun cancelLocation() {
        locationJob?.cancel()
        locationJob = null
        locating = false
    }

    fun locate() {
        if (locating) return
        locating = true
        problem = null
        val requestJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                when (val request = locator.locate()) {
                    is LocationResult.Found -> {
                        nearby = request.query
                        val position = request.query.position
                        if (kept == null || position.recordedAt >= requireNotNull(kept).recordedAt) {
                            kept = position
                            keepPosition(context, position)
                        }
                    }
                    is LocationResult.Failed -> problem = request.problem
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                problem = LocationProblem.UNAVAILABLE
            } finally {
                if (locationJob == coroutineContext[Job]) {
                    locating = false
                    locationJob = null
                }
            }
        }
        locationJob = requestJob
        requestJob.start()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionPending = false
        if (granted) locate() else problem = LocationProblem.PERMISSION
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { cancelLocation() }

    val details = remember(update.revision, retry) { mutableStateOf<Result<PackDetails>?>(null) }
    LaunchedEffect(details) { details.value = readReports { store.details() } }
    val areas = remember(update.revision, language, retry) { mutableStateOf<Result<List<Area>>?>(null) }
    LaunchedEffect(areas) { areas.value = readReports { store.areas(language) } }
    val result = remember(nearby, areaCode, radius, window, language, update.revision, retry) {
        mutableStateOf<Result<HistoryResult>?>(null)
    }
    LaunchedEffect(result) {
        val position = nearby?.position
        result.value = readReports { store.query(areaCode.takeIf { position == null }, position, radius, window, language) }
    }

    val activeName = rememberPlace(adminNames, nearby?.position)
    val lastName = rememberPlace(adminNames, kept)
    val active = nearby
    val region = areas.value?.getOrNull()?.firstOrNull { it.code == areaCode }
    val areaTitle = if (active == null) region?.title ?: stringResource(R.string.area_select) else placeLabel(activeName)

    UpdatePanel(details.value?.getOrNull(), update, checkUpdates)
    Panel {
        SectionLabel(R.string.query_heading)
        SecondaryText(stringResource(if (active == null) R.string.query_by_area else R.string.query_by_radius))
        ActionButton(areaTitle, { areaMenu = true }, Modifier.fillMaxWidth(), enabled = !areas.value?.getOrNull().isNullOrEmpty())
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(ControlSpacing)) {
            ActionButton(stringResource(R.string.current_position), {
                if (locator.hasPermission()) locate() else {
                    permissionPending = true
                    problem = null
                    permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            }, Modifier.weight(1f).fillMaxHeight(), enabled = !locating && !permissionPending)
            val previous = kept
            ActionButton(if (previous == null) stringResource(R.string.last_position)
                else stringResource(R.string.location_last_named, placeLabel(lastName)), {
                if (previous != null) {
                    cancelLocation()
                    problem = null
                    nearby = NearbyQuery(previous, PositionOrigin.LAST_USED)
                }
            }, Modifier.weight(1f).fillMaxHeight(), enabled = previous != null)
        }

        if (active != null) {
            PositionDetails(active, locale)
            SectionLabel(R.string.radius)
            val radii = listOf(3, 5, 10, 20)
            Choices(radii.map { stringResource(R.string.km, it) }, radii.indexOf(radius), maxColumns = 4) { radius = radii[it] }
        }

        if (permissionPending) Notice(stringResource(R.string.location_permission_pending))
        if (locating) {
            Notice(stringResource(if (active == null) R.string.locating else R.string.location_search_keep))
        } else if (problem != null) {
            LocationFailure(requireNotNull(problem), hasNearby = active != null)
        } else if (active != null && result.value?.isFailure != true) {
            Notice(if (result.value == null) stringResource(R.string.location_received)
                else stringResource(R.string.near_query_done, radius))
        }
    }

    if (areaMenu) {
        AreaPicker(areas.value?.getOrNull().orEmpty(), areaCode.takeIf { active == null }, { areaMenu = false }) { selected ->
            cancelLocation()
            problem = null
            areaCode = selected
            nearby = null
            areaMenu = false
        }
    }

    val periods = listOf(R.string.week, R.string.month, R.string.year, R.string.five_years, R.string.ten_years, R.string.all_time)
    Panel {
        SectionLabel(R.string.time_filter)
        Choices(periods.map { stringResource(it) }, window.ordinal) { window = HistoryWindow.entries[it] }
        ResultCount(result.value, locale)
        if (result.value?.isFailure == true || areas.value?.isFailure == true || details.value?.isFailure == true) {
            Notice(stringResource(R.string.data_read_failed), warning = true,
                action = stringResource(R.string.retry) to { retry++ })
        }
    }
    result.value?.getOrNull()?.let { ReportResults(it) }
}

private suspend fun <T> readReports(read: suspend () -> T): Result<T> = try {
    Result.success(read())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}

private data class PlaceLabel(val loading: Boolean, val name: String? = null)

@Composable
private fun rememberPlace(index: AdminNames, position: UserPosition?): PlaceLabel {
    val place = remember(index, position) { mutableStateOf(PlaceLabel(loading = position != null)) }
    LaunchedEffect(place) {
        if (position != null) {
            val result = readReports { withContext(Dispatchers.IO) { index.resolve(position) } }
            place.value = PlaceLabel(loading = false, name = result.getOrNull())
        }
    }
    return place.value
}

@Composable
private fun placeLabel(place: PlaceLabel): String =
    place.name ?: stringResource(if (place.loading) R.string.location_naming else R.string.location_name_unknown)

@Composable
private fun PositionDetails(nearby: NearbyQuery, locale: Locale) {
    val time = remember(nearby.position.recordedAt, locale) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale).format(Date(nearby.position.recordedAt))
    }
    val stamp = when (nearby.origin) {
        PositionOrigin.CURRENT -> R.string.location_time
        PositionOrigin.SYSTEM_CACHE -> R.string.location_system_cache
        PositionOrigin.LAST_USED -> R.string.location_old
    }
    SecondaryText(stringResource(stamp, time))
    val error = nearby.position.error
    SecondaryText(if (error == null) stringResource(R.string.location_accuracy_unknown)
        else stringResource(R.string.location_accuracy, if (error < 1000f) stringResource(R.string.meters, ceil(error.toDouble()).toInt())
            else stringResource(R.string.km, ceil(error / 1000.0).toInt())))
}

@Composable
private fun LocationFailure(problem: LocationProblem, hasNearby: Boolean) {
    val context = LocalContext.current
    val label = when (problem) {
        LocationProblem.PERMISSION -> R.string.location_denied
        LocationProblem.DISABLED -> R.string.location_disabled
        LocationProblem.NO_PROVIDER -> R.string.location_no_provider
        LocationProblem.UNAVAILABLE -> R.string.location_failed
        LocationProblem.TIMEOUT -> R.string.location_timeout
    }
    val help = when (problem) {
        LocationProblem.PERMISSION -> stringResource(R.string.app_permission_settings) to {
            context.openSystemSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            Unit
        }
        LocationProblem.DISABLED -> stringResource(R.string.location_settings) to {
            context.openSystemSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            Unit
        }
        else -> null
    }
    val retained = stringResource(if (hasNearby) R.string.location_kept_nearby else R.string.location_kept_area)
    Notice("${stringResource(label)} $retained", warning = true, action = help)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AreaPicker(areas: List<Area>, selected: String?, dismissed: () -> Unit, choose: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = dismissed, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = PagePadding)) {
            SectionLabel(R.string.area_select)
            val ordered = remember(areas) {
                val byParent = areas.groupBy(Area::parent)
                areas.filter { it.code.length == 2 }.flatMap { region -> listOf(region) + byParent[region.code].orEmpty() }
            }
            LazyColumn(Modifier.padding(top = ControlSpacing).heightIn(max = 420.dp)) {
                items(ordered, key = Area::code) { entry ->
                    val level = if (entry.code.length == 2) 0.dp else 16.dp
                    val label = if (entry.code == selected) stringResource(R.string.selected_label, entry.title) else entry.title
                    TextAction(label, { choose(entry.code) }, Modifier.padding(start = level).fillMaxWidth())
                }
            }
        }
    }
}
