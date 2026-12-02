package com.familyhealth.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.R
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** A shortcut in the long-press menu of the 豚豚 button. */
data class TuntunShortcut(val id: String, val label: String, val icon: String, val cat: Category)

val tuntunShortcuts = listOf(
    TuntunShortcut("photo", "拍照记一餐", IconPaths.CAMERA, Category.Meal),
    TuntunShortcut("diary", "写今天日记", IconPaths.NOTE, Category.Mood),
    TuntunShortcut("todo", "新建待办", IconPaths.TODO, Category.Water),
    TuntunShortcut("habit", "新建打卡", IconPaths.STAR, Category.Med),
)

/**
 * The raised 豚豚 in the middle of the bottom bar, the way into 豚豚 from anywhere.
 *
 * It breathes, tilts its head now and then and, when it has something to say, shows a speech
 * bubble and a soft pulsing halo. A tap squashes it and opens the chat; a long press opens
 * four shortcuts.
 */
@Composable
fun TuntunButton(
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 60.dp,
    bubble: String? = null,
) {
    val t = rememberInfiniteTransition(label = "tt")
    val breath by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    // One slow cycle: a little head tilt and bob in its first part, then rest.
    val cycle by t.animateFloat(0f, 1f, infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "cycle")
    val halo by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "halo")
    val squish = remember { Animatable(0f) }
    val spin = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var taps by remember { mutableStateOf(0) }

    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size + 18.dp)) {
        // Halo: rings that grow and fade, only while there is something to say.
        if (bubble != null) {
            Box(
                Modifier.size(size).drawBehind {
                    for (k in 0..1) {
                        val p = (halo + k * 0.5f) % 1f
                        drawCircle(
                            color = Color(0xFF34C759).copy(alpha = (1f - p) * 0.35f),
                            radius = this.size.minDimension / 2f * (1f + 0.45f * p),
                            style = Stroke(width = 3.dp.toPx() * (1f - p) + 0.5f),
                        )
                    }
                },
            )
        }
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    val k = (cycle * 4f).coerceAtMost(1f)
                    val wave = sin(k * 2 * PI).toFloat()
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    rotationZ = wave * 6f
                    translationY = -kotlin.math.abs(wave) * 3.dp.toPx()
                    val q = squish.value
                    scaleX = 1f + 0.02f * breath + 0.14f * q
                    scaleY = 1f + 0.02f * breath - 0.14f * q
                    rotationY = spin.value
                    cameraDistance = 12f * density
                }
                .shadow(10.dp, CircleShape, ambientColor = Color(0xFF34C759), spotColor = Color(0xFF34C759))
                .clip(CircleShape)
                .background(TuntunMint)
                .border(3.dp, Color.White, CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            scope.launch { squish.animateTo(0.6f, tween(90)) }
                            tryAwaitRelease()
                            scope.launch { squish.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 420f)) }
                        },
                        onTap = {
                            taps++
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (taps % 5 == 0) scope.launch { spin.snapTo(0f); spin.animateTo(360f, tween(600)); spin.snapTo(0f) }
                            scope.launch { delay(120); onOpen() }
                        },
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPress()
                        },
                    )
                },
        ) {
            Image(
                painterResource(R.drawable.tuntun_bust), "豚豚",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size * 0.96f),
            )
        }
        AnimatedVisibility(
            bubble != null,
            enter = scaleIn(spring(dampingRatio = 0.5f), transformOrigin = TransformOrigin(0f, 1f)) + fadeIn(),
            exit = scaleOut(transformOrigin = TransformOrigin(0f, 1f)) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).offset(x = 40.dp, y = (-26).dp),
        ) {
            Text(
                bubble.orEmpty(),
                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomEnd = 10.dp, bottomStart = 3.dp))
                    .background(Palette.Ink)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** What 豚豚 says in its bubble right after the app opens, by time of day. */
fun tuntunHello(now: LocalTime = LocalTime.now()): String = when (now.hour) {
    in 5..9 -> "早上好呀"
    in 10..10 -> "记得喝水哦"
    in 11..13 -> "午饭吃了吗"
    in 14..17 -> "下午好呀"
    in 18..20 -> "晚饭吃了吗"
    else -> "该休息啦"
}

/**
 * The long-press menu: four shortcuts that spring out in an arc above the button,
 * over a dimmed screen. Tap outside to close.
 */
@Composable
fun TuntunMenu(visible: Boolean, bottomOffset: Dp, onPick: (TuntunShortcut) -> Unit, onDismiss: () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
        ) {
            val radius = 118.dp
            tuntunShortcuts.forEachIndexed { i, s ->
                val pop = remember { Animatable(0f) }
                LaunchedEffect(visible) {
                    if (visible) {
                        pop.snapTo(0f)
                        delay(i * 45L)
                        pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f))
                    }
                }
                // Spread from 160° (left) to 20° (right) above the button.
                val angle = (160.0 - i * (140.0 / (tuntunShortcuts.size - 1))) * PI / 180.0
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomOffset)
                        .offset {
                            val r = radius.toPx() * pop.value
                            IntOffset((cos(angle) * r).roundToInt(), (-sin(angle) * r).roundToInt())
                        }
                        .graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) }
                        .pressable(pressedScale = 0.85f) { onPick(s) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(54.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(Color.White),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).background(s.cat.tint)) {
                            SvgIcon(s.icon, s.cat.color, size = 22.dp, stroke = 2.2f)
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        s.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
