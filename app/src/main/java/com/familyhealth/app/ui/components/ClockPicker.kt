package com.familyhealth.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 豚豚's own time picker: a round clock face you tap or drag, a big digital time on top,
 * and 上午/下午. Picking the hour slides on to the minutes by itself.
 *
 * Use [rememberClockPicker] from any screen:
 * ```
 * val pickTime = rememberClockPicker(accent)
 * pickTime(LocalTime.of(8, 0), "提醒时间") { t -> … }
 * ```
 */
@Composable
fun rememberClockPicker(accent: Color = Palette.Ink): (LocalTime, String, (LocalTime) -> Unit) -> Unit {
    var request by remember { mutableStateOf<Triple<LocalTime, String, (LocalTime) -> Unit>?>(null) }
    request?.let { (start, title, done) ->
        ClockPicker(
            initial = start, title = title, accent = accent,
            onDismiss = { request = null },
            onPick = { request = null; done(it) },
        )
    }
    return remember {
        { start: LocalTime, title: String, done: (LocalTime) -> Unit -> request = Triple(start, title, done) }
    }
}

private enum class Mode { Hour, Minute }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClockPicker(
    initial: LocalTime,
    title: String,
    accent: Color = Palette.Ink,
    onDismiss: () -> Unit,
    onPick: (LocalTime) -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var hour by remember { mutableIntStateOf(initial.hour) }
    var minute by remember { mutableIntStateOf(initial.minute) }
    var mode by remember { mutableStateOf(Mode.Hour) }
    val tint = accent.copy(alpha = 0.12f)

    fun close(then: () -> Unit) {
        scope.launch { state.hide() }.invokeOnCompletion { then() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 18.dp).navigationBarsPadding(),
        ) {
            Text(title, style = Type.Section)
            Spacer(Modifier.height(2.dp))
            Text(friendly(hour, minute), style = Type.Small)
            Spacer(Modifier.height(14.dp))

            // Big digital time: tap the hours or the minutes to set that part.
            Row(verticalAlignment = Alignment.CenterVertically) {
                DigitBox(hour, mode == Mode.Hour, accent, tint) { mode = Mode.Hour }
                BlinkColon(accent)
                DigitBox(minute, mode == Mode.Minute, accent, tint) { mode = Mode.Minute }
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HalfPill("上午", hour < 12, accent, tint) { if (hour >= 12) hour -= 12 }
                    HalfPill("下午", hour >= 12, accent, tint) { if (hour < 12) hour += 12 }
                }
            }
            Spacer(Modifier.height(18.dp))

            Dial(
                mode = mode, hour = hour, minute = minute, accent = accent, tint = tint,
                onHour = { hour = it },
                onMinute = { minute = it },
                onHourDone = {
                    scope.launch {
                        delay(260)
                        mode = Mode.Minute
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (mode == Mode.Hour) "转一转选几点，松手就到分钟" else "再选几分，点外圈或拖动指针",
                style = Type.Tiny,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .pressable { close(onDismiss) }
                        .clip(RoundedCornerShape(24.dp))
                        .background(Palette.Field),
                ) { Text("取消", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.Muted) }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(2f)
                        .height(48.dp)
                        .pressable { close { onPick(LocalTime.of(hour, minute)) } }
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.82f)))),
                ) { Text("就这个时间", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            }
        }
    }
}

/** "早上 7:30"-style words for the chosen time, easier to read than 24-hour numbers. */
private fun friendly(h: Int, m: Int): String {
    val part = when (h) {
        in 0..4 -> "凌晨"
        in 5..8 -> "早上"
        in 9..11 -> "上午"
        12 -> "中午"
        in 13..17 -> "下午"
        else -> "晚上"
    }
    val h12 = if (h % 12 == 0) 12 else h % 12
    return if (m == 0) "$part $h12 点整" else "$part $h12 点 $m 分"
}

