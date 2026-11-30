package com.familyhealth.app.ui.family

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun FamilyScreen(contentPadding: PaddingValues) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Text("家庭", style = Type.Title, modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp).appear(0))
        }
        item {
            Card(Modifier.appear(1)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 24.dp),
                ) {
                    Orbit()
                    Spacer(Modifier.size(18.dp))
                    Text("家庭群即将上线", style = Type.Section)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "下一版就能登录、建家庭群，\n家人在自己手机上就能看到你的打卡。",
                        style = Type.Small, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        val features = listOf(
            Triple(Category.Water, IconPaths.FAMILY, "群聊天" to "发文字、发图片，像微信一样"),
            Triple(Category.Meal, IconPaths.CHECK, "打卡卡片" to "打完卡自动发到群里，家人能点赞"),
            Triple(Category.Gut, IconPaths.CHART, "群空间" to "按天查看每个人的打卡和状态"),
        )
        features.forEachIndexed { i, (cat, icon, text) ->
            item {
                Card(Modifier.appear(i + 2)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                        IconTile(icon, cat.color, cat.tint, size = 40.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(text.first, style = Type.Label.copy())
                            Text(text.second, style = Type.Small)
                        }
                    }
                }
            }
        }
    }
}

/** Four family-colored dots circling a breathing heart, like the login screen. */
@Composable
private fun Orbit() {
    val t = rememberInfiniteTransition(label = "orbit")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(18000, easing = LinearEasing)), label = "a")
    val breathe by t.animateFloat(1f, 1.08f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "b")
    val dots = listOf(Category.Meal.color, Category.Water.color, Category.Gut.color, Category.Sleep.color)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(104.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2 - 8.dp.toPx()
            dots.forEachIndexed { i, c ->
                val a = Math.toRadians((angle + i * 90.0) - 90.0)
                drawCircle(c, 7.dp.toPx(), center + Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat()))
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(50.dp)
                .graphicsLayer { scaleX = breathe; scaleY = breathe }
                .clip(RoundedCornerShape(16.dp))
                .background(Palette.Ink),
        ) {
            SvgIcon("M12 20s-7-4.4-7-10a4 4 0 0 1 7 -2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z", Color.White, size = 26.dp)
        }
    }
}
