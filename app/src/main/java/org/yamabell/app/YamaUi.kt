package org.yamabell.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal val PagePadding = 16.dp
internal val ControlSpacing = 8.dp
internal val PanelShape = RoundedCornerShape(12.dp)
private val ControlShape = RoundedCornerShape(11.dp)
private val ActionPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

internal fun Context.openSystemSettings(action: String, data: Uri? = null): Boolean = try {
    startActivity(Intent(action, data))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

internal val YamaTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

@Composable
internal fun SectionLabel(@StringRes resource: Int) {
    Text(stringResource(resource), style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun ActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled,
        shape = ControlShape, contentPadding = ActionPadding) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(ControlSpacing))
        }
        Text(label, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun PrimaryAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 54.dp), enabled = enabled,
        shape = ControlShape, contentPadding = ActionPadding) {
        Text(label, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun TextAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick, modifier.heightIn(min = 48.dp), contentPadding = ActionPadding) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = PanelShape, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(ControlSpacing), content = content)
    }
}

@Composable
internal fun Notice(text: String, warning: Boolean = false, action: Pair<String, () -> Unit>? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, shape = PanelShape,
        color = if (warning) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (warning) colors.onErrorContainer else colors.onSecondaryContainer) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = if (action == null) 8.dp else 6.dp)) {
            Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            action?.let { (label, run) -> TextAction(label, run) }
        }
    }
}

@Composable
internal fun Choices(labels: List<String>, selected: Int, maxColumns: Int = 3, onSelect: (Int) -> Unit) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val minCell = 72.dp * fontScale
        val columns = ((maxWidth + ControlSpacing) / (minCell + ControlSpacing))
            .toInt().coerceIn(1, minOf(maxColumns, labels.size))
        Column(verticalArrangement = Arrangement.spacedBy(ControlSpacing)) {
            labels.chunked(columns).forEachIndexed { row, cells ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(ControlSpacing)) {
                    cells.forEachIndexed { column, label ->
                        val index = row * columns + column
                        val active = index == selected
                        val colors = MaterialTheme.colorScheme
                        Surface(
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                                .clip(ControlShape).selectable(active, role = Role.RadioButton) { onSelect(index) },
                            shape = ControlShape,
                            color = if (active) colors.secondaryContainer else colors.surface,
                            contentColor = if (active) colors.onSecondaryContainer else colors.onSurface,
                            border = BorderStroke(1.dp, if (active) colors.primary else colors.outlineVariant),
                        ) {
                            Box(Modifier.padding(horizontal = 7.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Text(label, textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                    repeat(columns - cells.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NumberSlider(
    @StringRes label: Int,
    current: Int,
    range: IntRange,
    formatted: @Composable (Int) -> String,
    update: (Int) -> Unit,
) {
    var progress by remember(current) { mutableFloatStateOf(current.toFloat()) }
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val title = stringResource(label)
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ControlSpacing)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(formatted(progress.roundToInt()), style = MaterialTheme.typography.labelLarge)
        }
        Slider(
            value = progress,
            onValueChange = { progress = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChangeFinished = { update(progress.roundToInt()) },
            thumb = { Box(Modifier.size(16.dp).background(primary, CircleShape)) },
            track = {
                val fraction = ((it.value - range.first) / (range.last - range.first)).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(track)) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(primary))
                }
            },
        )
    }
}
