package com.familyhealth.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Habits
import com.familyhealth.app.ui.theme.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Gray-blue when low, through sky and sunshine, to warm pink when very happy. */
private val moodStops = listOf(
    0f to Color(0xFF8C97AD),
    30f to Color(0xFF5AA9FF),
    60f to Color(0xFFFFC53D),
    85f to Color(0xFFFF8A00),
    100f to Color(0xFFFF4F8B),
    150f to Color(0xFFFF2D87),
)

fun moodColor(level: Float): Color {
    val l = level.coerceIn(0f, 150f)
    for (i in 0 until moodStops.lastIndex) {
        val (a, ca) = moodStops[i]
        val (b, cb) = moodStops[i + 1]
        if (l <= b) return lerp(ca, cb, (l - a) / (b - a))
    }
    return moodStops.last().second
}

private class Spark(
    val x: Float, val y: Float, val vx: Float, val vy: Float,
    val born: Long, val life: Long, val color: Color, val heart: Boolean, val size: Float, val spin: Float,
)

/**
 * Drag right for a happier mood. Past 100% the track resists like a rubber band,
 * the face beams, and hearts float up: the "super happy" easter egg.
 */
@Composable
fun MoodSlider(value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val density = LocalDensity.current
    val latestOnChange by rememberUpdatedState(onChange)

    var level by remember { mutableFloatStateOf(if (value < 0) 60f else value.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var touched by remember { mutableStateOf(value >= 0) }
    LaunchedEffect(value) { if (!dragging && value >= 0) level = value.toFloat() }

    val press by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "press")
    val shown by animateFloatAsState(level, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessHigh), label = "shown")

    val sparks = remember { mutableStateListOf<Spark>() }
    var clock by remember { mutableLongStateOf(0L) }
    val geo = remember { SliderGeometry() }
    val super_ = level > 100f
    LaunchedEffect(super_ || sparks.isNotEmpty()) {
        var lastSpawn = 0L
        while (super_ || sparks.isNotEmpty()) {
            withFrameMillis { t ->
                clock = t
                sparks.removeAll { t - it.born > it.life }
                if (level > 100f && t - lastSpawn > (150 - (level - 100f) * 2f).toLong()) {
                    lastSpawn = t
                    sparks += newSpark(geo.thumb, t, burst = false)
                }
            }
        }
    }

    val pct = shown.roundToInt()
    val color = moodColor(shown)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (touched) "$pct%" else "--",
                color = color, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer {
                    val s = 1f + press * 0.06f + (if (shown > 100f) 0.05f * sin(clock / 90f) else 0f)
                    scaleX = s; scaleY = s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f)
                },
            )
            Text(
                Habits.moodLabel(if (touched) pct else -1),
                color = if (shown > 100f) color else Palette.Muted,
                fontSize = 14.sp,
                fontWeight = if (shown > 100f) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp).weight(1f),
            )
            Text(if (shown > 100f) "继续往右拖试试" else "往右拖，越开心越多", fontSize = 11.sp, color = Palette.Faint, modifier = Modifier.padding(bottom = 5.dp))
        }

        val overflowPx = with(density) { 34.dp.toPx() }
        val thumbR = with(density) { 22.dp.toPx() }
        var raw by remember { mutableFloatStateOf(0f) }
        var lastTick by remember { mutableFloatStateOf(level) }

        fun levelOf(r: Float): Float =
            if (r <= geo.trackW) (r / geo.trackW * 100f).coerceAtLeast(0f)
            else 100f + 50f * (1f - exp(-(r - geo.trackW) / (geo.trackW * 0.45f)))

        fun rawOf(l: Float): Float =
            if (l <= 100f) l / 100f * geo.trackW
            else geo.trackW - ln(1f - ((l - 100f) / 50f).coerceAtMost(0.999f)) * geo.trackW * 0.45f

        fun setLevel(l: Float) {
            val was = level
            level = l
            touched = true
            if (was <= 100f && l > 100f) {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                repeat(16) { sparks += newSpark(geo.thumb, clock, burst = true) }
            } else if ((l / 10f).toInt() != (lastTick / 10f).toInt()) {
                view.tick()
            }
            lastTick = l
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        val l = levelOf((p.x - thumbR).coerceIn(0f, geo.trackW))
                        setLevel(l)
                        latestOnChange(l.roundToInt())
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true; raw = rawOf(level) },
                        onDragEnd = { dragging = false; latestOnChange(level.roundToInt()) },
                        onDragCancel = { dragging = false; latestOnChange(level.roundToInt()) },
                    ) { change, dx ->
                        change.consume()
                        raw = (raw + dx).coerceAtLeast(0f)
                        setLevel(levelOf(raw))
                    }
                },
        ) {
            geo.trackW = size.width - thumbR * 2 - overflowPx
            val cy = size.height / 2
            val h = 12.dp.toPx()
            val left = thumbR
            val tx = left + if (shown <= 100f) shown / 100f * geo.trackW else geo.trackW + overflowPx * ((shown - 100f) / 50f)
            geo.thumb = Offset(tx, cy)

            // Track, ticks, and the colored fill up to the thumb.
            drawRoundRect(Palette.Track, Offset(left, cy - h / 2), Size(geo.trackW, h), CornerRadius(h / 2))
            for (i in 0..4) drawCircle(Color.White, 2.dp.toPx(), Offset(left + geo.trackW * i / 4f, cy))
            val span = geo.trackW + overflowPx
            val stops = moodStops.map { (l, c) ->
                (if (l <= 100f) l / 100f * geo.trackW else geo.trackW + overflowPx * (l - 100f) / 50f) / span to c
            }.toTypedArray()
            val fillBrush = Brush.horizontalGradient(*stops, startX = left, endX = left + span)
            if (touched) drawRoundRect(fillBrush, Offset(left, cy - h / 2), Size((tx - left).coerceAtLeast(h), h), CornerRadius(h / 2))

            // Floating hearts and sparkles.
            sparks.forEach { s ->
                val age = (clock - s.born).toFloat() / s.life
                if (age in 0f..1f) {
                    val x = s.x + s.vx * age * 60f
                    val y = s.y + s.vy * age * 60f - age * age * 20f
                    val a = (1f - age).coerceIn(0f, 1f)
                    if (s.heart) drawHeart(Offset(x, y), s.size * (0.6f + age * 0.6f), s.color.copy(alpha = a), s.spin * age)
                    else drawCircle(s.color.copy(alpha = a), s.size * 0.35f * (1f - age * 0.5f), Offset(x, y))
                }
            }

            // Thumb: a face that frowns, smiles, then beams.
            val grow = 1f + press * 0.12f + (if (shown > 100f) (shown - 100f) / 50f * 0.25f else 0f)
            val wobble = if (shown > 100f) sin(clock / 70f) * 8f * ((shown - 100f) / 50f) else 0f
            scale(grow, Offset(tx, cy)) {
                rotate(wobble, Offset(tx, cy)) {
                    drawCircle(Color.Black.copy(alpha = 0.08f), thumbR + 2.dp.toPx(), Offset(tx, cy + 2.dp.toPx()))
                    drawCircle(Color.White, thumbR, Offset(tx, cy))
                    val faceColor = if (touched) moodColor(shown) else Palette.Off
                    drawCircle(faceColor, thumbR - 3.dp.toPx(), Offset(tx, cy))
                    drawFace(Offset(tx, cy), thumbR - 3.dp.toPx(), if (touched) shown else 50f)
                }
            }
        }
    }
}

