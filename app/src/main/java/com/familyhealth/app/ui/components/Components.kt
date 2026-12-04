package com.familyhealth.app.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.launch
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

/* ---------- icons ---------- */

fun strokeIcon(pathData: String, strokeWidth: Float = 2f): ImageVector =
    ImageVector.Builder(
        defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(pathData).toNodes(),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

@Composable
fun SvgIcon(path: String, tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp, stroke: Float = 2f) {
    val vector = remember(path, stroke) { strokeIcon(path, stroke) }
    Icon(imageVector = vector, contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** Rounded square tile holding a habit icon. */
@Composable
fun IconTile(path: String, color: Color, tint: Color, size: Dp = 36.dp, iconSize: Dp = 18.dp) {
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(tint),
        contentAlignment = Alignment.Center,
    ) { SvgIcon(path, color, size = iconSize) }
}

/* ---------- feel ---------- */

fun View.tick() {
    performHapticFeedback(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.KEYBOARD_TAP,
    )
}

/** Shared easing curves, so every screen moves with the same feel. */
object Motion {
    /** Quick start, long soft landing: page and tab transitions. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Nearly straight, easing only at the end. Back transitions follow the finger with this. */
    val Follow = CubicBezierEasing(0.2f, 0.2f, 0.2f, 1f)
}

/**
 * Fades and floats a block in, one after another by [index]. It plays once: a block that
 * scrolls away and back, or a tab you return to, is simply there.
 */
fun Modifier.appear(index: Int = 0): Modifier = composed {
    var played by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (played) return@LaunchedEffect
        delay(index * 45L)
        progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
        played = true
    }
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 36.dp.toPx()
        val s = 0.97f + 0.03f * p
        scaleX = s; scaleY = s
    }
}

/** Click that shrinks a little under the finger and springs back, with a light haptic. */
fun Modifier.pressable(
    enabled: Boolean = true,
    role: Role = Role.Button,
    pressedScale: Float = 0.95f,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    val view = LocalView.current
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = role) {
            view.tick()
            onClick()
        }
}

/* ---------- building blocks ---------- */

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.Card),
        content = content,
    )
}

/** Round check button: outline when open, fills with the habit color and pops a tick when done. */
@Composable
fun CheckCircle(done: Boolean, color: Color, highlight: Boolean, onClick: () -> Unit, label: String) {
    val bg by animateColorAsState(if (done) color else Color.White, tween(200), label = "bg")
    val border by animateColorAsState(if (done) color else if (highlight) Palette.Ink else Palette.Off, tween(200), label = "border")
    // A burst of dots and a ring when it gets ticked (not when it starts out done).
    val burst = remember { Animatable(1f) }
    var was by remember { mutableStateOf(done) }
    LaunchedEffect(done) {
        if (done && !was) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(620, easing = LinearOutSlowInEasing))
        }
        was = done
    }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
        if (highlight && !done) PulseRing()
        Canvas(Modifier.size(44.dp)) {
            val p = burst.value
            if (p >= 1f) return@Canvas
            val r0 = 16.dp.toPx()
            drawCircle(color.copy(alpha = (1f - p) * 0.45f), radius = r0 + 9.dp.toPx() * p, style = Stroke(2.dp.toPx() * (1f - p) + 0.5f))
            for (i in 0 until 8) {
                val a = i * (PI / 4).toFloat() + 0.3f
                val d = r0 + 12.dp.toPx() * p
                drawCircle(
                    color.copy(alpha = (1f - p)),
                    radius = 2.2.dp.toPx() * (1f - p * 0.6f),
                    center = Offset(center.x + d * kotlin.math.cos(a), center.y + d * sin(a)),
                )
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .semantics { contentDescription = (if (done) "已完成：" else "打卡：") + label }
                .pressable(pressedScale = 0.82f, role = Role.Checkbox, onClick = onClick)
                .graphicsLayer {
                    // A little overshoot as it fills.
                    val p = burst.value
                    val s = if (p < 1f) 1f + 0.16f * sin(p * PI.toFloat()) * (1f - p) else 1f
                    scaleX = s; scaleY = s
                }
                .clip(CircleShape)
                .background(bg)
                .border(2.dp, border, CircleShape),
        ) {
            AnimatedVisibility(
                visible = done,
                enter = scaleIn(spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium), initialScale = 0.3f) + fadeIn(tween(90)),
                exit = scaleOut(tween(120)) + fadeOut(tween(120)),
            ) { SvgIcon(IconPaths.CHECK, Color.White, size = 18.dp, stroke = 3.2f) }
        }
    }
}

