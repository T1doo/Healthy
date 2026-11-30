package com.familyhealth.app.ui.records

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.CheckIn
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Settings
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.rememberNow
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import com.familyhealth.app.ui.weekChar
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** One day of the week, boiled down to what the records page draws. */
private data class DayStat(
    val date: LocalDate,
    val future: Boolean,
    val sleepHours: Float?,
    val waterMl: Int,
    val meals: List<Boolean>,
    val gut: Boolean,
    val gutValue: Int,
    val mood: Int?,
)

private fun minutesOfDay(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().let { it.hour * 60 + it.minute }

private fun buildStats(weekStart: LocalDate, today: LocalDate, checks: List<CheckIn>): List<DayStat> {
    val byDate = checks.groupBy { it.date }
    return (0 until 7).map { i ->
        val d = weekStart.plusDays(i.toLong())
        val day = byDate[d.toString()].orEmpty()
        val prev = byDate[d.minusDays(1).toString()].orEmpty()
        // Night before this day: 睡觉 tapped on the previous date, 起床 tapped on this one.
        val slept = prev.firstOrNull { it.itemId == "sleep" }?.createdAt
        val woke = day.firstOrNull { it.itemId == "wake" }?.createdAt
        val hours = if (slept != null && woke != null) ((woke - slept) / 3_600_000f).takeIf { it in 2f..16f } else null
        val gut = day.firstOrNull { it.itemId == Habits.GUT }
        DayStat(
            date = d,
            future = d.isAfter(today),
            sleepHours = hours,
            waterMl = day.filter { it.itemId == Habits.WATER }.sumOf { it.value },
            meals = listOf("breakfast", "lunch", "dinner").map { id -> day.any { it.itemId == id } },
            gut = gut != null,
            gutValue = gut?.value ?: -1,
            mood = day.firstOrNull { it.itemId == "mood" }?.value?.takeIf { it >= 0 },
        )
    }
}

@Composable
fun RecordsScreen(container: AppContainer, contentPadding: PaddingValues, showTitle: Boolean = true) {
    val now by rememberNow()
    val today = now.toLocalDate()
    var week by rememberSaveable { mutableIntStateOf(0) }
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weekStart = thisMonday.minusWeeks(week.toLong())
    // One extra day before Monday so the first night's sleep can be measured.
    val checks by remember(weekStart) { container.repository.range(weekStart.minusDays(1), weekStart.plusDays(6)) }
        .collectAsStateWithLifecycle(emptyList())
    // Bedtimes, for the average 入睡 time.
    val stats = remember(checks, weekStart, today) { buildStats(weekStart, today, checks) }
    val bedtimes = checks.filter { it.itemId == "sleep" && it.date >= weekStart.toString() }.map {
        val m = minutesOfDay(it.createdAt); if (m < 12 * 60) m + 24 * 60 else m
    }
    val wakeTimes = checks.filter { it.itemId == "wake" && it.date >= weekStart.toString() }.map { minutesOfDay(it.createdAt) }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "head") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).appear(0),
            ) {
                Column(Modifier.weight(1f)) {
                    if (showTitle) Text("统计", style = Type.Title)
                    Text(
                        "${weekStart.monthValue}月${weekStart.dayOfMonth}日 – ${weekStart.plusDays(6).monthValue}月${weekStart.plusDays(6).dayOfMonth}日",
                        style = Type.Small,
                    )
                }
                Segmented(listOf("本周", "上周"), week, { week = it }, Modifier.width(132.dp))
            }
        }
        item(key = "body") {
            AnimatedContent(
                targetState = week,
                transitionSpec = {
                    (fadeIn(tween(260)) + scaleIn(initialScale = 0.98f, animationSpec = tween(260))) togetherWith fadeOut(tween(120))
                },
                label = "week",
            ) { _ ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SummaryTiles(stats, bedtimes, wakeTimes, settings)
                    SleepCard(stats)
                    WaterBars(stats, settings.waterGoalMl)
                    if (stats.any { it.mood != null }) MoodBars(stats)
                    DotGrid(stats, today)
                }
            }
        }
    }
}

private fun avgClock(minutes: List<Int>): String {
    if (minutes.isEmpty()) return "--:--"
    val m = minutes.average().toInt() % (24 * 60)
    return "%d:%02d".format(m / 60, m % 60)
}

