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
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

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
fun IconTile(path: String, color: Color, tint: Color, size: Dp = 40.dp, iconSize: Dp = 20.dp) {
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

/** Fades and floats a block in, one after another by [index]. */
fun Modifier.appear(index: Int = 0): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 55L)
        progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow))
    }
    graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * 48f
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
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.Card),
        content = content,
    )
}

/** Round check button: outline when open, fills with the habit color and pops a tick when done. */
@Composable
fun CheckCircle(done: Boolean, color: Color, highlight: Boolean, onClick: () -> Unit, label: String) {
    val bg by animateColorAsState(if (done) color else Color.White, tween(220), label = "bg")
    val border by animateColorAsState(if (done) color else if (highlight) Palette.Ink else Palette.Off, tween(220), label = "border")
    val pulse = rememberInfiniteTransition(label = "pulse")
    val ring by pulse.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "ring",
    )
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
        if (highlight && !done) {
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
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .pressable(pressedScale = 0.85f, role = Role.Checkbox, onClick = onClick)
                .clip(CircleShape)
                .background(bg)
                .border(2.dp, border, CircleShape),
        ) {
            AnimatedVisibility(
                visible = done,
                enter = scaleIn(spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium)) + fadeIn(),
                exit = scaleOut(tween(120)) + fadeOut(tween(120)),
            ) { SvgIcon(IconPaths.CHECK, Color.White, size = 18.dp, stroke = 3.2f) }
        }
    }
}

/** Ring made of one colored segment per item; each segment draws itself in when done. */
@Composable
fun SegmentRing(segments: List<Pair<Color, Boolean>>, modifier: Modifier = Modifier, strokeWidth: Dp = 10.dp) {
    val progress = segments.mapIndexed { i, (_, done) ->
        key(i) {
            animateFloatAsState(
                targetValue = if (done) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessVeryLow),
                label = "seg$i",
            ).value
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
            val p = progress[i]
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

/** A glass that fills with gently moving water. */
@Composable
fun WaterGlass(
    fraction: Float,
    modifier: Modifier = Modifier,
    topRadius: Dp = 10.dp,
    bottomRadius: Dp = 18.dp,
    showBubbles: Boolean = false,
) {
    val level by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessVeryLow),
        label = "level",
    )
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "p1")
    val phase2 by t.animateFloat(0f, 1f, infiniteRepeatable(tween(6200, easing = LinearEasing)), label = "p2")
    val bubble by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "b")
    val water = Color(0xFF1E90FF)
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
        clipPath(shape) {
            drawRect(Color(0xFFF6FAFF))
            if (level > 0.002f) {
                val surface = size.height * (1f - level)
                val amp = 4.dp.toPx() * (if (level > 0.98f) 0.4f else 1f)
                fun wave(ph: Float, a: Float, flip: Float): Path = Path().apply {
                    moveTo(0f, size.height)
                    lineTo(0f, surface)
                    val steps = 24
                    for (s in 0..steps) {
                        val x = size.width * s / steps
                        val y = surface + flip * a * sin((x / size.width * 2f * PI.toFloat()) + ph * 2f * PI.toFloat())
                        lineTo(x, y)
                    }
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(wave(phase2, amp, -1f), water.copy(alpha = 0.4f))
                drawPath(wave(phase, amp, 1f), water)
                if (showBubbles) {
                    val travel = (size.height - surface).coerceAtLeast(1f)
                    listOf(0.28f to 0f, 0.62f to 0.4f, 0.45f to 0.7f).forEach { (xf, off) ->
                        val p = (bubble + off) % 1f
                        val y = size.height - p * travel
                        if (y > surface + 6f) drawCircle(Color.White.copy(alpha = 0.7f * (1f - p)), 3.dp.toPx(), Offset(size.width * xf, y))
                    }
                }
            }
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
                .offset(x = x)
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