/** Soft ring that keeps growing out of the next item to do. Only runs while it is shown. */
@Composable
private fun PulseRing() {
    val ring by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "ring",
    )
    Box(
        Modifier
            .size(32.dp)
            .graphicsLayer {
                val s = 1f + ring * 0.45f
                scaleX = s; scaleY = s; alpha = (1f - ring) * 0.35f
            }
            .border(2.dp, Palette.Ink, CircleShape),
    )
}

/** Ring made of one colored segment per item; each segment draws itself in when done. */
@Composable
fun SegmentRing(segments: List<Pair<Color, Boolean>>, modifier: Modifier = Modifier, strokeWidth: Dp = 10.dp) {
    // States, not values: the ring redraws while it animates without recomposing the card.
    val progress = segments.mapIndexed { i, (_, done) ->
        key(i) {
            animateFloatAsState(
                targetValue = if (done) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessVeryLow),
                label = "seg$i",
            )
        }
    }
    Canvas(modifier) {
        val sw = strokeWidth.toPx()
        val inset = sw / 2
        val arcSize = Size(size.width - sw, size.height - sw)
        drawArc(Palette.Track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw))
        if (segments.isEmpty()) return@Canvas
        val per = 360f / segments.size
        val gap = if (segments.size > 1) 9f else 0f
        segments.forEachIndexed { i, (color, _) ->
            val p = progress[i].value
            if (p > 0.001f) {
                drawArc(
                    color = color,
                    startAngle = -90f + i * per + gap / 2,
                    sweepAngle = (per - gap).coerceAtLeast(1f) * p,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(sw, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/**
 * A glass of water: three drifting wave layers, rising bubbles, a glassy highlight,
 * and, each time it fills up, a drop falls in, the surface sloshes and ripples spread.
 */
@Composable
fun WaterGlass(
    fraction: Float,
    modifier: Modifier = Modifier,
    topRadius: Dp = 10.dp,
    bottomRadius: Dp = 18.dp,
    showBubbles: Boolean = false,
) {
    val target = fraction.coerceIn(0f, 1f)
    val level by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessVeryLow),
        label = "level",
    )
    val slosh = remember { Animatable(0f) }
    val drop = remember { Animatable(1f) }
    var last by remember { mutableFloatStateOf(target) }
    LaunchedEffect(target) {
        val rose = target > last + 0.001f
        last = target
        if (rose) {
            launch {
                drop.snapTo(0f)
                drop.animateTo(1f, tween(1100, easing = LinearEasing))
            }
            launch {
                kotlinx.coroutines.delay(330)
                slosh.snapTo(1f)
                slosh.animateTo(0f, tween(1600, easing = FastOutSlowInEasing))
            }
        }
    }
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3400, easing = LinearEasing)), label = "p1")
    val phase2 by t.animateFloat(1f, 0f, infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "p2")
    val phase3 by t.animateFloat(0f, 1f, infiniteRepeatable(tween(8000, easing = LinearEasing)), label = "p3")
    val bubble by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "b")
    val deep = Color(0xFF0A6FE0)
    val water = Color(0xFF1E90FF)
    val light = Color(0xFF6CC0FF)
    Canvas(modifier) {
        val tr = topRadius.toPx()
        val br = bottomRadius.toPx()
        val shape = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f, top = 0f, right = size.width, bottom = size.height,
                    topLeftCornerRadius = CornerRadius(tr), topRightCornerRadius = CornerRadius(tr),
                    bottomLeftCornerRadius = CornerRadius(br), bottomRightCornerRadius = CornerRadius(br),
                ),
            )
        }
        val surface = size.height * (1f - level)
        val sl = slosh.value
        clipPath(shape) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFFF8FBFF), Color(0xFFEEF5FF))))
            if (level > 0.002f) {
                val calm = if (level > 0.98f) 0.4f else 1f
                val amp = 3.5.dp.toPx() * calm * (1f + sl * 2.2f)
                fun wave(ph: Float, a: Float, waves: Float, lift: Float): Path = Path().apply {
                    moveTo(0f, size.height)
                    val base = surface + lift
                    lineTo(0f, base)
                    val steps = 28
                    for (s in 0..steps) {
                        val x = size.width * s / steps
                        val k = x / size.width
                        // The slosh tilts the surface side to side as it settles.
                        val tilt = sl * a * 1.4f * (k - 0.5f) * 2f * sin(sl * 9f)
                        val y = base + a * sin(k * waves * 2f * PI.toFloat() + ph * 2f * PI.toFloat()) + tilt
                        lineTo(x, y)
                    }
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(wave(phase3, amp * 0.8f, 0.8f, -amp * 0.6f), light.copy(alpha = 0.35f))
                drawPath(wave(phase2, amp, 1.2f, -amp * 0.2f), water.copy(alpha = 0.5f))
                drawPath(
                    wave(phase, amp, 1f, 0f),
                    Brush.verticalGradient(listOf(water, deep), startY = surface, endY = size.height),
                )
                if (showBubbles) {
                    val travel = (size.height - surface).coerceAtLeast(1f)
                    listOf(
                        Triple(0.24f, 0f, 3.2f), Triple(0.62f, 0.35f, 2.2f), Triple(0.45f, 0.7f, 4f),
                        Triple(0.78f, 0.15f, 2.6f), Triple(0.34f, 0.55f, 1.8f),
                    ).forEach { (xf, off, r) ->
                        val p = (bubble + off) % 1f
                        val y = size.height - p * travel
                        val x = size.width * xf + sin(p * 12f + off * 10f) * 3.dp.toPx()
                        if (y > surface + 6f) {
                            drawCircle(Color.White.copy(alpha = 0.55f * (1f - p)), r.dp.toPx(), Offset(x, y), style = Stroke(1.dp.toPx()))
                        }
                    }
                }
            }
            // Falling drop, then rings spreading on the surface.
            val d = drop.value
            if (d < 1f) {
                val fall = (d / 0.3f).coerceAtMost(1f)
                if (d < 0.3f) {
                    val y = -8.dp.toPx() + (surface + 8.dp.toPx()) * fall * fall
                    val r = 4.dp.toPx()
                    val tear = Path().apply {
                        moveTo(size.width / 2, y - r * 2.2f)
                        cubicTo(size.width / 2 + r * 1.1f, y - r * 0.6f, size.width / 2 + r, y + r, size.width / 2, y + r)
                        cubicTo(size.width / 2 - r, y + r, size.width / 2 - r * 1.1f, y - r * 0.6f, size.width / 2, y - r * 2.2f)
                        close()
                    }
                    drawPath(tear, water)
                } else {
                    val q = (d - 0.3f) / 0.7f
                    for (i in 0..1) {
                        val qi = (q - i * 0.18f).coerceIn(0f, 1f)
                        if (qi > 0f) {
                            val w = size.width * 0.8f * qi
                            drawOval(
                                Color.White.copy(alpha = 0.7f * (1f - qi)),
                                topLeft = Offset(size.width / 2 - w / 2, surface - w * 0.08f),
                                size = Size(w, w * 0.16f),
                                style = Stroke(1.5.dp.toPx()),
                            )
                        }
                    }
                    // A few droplets splash up.
                    val sp = (q / 0.5f).coerceAtMost(1f)
                    if (q < 0.5f) {
                        listOf(-1f, -0.4f, 0.5f, 1f).forEachIndexed { i, dir ->
                            val x = size.width / 2 + dir * size.width * 0.22f * sp
                            val y = surface - sin(sp * PI.toFloat()) * (10 + i * 3).dp.toPx()
                            drawCircle(water.copy(alpha = 1f - sp), 2.dp.toPx(), Offset(x, y))
                        }
                    }
                }
            }
            // Glassy highlight on the left side.
            drawRoundRect(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.05f))),
                topLeft = Offset(size.width * 0.12f, size.height * 0.1f),
                size = Size(size.width * 0.07f, size.height * 0.7f),
                cornerRadius = CornerRadius(size.width * 0.04f),
            )
        }
        drawPath(shape, Color(0xFFCFE4FF), style = Stroke(2.dp.toPx()))
    }
}

