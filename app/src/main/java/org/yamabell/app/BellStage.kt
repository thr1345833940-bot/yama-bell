package org.yamabell.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun BellStage(tone: Tone, onPreview: () -> Unit) {
    val tilt = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var bounce by remember { mutableStateOf<Job?>(null) }
    val preview = stringResource(R.string.preview)
    val metal = when (tone) {
        Tone.COW -> listOf(Color(0xFF593829), Color(0xFFC4935D), Color(0xFF644229))
        Tone.BRIGHT, Tone.CHIME -> listOf(Color(0xFF677367), Color(0xFFE8E7C8), Color(0xFF879285))
        Tone.RETRO -> listOf(Color(0xFF714758), Color(0xFFEDAA8B), Color(0xFF9A5C62))
        Tone.BRASS -> listOf(Color(0xFF725129), Color(0xFFF0CD7D), Color(0xFF926437))
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 238.dp).clip(RoundedCornerShape(23.dp))
            .background(Brush.radialGradient(listOf(Color(0xFF3B5745), Color(0xFF20382E), Color(0xFF182D25))))
            .clickable(role = Role.Button, onClickLabel = preview) {
                onPreview()
                bounce?.cancel()
                bounce = scope.launch {
                    tilt.animateTo(11f, tween(95))
                    tilt.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            for (i in 1..5) {
                val circle = size.minDimension * (.17f + i * .075f)
                drawOval(Color(0x258BAC89), Offset(center.x - circle, size.height * .45f - circle * .67f),
                    Size(circle * 2, circle * 1.34f), style = Stroke(1.dp.toPx()))
            }
            val unit = size.height / 242f
            translate(center.x - 60f * unit, 12f * unit) {
                scale(unit, unit, pivot = Offset.Zero) {
                    rotate(tilt.value, Offset(60f, 37f)) {
                        drawOval(
                            Brush.horizontalGradient(metal, 47f, 75f),
                            Offset(47f, 15f), Size(26f, 35f), style = Stroke(6f),
                        )
                        val body = Path().apply {
                            moveTo(50f, 44f)
                            cubicTo(26f, 51f, 27f, 82f, 22f, 111f)
                            cubicTo(18f, 132f, 9f, 137f, 9f, 150f)
                            quadraticBezierTo(60f, 169f, 111f, 150f)
                            cubicTo(111f, 137f, 101f, 132f, 97f, 111f)
                            cubicTo(91f, 82f, 94f, 51f, 69f, 44f)
                            quadraticBezierTo(60f, 39f, 50f, 44f)
                            close()
                        }
                        drawPath(body, Brush.horizontalGradient(metal, 11f, 109f))
                        drawPath(body, Color(0x90F5D596), style = Stroke(1.2f))
                        val curve = Path().apply {
                            moveTo(16f, 142f)
                            quadraticBezierTo(60f, 157f, 104f, 142f)
                        }
                        drawPath(curve, Color(0xAAEAC978), style = Stroke(2.5f))
                        drawOval(Brush.verticalGradient(listOf(Color(0xFF694C2B), Color(0xFF2E2C20)), 145f, 169f),
                            Offset(9f, 144f), Size(102f, 24f))
                        drawOval(Color(0x99755631), Offset(12f, 146f), Size(96f, 19f), style = Stroke(1.2f))
                        drawLine(Color(0xFF986E3D), Offset(60f, 155f), Offset(60f, 174f), strokeWidth = 5f, cap = StrokeCap.Round)
                        drawCircle(Brush.radialGradient(listOf(Color(0xFFF1CF81), Color(0xFF856138)), Offset(58f, 173f), 11f),
                            8f, Offset(60f, 176f))
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(tone.title), color = Color(0xFFFAE8C6), fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium)
            Text(preview, color = Color(0xFFC7D4C5), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun NavMark(page: Int) {
    val tint = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(21.dp)) {
        val x = size.width / 24
        val w = 1.65f * x
        fun edge(a: Float, b: Float, c: Float, d: Float) =
            drawLine(tint, Offset(a * x, b * x), Offset(c * x, d * x), w, StrokeCap.Round)
        when (page) {
            0 -> {
                val shape = Path().apply {
                    moveTo(4 * x, 17 * x)
                    cubicTo(8 * x, 14 * x, 6 * x, 5 * x, 12 * x, 5 * x)
                    cubicTo(18 * x, 5 * x, 16 * x, 14 * x, 20 * x, 17 * x)
                    close()
                }
                drawPath(shape, tint, style = Stroke(w))
                drawCircle(tint, 1.4f * x, Offset(12 * x, 20 * x))
            }
            1 -> {
                edge(10f, 5f, 10f, 16f); edge(10f, 5f, 19f, 3f); edge(19f, 3f, 19f, 14f)
                drawOval(tint, Offset(4 * x, 14 * x), Size(6 * x, 5 * x))
                drawOval(tint, Offset(13 * x, 12 * x), Size(6 * x, 5 * x))
            }
            2 -> {
                edge(2f, 19f, 10f, 6f); edge(10f, 6f, 18f, 19f); edge(14f, 12f, 17f, 8f)
                edge(17f, 8f, 23f, 19f); edge(2f, 19f, 23f, 19f)
            }
            else -> {
                edge(3f, 6f, 21f, 6f); edge(3f, 12f, 21f, 12f); edge(3f, 18f, 21f, 18f)
                drawCircle(tint, 2.4f * x, Offset(9 * x, 6 * x))
                drawCircle(tint, 2.4f * x, Offset(15 * x, 12 * x))
                drawCircle(tint, 2.4f * x, Offset(8 * x, 18 * x))
            }
        }
    }
}