@Composable
private fun DigitBox(value: Int, active: Boolean, accent: Color, tint: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) tint else Palette.Field, tween(220), label = "digitBg")
    val ink by animateColorAsState(if (active) accent else Palette.Ink, tween(220), label = "digitInk")
    val lift by animateFloatAsState(if (active) 1.04f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "digitLift")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .scale(lift)
            .size(width = 92.dp, height = 76.dp)
            .pressable(onClick = onClick)
            .clip(RoundedCornerShape(22.dp))
            .background(bg),
    ) {
        // Digits roll up when the number grows and down when it shrinks.
        AnimatedContent(
            value,
            transitionSpec = {
                val up = targetState > initialState
                (slideInVertically(tween(200, easing = FastOutSlowInEasing)) { if (up) it / 2 else -it / 2 } + fadeIn(tween(160))) togetherWith
                    (slideOutVertically(tween(160)) { if (up) -it / 2 else it / 2 } + fadeOut(tween(120)))
            },
            label = "digit",
        ) { v ->
            Text("%02d".format(v), fontSize = 46.sp, fontWeight = FontWeight.Bold, color = ink, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun BlinkColon(accent: Color) {
    val dot = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        while (true) {
            dot.animateTo(0.25f, tween(700))
            dot.animateTo(1f, tween(700))
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(26.dp).graphicsLayer { alpha = dot.value },
    ) {
        Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(accent))
        Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(accent))
    }
}

@Composable
private fun HalfPill(label: String, on: Boolean, accent: Color, tint: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) accent else Palette.Field, tween(220), label = "halfBg")
    val ink by animateColorAsState(if (on) Color.White else Palette.Muted, tween(220), label = "halfInk")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = 58.dp, height = 35.dp)
            .pressable(pressedScale = 0.9f, onClick = onClick)
            .clip(RoundedCornerShape(12.dp))
            .background(bg),
    ) { Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink) }
}

/**
 * The round face. Hour mode shows 1–12 (上午/下午 decides which half of the day);
 * minute mode shows 00, 05 … 55 and snaps to whole minutes while dragging.
 */