private fun newSpark(at: Offset, t: Long, burst: Boolean): Spark {
    val angle = if (burst) Random.nextFloat() * 2f * PI.toFloat() else (-PI / 2 + (Random.nextFloat() - 0.5f) * 1.4f).toFloat()
    val speed = if (burst) 1.2f + Random.nextFloat() * 1.6f else 0.6f + Random.nextFloat() * 0.8f
    val colors = listOf(Color(0xFFFF4F8B), Color(0xFFFF8A00), Color(0xFFFFC53D), Color(0xFFA855F7), Color(0xFF1E90FF))
    return Spark(
        x = at.x, y = at.y,
        vx = cos(angle) * speed, vy = sin(angle) * speed - (if (burst) 0f else 0.4f),
        born = t, life = (700 + Random.nextInt(700)).toLong(),
        color = colors.random(), heart = Random.nextFloat() < 0.6f,
        size = 9f + Random.nextFloat() * 12f, spin = (Random.nextFloat() - 0.5f) * 90f,
    )
}

private fun DrawScope.drawHeart(c: Offset, s: Float, color: Color, deg: Float) {
    val p = Path().apply {
        moveTo(c.x, c.y + s * 0.35f)
        cubicTo(c.x - s * 0.9f, c.y - s * 0.25f, c.x - s * 0.45f, c.y - s * 0.85f, c.x, c.y - s * 0.4f)
        cubicTo(c.x + s * 0.45f, c.y - s * 0.85f, c.x + s * 0.9f, c.y - s * 0.25f, c.x, c.y + s * 0.35f)
        close()
    }
    rotate(deg, c) { drawPath(p, color) }
}

internal fun DrawScope.drawFace(c: Offset, r: Float, level: Float) {
    val ink = Color.White
    val sw = r * 0.13f
    val eyeY = c.y - r * 0.18f
    val eyeDx = r * 0.36f
    if (level > 100f) {
        // ^ ^ eyes and rosy cheeks.
        listOf(-1f, 1f).forEach { side ->
            val ex = c.x + side * eyeDx
            val eye = Path().apply {
                moveTo(ex - r * 0.16f, eyeY + r * 0.06f)
                quadraticTo(ex, eyeY - r * 0.2f, ex + r * 0.16f, eyeY + r * 0.06f)
            }
            drawPath(eye, ink, style = Stroke(sw, cap = StrokeCap.Round))
            drawCircle(Color.White.copy(alpha = 0.35f), r * 0.14f, Offset(c.x + side * r * 0.55f, c.y + r * 0.12f))
        }
    } else {
        drawCircle(ink, sw * 0.95f, Offset(c.x - eyeDx, eyeY))
        drawCircle(ink, sw * 0.95f, Offset(c.x + eyeDx, eyeY))
    }
    // Mouth bends from a frown to a big grin.
    val curve = ((level.coerceAtMost(130f) / 100f) * 2f - 1f) // -1..1.6
    val mouthY = c.y + r * 0.32f
    val w = r * (0.42f + 0.1f * curve.coerceAtLeast(0f))
    val mouth = Path().apply {
        moveTo(c.x - w, mouthY - curve * r * 0.06f)
        quadraticTo(c.x, mouthY + curve * r * 0.38f, c.x + w, mouthY - curve * r * 0.06f)
        if (level > 100f) close()
    }
    if (level > 100f) drawPath(mouth, ink) else drawPath(mouth, ink, style = Stroke(sw, cap = StrokeCap.Round))
}

/** Layout numbers measured while drawing; plain fields so drawing never triggers recomposition. */
private class SliderGeometry {
    var trackW = 1f
    var thumb = Offset.Zero
}

/** Lets other screens draw the slider's little mood face. */
object SliderFace {
    fun DrawScope.face(c: Offset, r: Float, level: Float) = drawFace(c, r, level)
}