/** A number that rolls up or down when it changes. */
@Composable
fun RollingNumber(value: Int, style: TextStyle, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            val up = targetState > initialState
            (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                (slideOutVertically { if (up) -it else it } + fadeOut())
        },
        label = "number",
        modifier = modifier,
    ) { Text(it.toString(), style = style) }
}

/** iOS-style segmented control with a sliding white thumb. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = 34.dp) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(Palette.Bg)
            .padding(3.dp),
    ) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), label = "thumb")
        Box(
            Modifier
                .offset { IntOffset(x.roundToPx(), 0) }
                .width(w)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { i, label ->
                val color by animateColorAsState(if (i == selected) Palette.Ink else Palette.Muted, label = "seg")
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxHeight().pressable(role = Role.Tab) { onSelect(i) },
                ) {
                    Text(label, fontSize = 14.sp, color = color, fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

/** Small pill used for choices like 顺畅 / 偏干 / 偏稀. */
@Composable
fun ChoicePill(label: String, selected: Boolean, color: Color, ink: Color, tint: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) color else Color.White, label = "pill")
    val fg by animateColorAsState(if (selected) Color.White else ink, label = "pillText")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(30.dp)
            .pressable(role = Role.RadioButton, onClick = onClick)
            .clip(RoundedCornerShape(15.dp))
            .background(bg)
            .border(1.dp, if (selected) color else tint, RoundedCornerShape(15.dp))
            .padding(horizontal = 12.dp),
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg) }
}
