package com.familyhealth.app.ui.assistant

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlin.math.cos
import kotlin.math.sin

/** Where the personal AI health assistant will live; for now it previews what is coming. */
@Composable
fun AssistantScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("健康助手", onBack)
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
        ) {
            Card(Modifier.appear(0)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 24.dp)) {
                    Orb()
                    Spacer(Modifier.size(16.dp))
                    Text("你的专属健康助手", style = Type.Section)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "它会读懂你每天的打卡、饮食和记录，\n陪你聊天，帮你分析身体状况。正在准备中。",
                        style = Type.Small, textAlign = TextAlign.Center,
                    )
                }
            }
            listOf(
                Triple(Category.Water, "每日小结", "睡得怎样、吃得怎样、喝够水没有，一段话说清楚"),
                Triple(Category.Meal, "看图识餐", "拍一下饭菜，帮你估算营养是否均衡"),
                Triple(Category.Mood, "随时聊聊", "身体哪里不舒服、要注意什么，直接问它"),
                Triple(Category.Sleep, "趋势提醒", "最近睡得越来越晚？它会温柔地提醒你"),
            ).forEachIndexed { i, (c, title, sub) ->
                Card(Modifier.appear(i + 1)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.tint),
                        ) { SvgIcon(IconPaths.SPARK, c.color, size = 20.dp) }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, style = Type.Label)
                            Text(sub, style = Type.Small)
                        }
                    }
                }
            }
        }
    }
}

/** A soft, breathing gradient orb with small lights circling it. */
@Composable
private fun Orb() {
    val t = rememberInfiniteTransition(label = "orb")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "turn")
    val breathe by t.animateFloat(0.94f, 1.06f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "breathe")
    val colors = listOf(Category.Mood.color, Category.Sun.color, Category.Water.color, Category.Sleep.color)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(132.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2 - 8.dp.toPx()
            colors.forEachIndexed { i, c ->
                val a = Math.toRadians((turn + i * 90.0))
                drawCircle(c.copy(alpha = 0.8f), 5.dp.toPx(), center + Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat()))
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(84.dp)
                .graphicsLayer { scaleX = breathe; scaleY = breathe; rotationZ = turn }
                .clip(CircleShape)
                .background(Brush.sweepGradient(colors + colors.first())),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(70.dp).graphicsLayer { rotationZ = -turn }.clip(CircleShape).background(Color.White.copy(alpha = 0.88f)),
            ) { SvgIcon(IconPaths.SPARK, Palette.Ink, size = 32.dp, stroke = 1.8f) }
        }
    }
}
