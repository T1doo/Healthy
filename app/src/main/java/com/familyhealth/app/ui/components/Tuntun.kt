package com.familyhealth.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.familyhealth.app.R

/** 豚豚, the app's capybara mascot. Each pose is a transparent 3D illustration. */
enum class Pose(@DrawableRes val res: Int, val label: String) {
    Standard(R.drawable.tuntun_standard, "豚豚"),
    Hello(R.drawable.tuntun_hello, "豚豚在打招呼"),
    Wakeup(R.drawable.tuntun_wakeup, "豚豚在伸懒腰"),
    Brush(R.drawable.tuntun_brush, "豚豚在刷牙"),
    Drink(R.drawable.tuntun_drink, "豚豚在喝水"),
    Eat(R.drawable.tuntun_eat, "豚豚在吃饭"),
    Medicine(R.drawable.tuntun_medicine, "豚豚在吃药"),
    Exercise(R.drawable.tuntun_exercise, "豚豚在运动"),
    Rehab(R.drawable.tuntun_rehab, "豚豚在做康复"),
    Reminder(R.drawable.tuntun_reminder, "豚豚举着闹钟"),
    Cheer(R.drawable.tuntun_cheer, "豚豚在欢呼"),
    Love(R.drawable.tuntun_love, "豚豚抱着爱心"),
    Think(R.drawable.tuntun_think, "豚豚在思考"),
    Peek(R.drawable.tuntun_peek, "豚豚在探头"),
    Goodnight(R.drawable.tuntun_goodnight, "豚豚说晚安"),
    Sleep(R.drawable.tuntun_sleep, "豚豚在睡觉"),
    Bust(R.drawable.tuntun_bust, "豚豚"),
}

/** Mint gradient that matches the launcher icon. */
val TuntunMint = Brush.verticalGradient(listOf(Color(0xFFECF7E4), Color(0xFFCDEAC0)))

/**
 * The mascot with a little life: it pops in, then breathes gently (a soft squash from the
 * feet so it never looks like it is floating). [still] turns the idle motion off.
 *
 * Tapping it makes 豚豚 squish, hop and wiggle, with a short vibration and a few hearts
 * floating up. Every third tap it does a happy spin instead. Pass [onTap] to also act on it.
 */
@Composable
fun Tuntun(pose: Pose, size: Dp, modifier: Modifier = Modifier, still: Boolean = false, onTap: (() -> Unit)? = null) {
    val pop = remember(pose) { Animatable(0.6f) }
    LaunchedEffect(pose) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f)) }
    val t = rememberInfiniteTransition(label = "tuntun")
    val breath by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "breath")
    val squish = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    val tilt = remember { Animatable(0f) }
    val spin = remember { Animatable(0f) }
    val hearts = remember { Animatable(1f) }
    var taps by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    Box(contentAlignment = Alignment.BottomCenter, modifier = modifier.size(size)) {
        // Hearts that float up from 豚豚's head after a tap.
        if (hearts.value < 1f) {
            val h = hearts.value
            listOf(-0.22f to 0f, 0.05f to 0.15f, 0.26f to 0.3f).forEach { (dx, delay) ->
                val k = ((h - delay) / (1f - delay)).coerceIn(0f, 1f)
                if (k > 0f) Text(
                    "♥",
                    color = Color(0xFFFF7A93).copy(alpha = (1f - k) * 0.95f),
                    fontSize = (size.value * 0.13f).sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            translationX = size.toPx() * dx
                            translationY = size.toPx() * (0.18f - 0.32f * k)
                            scaleX = 0.6f + 0.6f * k; scaleY = scaleX
                        },
                )
            }
        }
        Image(
            painter = painterResource(pose.res),
            contentDescription = pose.label,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(onTap) {
                    detectTapGestures {
                        taps++
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTap?.invoke()
                        val n = taps
                        scope.launch {
                            hearts.snapTo(0f)
                            hearts.animateTo(1f, tween(1100))
                        }
                        scope.launch {
                            squish.snapTo(1f)
                            squish.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 420f))
                        }
                        scope.launch {
                            hop.animateTo(1f, tween(140))
                            hop.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 380f))
                        }
                        scope.launch {
                            if (n % 3 == 0) {
                                spin.snapTo(0f)
                                spin.animateTo(360f, tween(620))
                                spin.snapTo(0f)
                            } else {
                                tilt.animateTo(if (n % 2 == 0) -9f else 9f, tween(90))
                                tilt.animateTo(0f, spring(dampingRatio = 0.25f, stiffness = 300f))
                            }
                        }
                    }
                }
                .graphicsLayer {
                    val b = if (still) 0f else breath
                    val q = squish.value
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    scaleX = pop.value * (1f + 0.015f * b + 0.12f * q)
                    scaleY = pop.value * (1f + 0.015f * b - 0.12f * q)
                    translationY = -size.toPx() * 0.12f * hop.value
                    rotationZ = tilt.value
                    rotationY = spin.value
                    cameraDistance = 12f * density
                },
        )
    }
}

/** Round avatar: 豚豚's bust on the mint icon background. It nods when tapped. */
@Composable
fun TuntunAvatar(size: Dp, modifier: Modifier = Modifier, onTap: (() -> Unit)? = null) {
    val nod = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = nod.value; scaleX = 1f + 0.004f * kotlin.math.abs(nod.value); scaleY = scaleX }
            .let { m ->
                if (onTap == null) m else m.pointerInput(onTap) {
                    detectTapGestures {
                        scope.launch {
                            nod.animateTo(-12f, tween(80))
                            nod.animateTo(0f, spring(dampingRatio = 0.25f, stiffness = 320f))
                        }
                        onTap()
                    }
                }
            }
            .clip(CircleShape)
            .background(TuntunMint),
    ) {
        Image(
            painter = painterResource(R.drawable.tuntun_bust),
            contentDescription = "豚豚",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size * 0.98f),
        )
    }
}