@Composable
private fun SummaryTiles(stats: List<DayStat>, bedtimes: List<Int>, wakeTimes: List<Int>, settings: Settings) {
    val past = stats.filter { !it.future }
    val sleeps = past.mapNotNull { it.sleepHours }
    val waterDays = past.filter { it.waterMl > 0 }
    val tiles = listOf(
        Triple(Category.Sleep, "平均睡眠", if (sleeps.isEmpty()) "--" else "%.1f 小时".format(sleeps.average())),
        Triple(Category.Water, "日均饮水", if (waterDays.isEmpty()) "--" else "${waterDays.sumOf { it.waterMl } / waterDays.size} ml"),
        Triple(Category.Meal, "按时三餐", "${past.sumOf { d -> d.meals.count { it } }} / ${past.size * 3} 顿"),
        Triple(Category.Gut, "肠道通畅", "${past.count { it.gut }} / ${past.size} 天"),
    )
    val icons = listOf(IconPaths.MOON, IconPaths.DROP, IconPaths.BOWL, IconPaths.LEAF)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { c, (cat, label, value) ->
                    val i = r * 2 + c
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .appear(i + 1)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Palette.Card)
                            .padding(14.dp),
                    ) {
                        IconTile(icons[i], cat.color, cat.tint, size = 32.dp, iconSize = 17.dp)
                        Column {
                            Text(label, style = Type.Small)
                            Text(value, style = Type.Label.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
        if (bedtimes.isNotEmpty() || wakeTimes.isNotEmpty()) {
            Text(
                "平均 ${avgClock(bedtimes)} 睡下，${avgClock(wakeTimes)} 起床",
                style = Type.Small,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

/** Grows from 0 to [target] with a soft spring once it is on screen, staggered by [index]. */
@Composable
private fun rememberGrow(target: Float, index: Int): Float {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) {
        kotlinx.coroutines.delay(index * 45L)
        anim.animateTo(target, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow))
    }
    return anim.value
}

@Composable
private fun BarChart(
    stats: List<DayStat>,
    values: List<Float?>,
    max: Float,
    color: Color,
    label: (Float) -> String,
    goal: Float? = null,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 16.dp),
    ) {
        stats.forEachIndexed { i, d ->
            val v = values[i]
            val frac = rememberGrow(((v ?: 0f) / max).coerceIn(0f, 1f), i)
            val reached = goal != null && v != null && v >= goal
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).fillMaxHeight()) {
                Text(
                    if (v != null && v > 0f) label(v) else "",
                    fontSize = 10.sp, color = Palette.Muted, maxLines = 1,
                    modifier = Modifier.graphicsLayer { alpha = if (max > 0) (frac * 1.4f).coerceAtMost(1f) else 0f },
                )
                Box(contentAlignment = Alignment.BottomCenter, modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp)) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Palette.Track))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(frac.coerceAtLeast(0.001f))
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (reached || goal == null) color else color.copy(alpha = 0.55f)),
                    )
                }
                Text(
                    d.date.weekChar(),
                    fontSize = 12.sp,
                    color = if (d.future) Palette.Off else Palette.Muted,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun SleepCard(stats: List<DayStat>) {
    Card(Modifier.appear(5)) {
        CardHeader("睡眠时长", "从「睡觉」到第二天「起床」")
        BarChart(stats, stats.map { it.sleepHours }, 10f, Category.Sleep.color, { "%.1f".format(it) })
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun WaterBars(stats: List<DayStat>, goal: Int) {
    Card(Modifier.appear(6)) {
        CardHeader("每天饮水", "目标 $goal ml，浅色是没喝够的日子")
        BarChart(
            stats,
            stats.map { if (it.future) null else it.waterMl.toFloat() },
            maxOf(goal * 1.3f, stats.maxOf { it.waterMl }.toFloat()),
            Category.Water.color,
            { if (it >= 1000) "%.1fL".format(it / 1000) else it.toInt().toString() },
            goal = goal.toFloat(),
        )
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun MoodBars(stats: List<DayStat>) {
    Card(Modifier.appear(7)) {
        CardHeader("心情", "超过 100% 是超级开心的日子")
        BarChart(stats, stats.map { it.mood?.toFloat() }, 150f, Category.Mood.color, { "${it.toInt()}%" })
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun CardHeader(title: String, sub: String) {
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp)) {
        Text(title, style = Type.Label)
        Text(sub, style = Type.Tiny)
    }
}

@Composable
private fun DotGrid(stats: List<DayStat>, today: LocalDate) {
    Card(Modifier.appear(7)) {
        CardHeader("三餐和肠道", "每个圆点是一次打卡")
        val rows = listOf(
            Triple("早饭", Category.Meal, { d: DayStat -> d.meals[0] }),
            Triple("午饭", Category.Meal, { d: DayStat -> d.meals[1] }),
            Triple("晚饭", Category.Meal, { d: DayStat -> d.meals[2] }),
            Triple("肠道", Category.Gut, { d: DayStat -> d.gut }),
        )
        Row(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 6.dp)) {
            Spacer(Modifier.width(44.dp))
            stats.forEach { d ->
                Text(
                    d.date.weekChar(),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    color = if (d.date == today) Palette.Ink else Palette.Muted,
                    fontWeight = if (d.date == today) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        rows.forEachIndexed { r, (label, cat, done) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 5.dp),
            ) {
                Text(label, style = Type.Small, modifier = Modifier.width(44.dp))
                stats.forEachIndexed { c, d ->
                    val on = done(d)
                    val s = rememberGrow(if (on) 1f else 0f, r * 7 + c)
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (d.future) Palette.Field else Palette.Track),
                        )
                        Box(
                            Modifier
                                .size(22.dp)
                                .graphicsLayer { scaleX = s; scaleY = s; alpha = s.coerceIn(0f, 1f) }
                                .clip(CircleShape)
                                .background(if (cat == Category.Gut && d.gutValue > 0) cat.color.copy(alpha = 0.6f) else cat.color),
                        )
                    }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 16.dp),
        ) {
            Legend(Category.Meal.color, "按时吃饭")
            Legend(Category.Gut.color, "顺畅")
            Legend(Category.Gut.color.copy(alpha = 0.6f), "偏干或偏稀")
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(text, style = Type.Tiny)
    }
}
