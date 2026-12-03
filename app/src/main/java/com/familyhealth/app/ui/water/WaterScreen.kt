package com.familyhealth.app.ui.water

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Settings
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.clock
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.RollingNumber
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.WaterGlass
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.rememberNow
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch

private val blue = Category.Water.color

@Composable
fun WaterScreen(container: AppContainer, onBack: () -> Unit) {
    val now by rememberNow()
    val today = now.toLocalDate()
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val checks by remember(today) { container.repository.day(today) }.collectAsStateWithLifecycle(emptyList())
    val cups = checks.filter { it.itemId == Habits.WATER }
    val total = cups.sumOf { it.value }
    val goal = settings.waterGoalMl
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).pressable(onClick = onBack).clip(CircleShape).background(Color.White),
            ) { SvgIcon(IconPaths.BACK, Palette.Ink, size = 20.dp, stroke = 2.2f) }
            Text("饮水", style = Type.Section, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.size(40.dp))
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "glass") {
                Card(Modifier.appear(0)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                RollingNumber(total, Type.Number.copy(fontSize = 40.sp))
                                Text(" ml", style = Type.Small.copy(fontSize = 16.sp), modifier = Modifier.padding(bottom = 7.dp))
                            }
                            Text(
                                if (total >= goal) "今天的目标完成啦" else "还差 ${goal - total} ml，大约 ${(goal - total + settings.cupMl - 1) / settings.cupMl} 杯",
                                style = Type.Small.copy(fontSize = 14.sp),
                                modifier = Modifier.animateContentSize(),
                            )
                        }
                        Box(contentAlignment = Alignment.Center) {
                            WaterGlass(
                                total.toFloat() / goal,
                                Modifier.width(150.dp).height(200.dp),
                                topRadius = 18.dp, bottomRadius = 44.dp, showBubbles = true,
                            )
                            val pct = (total * 100 / goal).coerceAtMost(100)
                            val c by animateColorAsState(if (pct > 50) Color.White else Category.Water.ink, label = "pct")
                            Text("$pct%", color = c, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(150 to "小杯", 200 to "一杯", 300 to "大杯").forEach { (ml, label) ->
                                val on = settings.cupMl == ml
                                val bg by animateColorAsState(if (on) Category.Water.tint else Palette.Field, label = "cupBg")
                                val border by animateColorAsState(if (on) blue else Palette.Field, label = "cupBorder")
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        // Grows with the font size setting, so 「150 ml」 never gets cut off.
                                        .heightIn(min = 46.dp)
                                        .pressable { scope.launch { container.settings.setCupMl(ml) } }
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(bg)
                                        .border(1.5.dp, border, RoundedCornerShape(16.dp))
                                        .padding(vertical = 5.dp),
                                ) {
                                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (on) Category.Water.ink else Palette.Ink)
                                    Text("$ml ml", fontSize = 12.sp, color = if (on) Category.Water.ink else Palette.Muted)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .height(46.dp)
                                    .pressable(enabled = cups.isNotEmpty()) { scope.launch { container.repository.undoWater(today) } }
                                    .clip(RoundedCornerShape(26.dp))
                                    .border(1.dp, Palette.Hairline, RoundedCornerShape(26.dp))
                                    .padding(horizontal = 16.dp),
                            ) {
                                SvgIcon(IconPaths.UNDO, if (cups.isEmpty()) Palette.Off else Palette.Ink, size = 18.dp)
                                Spacer(Modifier.width(4.dp))
                                Text("撤销", fontSize = 15.sp, color = if (cups.isEmpty()) Palette.Off else Palette.Ink)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .pressable(pressedScale = 0.96f) {
                                        scope.launch {
                                            container.repository.addWater(today, settings.cupMl)
                                            Reminders.dismiss(context, Habits.WATER)
                                        }
                                    }
                                    .clip(RoundedCornerShape(26.dp))
                                    .background(blue),
                            ) {
                                SvgIcon(IconPaths.PLUS, Color.White, size = 18.dp, stroke = 2.6f)
                                Spacer(Modifier.width(6.dp))
                                Text("喝了一杯", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                }
            }
            item(key = "logTitle") {
                Card(Modifier.appear(1)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                    ) {
                        Text("今天喝过", style = Type.Label)
                        Text("目标 $goal ml · 每 1.5 小时提醒", style = Type.Small)
                    }
                    if (cups.isEmpty()) {
                        Text("还没有记录，喝水后点上面的按钮", style = Type.Small, modifier = Modifier.padding(start = 16.dp, bottom = 16.dp, top = 4.dp))
                    }
                    cups.asReversed().forEach { cup ->
                        androidx.compose.runtime.key(cup.id) {
                            AnimatedVisibility(
                                visibleState = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } },
                                enter = fadeIn() + slideInVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { -it / 2 },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Category.Water.tint),
                                    ) { SvgIcon(IconPaths.DROP, blue, size = 16.dp) }
                                    Spacer(Modifier.width(12.dp))
                                    Text("${cup.value} ml", style = Type.Body.copy(fontSize = 15.sp), modifier = Modifier.weight(1f))
                                    Text(cup.createdAt.clock(), style = Type.Small)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