@Composable
private fun Dial(
    mode: Mode,
    hour: Int,
    minute: Int,
    accent: Color,
    tint: Color,
    onHour: (Int) -> Unit,
    onMinute: (Int) -> Unit,
    onHourDone: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val dialScope = rememberCoroutineScope()
    // The pointer handler lives across recompositions, so it reads the latest values through these.
    val curHour by rememberUpdatedState(hour)
    val curMinute by rememberUpdatedState(minute)
    val setHour by rememberUpdatedState(onHour)
    val setMinute by rememberUpdatedState(onMinute)
    val hourDone by rememberUpdatedState(onHourDone)
    val density = LocalDensity.current
    val dialSize = 268.dp
    val radiusPx = with(density) { (dialSize / 2 - 30.dp).toPx() }

    // Where the hand points, in degrees clockwise from 12 o'clock. It always turns the short way round.
    fun targetAngle() = if (mode == Mode.Hour) (hour % 12) * 30f else minute * 6f
    val angle = remember { Animatable(targetAngle()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(mode, hour, minute) {
        if (dragging) return@LaunchedEffect
        val to = targetAngle()
        var diff = (to - angle.value) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        angle.animateTo(angle.value + diff, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
    }
    // The bubble on the hand pops a little each time the value changes.
    val pop = remember { Animatable(1f) }
    LaunchedEffect(hour, minute) {
        pop.snapTo(0.86f)
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
    }
    // A soft breathing glow behind the face.
    val glow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            glow.animateTo(1f, tween(1800, easing = FastOutSlowInEasing))
            glow.animateTo(0f, tween(1800, easing = FastOutSlowInEasing))
        }
    }

    val half = hour >= 12
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(dialSize)
            .semantics { contentDescription = "时间表盘，" + friendly(hour, minute) }
            .pointerInput(mode, half) {
                fun degAt(pos: Offset): Float {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    return ((Math.toDegrees(atan2((pos.x - c.x).toDouble(), -(pos.y - c.y).toDouble())) + 360) % 360).toFloat()
                }
                fun valueAt(deg: Float): Int =
                    if (mode == Mode.Hour) ((deg / 30f).roundToInt() % 12) + if (half) 12 else 0
                    else (deg / 6f).roundToInt() % 60
                var lastValue = 0
                fun follow(pos: Offset) {
                    val deg = degAt(pos)
                    val v = valueAt(deg)
                    lastValue = v
                    if (mode == Mode.Hour) {
                        if (v != curHour) { setHour(v); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    } else if (v != curMinute) {
                        setMinute(v)
                        if (v % 5 == 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    // While dragging, the hand sits right under the finger; the number snaps.
                    var diff = (deg - angle.value) % 360f
                    if (diff > 180f) diff -= 360f
                    if (diff < -180f) diff += 360f
                    dialScope.launch { angle.snapTo(angle.value + diff) }
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    dragging = true
                    follow(down.position)
                    var moved = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull() ?: break
                        if (!ch.pressed) break
                        ch.consume()
                        moved = true
                        follow(ch.position)
                    }
                    dragging = false
                    // Let go: the hand settles onto the number it chose.
                    run {
                        val snapped = if (mode == Mode.Hour) (lastValue % 12) * 30f else lastValue * 6f
                        var diff = (snapped - angle.value) % 360f
                        if (diff > 180f) diff -= 360f
                        if (diff < -180f) diff += 360f
                        dialScope.launch { angle.animateTo(angle.value + diff, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium)) }
                    }
                    if (mode == Mode.Hour) hourDone()
                    if (!moved) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = size.minDimension / 2
            // Breathing halo.
            drawCircle(
                Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.10f + 0.06f * glow.value), Color.Transparent),
                    center = c, radius = r,
                ),
                radius = r,
            )
            // The face: a soft tinted disc with a white rim.
            drawCircle(
                // White in the middle, a whisper of the item's colour at the rim.
                Brush.radialGradient(listOf(Color.White, Color.White, accent.copy(alpha = 0.10f)), center = c, radius = r * 0.94f),
                radius = r * 0.94f,
            )
            drawCircle(accent.copy(alpha = 0.14f), radius = r * 0.94f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()))
            // Ticks: 60 small ones, every fifth a little longer.
            for (i in 0 until 60) {
                val major = i % 5 == 0
                rotate(i * 6f, c) {
                    drawLine(
                        if (major) accent.copy(alpha = 0.35f) else Palette.Off.copy(alpha = 0.7f),
                        start = Offset(c.x, c.y - r * 0.92f + 2.dp.toPx()),
                        end = Offset(c.x, c.y - r * 0.92f + (if (major) 9.dp else 5.dp).toPx()),
                        strokeWidth = (if (major) 2.dp else 1.2.dp).toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            // The hand and its bubble.
            val a = Math.toRadians(angle.value.toDouble())
            val tip = Offset(c.x + (radiusPx * sin(a)).toFloat(), c.y - (radiusPx * cos(a)).toFloat())
            drawLine(
                Brush.linearGradient(listOf(accent.copy(alpha = 0.35f), accent), start = c, end = tip),
                start = c, end = tip, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
            )
            drawCircle(accent.copy(alpha = 0.18f), radius = 30.dp.toPx() * pop.value, center = tip)
            drawCircle(accent, radius = 22.dp.toPx() * pop.value, center = tip)
            if (mode == Mode.Minute && minute % 5 != 0) drawCircle(Color.White, radius = 3.dp.toPx(), center = tip)
            // Centre: a little sprout, like the one on 豚豚's head.
            drawCircle(accent, radius = 6.dp.toPx(), center = c)
            drawCircle(Color.White, radius = 2.5.dp.toPx(), center = c)
            val leaf = Size(9.dp.toPx(), 5.dp.toPx())
            rotate(-28f, Offset(c.x, c.y - 9.dp.toPx())) {
                drawOval(Color(0xFF7CC36B), topLeft = Offset(c.x - leaf.width, c.y - 12.dp.toPx()), size = leaf)
            }
            rotate(28f, Offset(c.x, c.y - 9.dp.toPx())) {
                drawOval(Color(0xFF5FAE4F), topLeft = Offset(c.x, c.y - 12.dp.toPx()), size = leaf)
            }
        }

        // Numbers: they swap with a little zoom when switching between hours and minutes.
        AnimatedContent(
            mode,
            transitionSpec = {
                (scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.82f) + fadeIn(tween(200))) togetherWith
                    (scaleOut(tween(160), targetScale = 1.12f) + fadeOut(tween(140)))
            },
            label = "dialNumbers",
        ) { m ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val labels = if (m == Mode.Hour) (0 until 12).map { i -> i to (if (i == 0) 12 else i).toString() }
                else (0 until 12).map { i -> i * 5 to "%02d".format(i * 5) }
                labels.forEachIndexed { idx, (value, text) ->
                    val selected = if (m == Mode.Hour) hour % 12 == value else minute == value
                    val ink by animateColorAsState(if (selected) Color.White else Palette.Ink, tween(150), label = "num")
                    val deg = idx * 30.0 * PI / 180.0
                    val x = (radiusPx * sin(deg)).roundToInt()
                    val y = (-radiusPx * cos(deg)).roundToInt()
                    Text(
                        text,
                        fontSize = if (m == Mode.Hour) 18.sp else 15.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = ink,
                        modifier = Modifier.offset { IntOffset(x, y) },
                    )
                }
            }
        }
    }
}
