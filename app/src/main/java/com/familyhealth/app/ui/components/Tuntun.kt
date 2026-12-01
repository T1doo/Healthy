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
import androidx.compose.foundation.layout.size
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
 */
@Composable
fun Tuntun(pose: Pose, size: Dp, modifier: Modifier = Modifier, still: Boolean = false) {
    val pop = remember(pose) { Animatable(0.6f) }
    LaunchedEffect(pose) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f)) }
    val t = rememberInfiniteTransition(label = "tuntun")
    val breath by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "breath")
    Image(
        painter = painterResource(pose.res),
        contentDescription = pose.label,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val b = if (still) 0f else breath
                transformOrigin = TransformOrigin(0.5f, 1f)
                scaleX = pop.value * (1f + 0.015f * b)
                scaleY = pop.value * (1f - 0.015f * b + 0.03f * b)
            },
    )
}

/** Round avatar: 豚豚's bust on the mint icon background. */
@Composable
fun TuntunAvatar(size: Dp, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier.size(size).clip(CircleShape).background(TuntunMint),
    ) {
        Image(
            painter = painterResource(R.drawable.tuntun_bust),
            contentDescription = "豚豚",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size * 0.98f),
        )
    }
}
