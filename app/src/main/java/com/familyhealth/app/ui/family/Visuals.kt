package com.familyhealth.app.ui.family

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Category
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

const val HEART = "M12 20s-7-4.4-7-10a4 4 0 0 1 7 -2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z"

private val memberColors = listOf(Category.Water, Category.Meal, Category.Gut, Category.Sleep, Category.Mood, Category.Med, Category.Wash)

/** A stable color for each family member. */
fun memberCategory(userId: String, color: String = ""): Category =
    runCatching { Category.valueOf(color) }.getOrNull()?.takeIf { color.isNotEmpty() && it != Category.Water }
        ?: memberColors[abs(userId.hashCode()) % memberColors.size]

/** Rounded square with the first character of the name on the member's color. */
@Composable
fun Avatar(name: String, userId: String, size: Dp = 40.dp, color: String = "", ring: Boolean = false) {
    val specs by com.familyhealth.app.ui.components.Avatars.byUser.collectAsState()
    val spec = specs[userId].orEmpty()
    if (spec.isEmpty()) LetterAvatar(name, userId, size, color, ring)
    else Box(
        modifier = if (ring) Modifier.border(2.dp, Color.White, RoundedCornerShape(size * 0.32f)).padding(1.dp) else Modifier,
    ) {
        com.familyhealth.app.ui.components.AvatarPicture(spec, if (ring) size - 2.dp else size) { LetterAvatar(name, userId, size, color, ring) }
    }
}

@Composable
private fun LetterAvatar(name: String, userId: String, size: Dp, color: String, ring: Boolean) {
    val cat = memberCategory(userId, color)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(Brush.linearGradient(listOf(cat.color, cat.ink)))
            .then(if (ring) Modifier.border(2.dp, Color.White, RoundedCornerShape(size * 0.32f)) else Modifier),
    ) {
        Text(
            name.trim().take(1).ifEmpty { "家" },
            color = Color.White,
            fontSize = (size.value * 0.42f).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Four family-colored dots circling a breathing heart. */
@Composable
fun FamilyOrbit(size: Dp = 104.dp) {
    val t = rememberInfiniteTransition(label = "orbit")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(18000, easing = LinearEasing)), label = "a")
    val breathe by t.animateFloat(1f, 1.08f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "b")
    val dots = listOf(Category.Meal.color, Category.Water.color, Category.Gut.color, Category.Sleep.color)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2 - 8.dp.toPx()
            drawCircle(Palette.Hairline, r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            dots.forEachIndexed { i, c ->
                val a = Math.toRadians((angle + i * 90.0) - 90.0)
                drawCircle(c, 7.dp.toPx(), center + Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat()))
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.48f)
                .graphicsLayer { scaleX = breathe; scaleY = breathe }
                .clip(RoundedCornerShape(size * 0.15f))
                .background(Palette.Ink),
        ) { SvgIcon(HEART, Color.White, size = size * 0.25f) }
    }
}
