package org.yamabell.app

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.yamabell.core.DistanceMatch

private val jst = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT).withZone(ZoneId.of("Asia/Tokyo"))

@Composable
internal fun SecondaryText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun SourceText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
}

@Composable
internal fun UpdatePanel(details: PackDetails?, data: DataUpdate, check: () -> Unit) {
    Panel {
        ActionButton(stringResource(R.string.check_data), check, Modifier.fillMaxWidth(), enabled = !data.busy,
            busy = data.status is UpdateStatus.Checking)
        if (details != null) {
            Text(stringResource(R.string.data_version, details.version), style = MaterialTheme.typography.titleSmall)
            SourceText(details.integratedAt?.let { stringResource(R.string.data_integrated_at, jst.format(it)) }
                ?: stringResource(R.string.data_integration_unknown))
            details.releasedAt?.let { SourceText(stringResource(R.string.data_released_at, jst.format(it))) }
        }
        val status = data.status
        val message = when (status) {
            UpdateStatus.Idle -> null
            UpdateStatus.Checking -> stringResource(R.string.checking_data)
            UpdateStatus.Current -> stringResource(R.string.data_current)
            is UpdateStatus.Installed -> stringResource(R.string.data_updated, status.version)
            is UpdateStatus.Failed -> stringResource(if (status.network) R.string.data_network_failed else R.string.data_failed)
            is UpdateStatus.Progress -> when (val step = status.step) {
                is UpdateStep.Available -> stringResource(R.string.data_available, step.version)
                is UpdateStep.Downloading -> stringResource(R.string.data_downloading, step.version, (100 * step.bytes / step.total).toInt())
                is UpdateStep.Verifying -> stringResource(R.string.data_verifying, step.version)
            }
        }
        if (message != null) Notice(message, warning = status is UpdateStatus.Failed)
        val bytes = (status as? UpdateStatus.Progress)?.step as? UpdateStep.Downloading
        if (bytes != null) LinearProgressIndicator(progress = { bytes.bytes.toFloat() / bytes.total }, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun ResultCount(result: Result<HistoryResult>?, locale: Locale) {
    val history = result?.getOrNull()
    if (result == null) {
        Notice(stringResource(R.string.loading_reports))
    } else if (history != null) {
        Row(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(ControlSpacing)) {
            Text(NumberFormat.getIntegerInstance(locale).format(history.count),
                Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.matched_reports), Modifier.alignByBaseline().weight(1f),
                style = MaterialTheme.typography.titleSmall)
        }
        if (history.count == 0) SecondaryText(stringResource(R.string.no_matching_reports))
        if (history.count > history.reports.size) SecondaryText(stringResource(R.string.reports_shown, history.reports.size))
    }
}

@Composable
internal fun ReportResults(history: HistoryResult) {
    var coverageExpanded by rememberSaveable { mutableStateOf(false) }
    var activeReport by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceSheet by rememberSaveable { mutableStateOf(false) }

    Panel {
        val label = when (history.coverage) {
            "partial" -> R.string.coverage_partial
            "none" -> R.string.coverage_none
            else -> R.string.coverage_unknown
        }
        Notice(stringResource(label), warning = history.coverage != "unknown")
        history.reports.firstOrNull()?.let { SecondaryText(stringResource(R.string.latest_record, it.date)) }
        history.coverageThrough?.let { SecondaryText(stringResource(R.string.coverage_through, it)) }
        if (history.count == 0) SecondaryText(stringResource(R.string.coverage_caution))
        TextAction(stringResource(if (coverageExpanded) R.string.coverage_less else R.string.coverage_more), {
            coverageExpanded = !coverageExpanded
        })
        if (coverageExpanded) {
            if (history.count > 0) SecondaryText(stringResource(R.string.coverage_caution))
            if (history.meshCount > 0) SecondaryText(stringResource(R.string.habitat_found, history.meshCount))
            if (!history.alertsAvailable) SecondaryText(stringResource(R.string.alerts_unavailable))
            for (note in history.coverageNotes) SecondaryText(note)
        }
    }

    if (history.reports.isNotEmpty()) {
        Surface(Modifier.fillMaxWidth(), shape = PanelShape, color = MaterialTheme.colorScheme.surface) {
            Column {
                history.reports.forEachIndexed { index, report ->
                    if (index != 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                    ReportRow(report) { activeReport = report.id }
                }
            }
        }
    }
    TextAction(stringResource(R.string.source_attribution), { sourceSheet = true })
    history.reports.firstOrNull { it.id == activeReport }?.let { report ->
        ReportDetail(report) { activeReport = null }
    }
    if (sourceSheet) SourceSheet(history.sources) { sourceSheet = false }
}

@Composable
private fun ReportRow(report: Report, open: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = open)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        EventHeading(report)
        Text(report.place.ifBlank { stringResource(R.string.report_unknown_place) }, style = MaterialTheme.typography.titleSmall)
        val summary = report.summary ?: report.description
        if (!summary.isNullOrBlank()) {
            Text(summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        report.spatial?.let { SecondaryText(distanceLabel(it)) }
        SourceText(stringResource(R.string.report_organization, report.organization))
    }
}

@Composable
private fun EventHeading(report: Report) {
    val colors = MaterialTheme.colorScheme
    val label = if (report.injury && report.eventCode != "human_injury") stringResource(R.string.report_injury_label, report.event)
        else report.event
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ControlSpacing)) {
        Text(label, Modifier.weight(1f).alignByBaseline(),
            color = if (report.injury) colors.error else colors.primary, style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold)
        Text(report.date, Modifier.alignByBaseline(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun distanceLabel(distance: DistanceMatch) = when (distance.kind) {
    DistanceMatch.Kind.UNBOUNDED -> stringResource(R.string.approx_near)
    DistanceMatch.Kind.OVERLAPS -> stringResource(R.string.possible_near)
    DistanceMatch.Kind.WITHIN -> distance.approximateKm?.takeIf { it > 0 }?.let { stringResource(R.string.km, it) }
        ?: stringResource(R.string.approx_near)
}

@Composable
private fun ReportDetail(report: Report, dismissed: () -> Unit) {
    DetailSheet(dismissed) {
        SectionLabel(R.string.report_detail)
        EventHeading(report)
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(report.place.ifBlank { stringResource(R.string.report_unknown_place) }, style = MaterialTheme.typography.titleMedium)
                report.timestamp?.let { SecondaryText(it) }
                report.endDate?.let { SecondaryText(stringResource(R.string.report_end_date, it)) }
                report.originalPlace?.takeIf { it != report.place }?.let {
                    SecondaryText(stringResource(R.string.original_place, it))
                }
                report.originalDate?.let { SecondaryText(stringResource(R.string.original_date, it)) }
                report.originalEvent?.takeIf { it != report.event }?.let { SecondaryText(stringResource(R.string.original_event, it)) }
                report.spatial?.let { SecondaryText(distanceLabel(it)) }
                val text = report.description ?: report.summary
                if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium)
                else SecondaryText(stringResource(R.string.report_description_missing))
                if (report.description != null && report.summary != null && report.description != report.summary) {
                    SecondaryText(report.summary)
                }
                SourceText(report.source)
                SourceText(report.organization)
            }
        }
        OfficialLink(stringResource(R.string.source_original), report.url)
        report.sourceFile?.takeIf { it != report.url }?.let { OfficialLink(stringResource(R.string.source_original_file), it) }
    }
}

private const val ADMIN_SOURCE = "https://nlftp.mlit.go.jp/ksj/gml/datalist/KsjTmplt-N03-v3_1.html"
private const val GEO_DERIVATIVE = "https://geo.maderaojen.me/"
private const val CC_BY_URL = "https://creativecommons.org/licenses/by/4.0/"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceSheet(sources: List<BearSource>, dismissed: () -> Unit) {
    DetailSheet(dismissed) {
        SectionLabel(R.string.source_attribution)
        for (source in sources) {
            Column {
                Text(source.title, style = MaterialTheme.typography.labelLarge)
                SourceText(source.organization)
                source.attribution?.let { SourceText(it) }
                if (source.licenseUrl == null) source.license?.let { SourceText(it) }
                FlowRow {
                    OfficialLink(stringResource(R.string.source_original), source.url)
                    source.licenseUrl?.let { OfficialLink(source.license ?: stringResource(R.string.source_license), it) }
                    source.termsUrl?.takeIf { it != source.licenseUrl }?.let { OfficialLink(stringResource(R.string.source_terms), it) }
                }
            }
            HorizontalDivider()
        }
        Text(stringResource(R.string.admin_source_title), style = MaterialTheme.typography.labelLarge)
        SourceText(stringResource(R.string.admin_source_attribution))
        FlowRow {
            OfficialLink(stringResource(R.string.source_official_data), ADMIN_SOURCE)
            OfficialLink(stringResource(R.string.source_processed_data), GEO_DERIVATIVE)
            OfficialLink("CC BY 4.0", CC_BY_URL)
        }
    }
}

@Composable
private fun OfficialLink(label: String, url: String) {
    val handler = LocalUriHandler.current
    val uri = remember(url) { Uri.parse(url) }
    var failed by remember(url) { mutableStateOf(false) }
    if (uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank() && uri.userInfo == null) {
        TextAction(label, { failed = runCatching { handler.openUri(url) }.isFailure })
        if (failed) SecondaryText(stringResource(R.string.link_failed))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailSheet(dismissed: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = dismissed, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())
                .padding(start = PagePadding, end = PagePadding, bottom = PagePadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}
