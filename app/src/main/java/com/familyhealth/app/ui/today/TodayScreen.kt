package com.familyhealth.app.ui.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.CheckIn
import com.familyhealth.app.data.DailyItem
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import com.familyhealth.app.ui.components.moodColor
import com.familyhealth.app.ui.components.MoodSlider
import com.familyhealth.app.data.MealNote
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.clock
import com.familyhealth.app.ui.cnDate
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.CheckCircle
import com.familyhealth.app.ui.components.ChoicePill
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.RollingNumber
import com.familyhealth.app.ui.components.SegmentRing
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.WaterGlass
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.components.tick
import com.familyhealth.app.ui.greeting
import com.familyhealth.app.ui.hm
import com.familyhealth.app.ui.rememberNow
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.random.Random

@Composable
fun TodayScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onOpenWater: () -> Unit,
    onOpenMe: () -> Unit,
) {
    val now by rememberNow()
    val today = now.toLocalDate()
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val checks by remember(today) { container.repository.day(today) }.collectAsStateWithLifecycle(emptyList())
    val activeDates by remember(today) { container.repository.activeDates(today.minusDays(400)) }
        .collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val items = settings.activeItems
    val byItem: Map<String, CheckIn> = checks.filter { it.itemId != Habits.WATER }.associateBy { it.itemId }
    val waterMl = checks.filter { it.itemId == Habits.WATER }.sumOf { it.value }
    val waterDone = settings.waterEnabled && waterMl >= settings.waterGoalMl
    val nextId = items.firstOrNull { it.id !in byItem }?.id
    val total = items.size + if (settings.waterEnabled) 1 else 0
    val done = items.count { it.id in byItem } + if (waterDone) 1 else 0
    val streak = streakOf(activeDates.toSet(), today)

    var celebrate by remember { mutableStateOf(0) }
    var lastDone by remember { mutableStateOf(-1) }
    LaunchedEffect(done, total) {
        if (lastDone in 0 until total && done == total && total > 0) celebrate++
        lastDone = done
    }

    // The item whose detail panel (mood slider, meal notes) is open.
    var openId by rememberSaveable { mutableStateOf<String?>(null) }

    fun toggle(item: DailyItem) {
        scope.launch {
            if (item.id in byItem) {
                container.repository.undo(today, item.id)
                if (openId == item.id) openId = null
            } else {
                val value = if (item.id == Habits.GUT || item.id == "mood") -1 else 0
                container.repository.checkIn(today, item.id, value)
                Reminders.dismiss(context, item.id)
                if (item.id == "mood" || item.id in Habits.meals) openId = item.id
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = contentPadding.calculateTopPadding() + 14.dp,
                bottom = contentPadding.calculateBottomPadding() + 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") {
                Header(today, greeting(now), settings.name, Modifier.appear(0), onOpenMe)
            }
            item(key = "summary") {
                SummaryCard(
                    segments = items.map { it.category.color to (it.id in byItem) } +
                        (if (settings.waterEnabled) listOf(Category.Water.color to waterDone) else emptyList()),
                    done = done, total = total, streak = streak,
                    categories = (items.map { it.category } + if (settings.waterEnabled) listOf(Category.Water) else emptyList()).distinct(),
                    modifier = Modifier.appear(1),
                )
            }
            if (settings.waterEnabled) {
                item(key = "water") {
                    WaterCard(
                        ml = waterMl, goal = settings.waterGoalMl, cupMl = settings.cupMl,
                        onOpen = onOpenWater,
                        onAdd = {
                            scope.launch {
                                container.repository.addWater(today, settings.cupMl)
                                Reminders.dismiss(context, Habits.WATER)
                            }
                        },
                        modifier = Modifier.appear(2),
                    )
                }
            }
            item(key = "list") {
                Card(Modifier.appear(3).padding(vertical = 0.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text("今日打卡", style = Type.Section)
                        Text("点圆圈完成", style = Type.Small)
                    }
                    if (items.isEmpty()) {
                        Text("在“我的”里打开想记录的项目", style = Type.Small, modifier = Modifier.padding(18.dp))
                    }
                    items.forEachIndexed { index, item ->
                        CheckRow(
                            item = item,
                            time = settings.timeOf(item).hm(),
                            checkIn = byItem[item.id],
                            isNext = item.id == nextId,
                            showDivider = index < items.lastIndex,
                            expanded = openId == item.id,
                            onToggle = { toggle(item) },
                            onRowTap = {
                                val hasDetail = item.id == "mood" || item.id in Habits.meals
                                if (item.id in byItem && hasDetail) openId = if (openId == item.id) null else item.id
                                else toggle(item)
                            },
                            onChoose = { v -> scope.launch { container.repository.checkIn(today, item.id, v) } },
                            onDetail = { v, note -> scope.launch { container.repository.updateDetail(today, item.id, v, note) } },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
        Confetti(trigger = celebrate)
    }
}

private fun streakOf(dates: Set<String>, today: LocalDate): Int {
    var day = if (today.toString() in dates) today else today.minusDays(1)
    var n = 0
    while (day.toString() in dates) {
        n++
        day = day.minusDays(1)
    }
    return n
}

@Composable
private fun Header(today: LocalDate, hello: String, name: String, modifier: Modifier, onOpenMe: () -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(today.cnDate(), style = Type.Small)
            Text(if (name.isBlank()) hello else "$name，$hello", style = Type.Title)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .pressable(onClick = onOpenMe)
                .clip(CircleShape)
                .background(Palette.StreakTint),
        ) {
            Text(name.take(1).ifBlank { "我" }, color = Palette.StreakInk, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
private fun SummaryCard(
    segments: List<Pair<Color, Boolean>>,
    done: Int,
    total: Int,
    streak: Int,
    categories: List<Category>,
    modifier: Modifier,
) {
    Card(modifier) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(112.dp)) {
                SegmentRing(segments, Modifier.fillMaxSize())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        RollingNumber(done, Type.Number)
                        Text("/$total", style = Type.Small.copy(fontSize = 15.sp), modifier = Modifier.padding(bottom = 4.dp))
                    }
                    Text("今日完成", style = Type.Tiny)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val cheer = when {
                    total == 0 -> "去“我的”里选几项开始吧"
                    done >= total -> "今天全部完成，真棒！"
                    done * 2 >= total -> "已经过半，继续加油"
                    done > 0 -> "开了个好头"
                    else -> "新的一天，慢慢来"
                }
                Text(cheer, style = Type.Label.copy(fontSize = 17.sp))
                if (streak > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Palette.StreakTint)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        SvgIcon(IconPaths.FLAME, Palette.Streak, size = 14.dp)
                        Spacer(Modifier.width(4.dp))
                        Text("连续打卡 $streak 天", color = Palette.StreakInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.take(4).forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(c.color))
                            Spacer(Modifier.width(4.dp))
                            Text(categoryName(c), style = Type.Tiny)
                        }
                    }
                }
            }
        }
    }
}

private fun categoryName(c: Category) = when (c) {
    Category.Sleep -> "作息"
    Category.Meal -> "饮食"
    Category.Water -> "饮水"
    Category.Gut -> "通畅"
    Category.Wash -> "洗漱"
    Category.Mood -> "心情"
    Category.Med -> "吃药"
    Category.Sun -> "晒太阳"
    Category.Fruit -> "蔬果"
    Category.Weight -> "体重"
}

@Composable
private fun WaterCard(ml: Int, goal: Int, cupMl: Int, onOpen: () -> Unit, onAdd: () -> Unit, modifier: Modifier) {
    val cups = (goal + cupMl - 1) / cupMl
    val filled = ml / cupMl
    Card(modifier.pressable(pressedScale = 0.98f, onClick = onOpen)) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("今日饮水", style = Type.Small)
                Row(verticalAlignment = Alignment.Bottom) {
                    RollingNumber(ml, Type.Number)
                    Text(" / $goal ml", style = Type.Small.copy(fontSize = 14.sp), modifier = Modifier.padding(bottom = 4.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(cups.coerceAtMost(10)) { i ->
                        val c by animateColorAsState(if (i < filled) Category.Water.color else Color(0xFFE3EEFA), tween(400), label = "cup")
                        Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c))
                    }
                }
            }
            WaterGlass(ml.toFloat() / goal, Modifier.width(60.dp).height(80.dp))
            Spacer(Modifier.width(14.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .pressable(pressedScale = 0.85f, onClick = onAdd)
                    .clip(CircleShape)
                    .background(Category.Water.color),
            ) { SvgIcon(IconPaths.PLUS, Color.White, size = 22.dp, stroke = 2.6f) }
        }
    }
}

@Composable
private fun CheckRow(
    item: DailyItem,
    time: String,
    checkIn: CheckIn?,
    isNext: Boolean,
    showDivider: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRowTap: () -> Unit,
    onChoose: (Int) -> Unit,
    onDetail: (Int, String?) -> Unit,
) {
    val done = checkIn != null
    val isMood = item.id == "mood"
    val isMeal = item.id in Habits.meals
    val rowBg by animateColorAsState(if (isNext) Color(0xFFFAFAFB) else Color.White, label = "row")
    val options = if (item.id == Habits.GUT) Habits.gutOptions else emptyList()
    Column(Modifier.background(rowBg)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .pressable(pressedScale = 0.98f, onClick = onRowTap)
                .padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Text(time, style = Type.Small, modifier = Modifier.width(46.dp))
            IconTile(item.icon, item.category.color, item.category.tint)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.label, style = Type.Label)
                    AnimatedVisibility(isNext && !done, enter = fadeIn(), exit = fadeOut()) {
                        Text(
                            "下一项",
                            color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Palette.Ink)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                        )
                    }
                }
                val sub = when {
                    checkIn == null -> item.hint
                    isMood -> if (checkIn.value < 0) "拖动下面的滑块记录心情"
                        else "${checkIn.createdAt.clock()} · ${Habits.moodLabel(checkIn.value)} ${checkIn.value}%"
                    isMeal -> {
                        val what = MealNote.decode(checkIn.note).summary()
                        val how = Habits.portions.getOrNull(checkIn.value - 1)
                        listOfNotNull(checkIn.createdAt.clock(), what.ifEmpty { null }, how)
                            .joinToString(" · ")
                            .let { if (what.isEmpty() && how == null && !expanded) "$it · 点这里记下吃了什么" else it }
                    }
                    checkIn.value >= 0 && options.isNotEmpty() -> "${checkIn.createdAt.clock()} · ${options[checkIn.value]}"
                    else -> "${checkIn.createdAt.clock()} 已完成"
                }
                Text(
                    sub,
                    style = if (isMood && checkIn != null && checkIn.value > 100) Type.Small.copy(color = moodColor(checkIn.value.toFloat()), fontWeight = FontWeight.SemiBold) else Type.Small,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CheckCircle(done = done, color = item.category.color, highlight = isNext, onClick = onToggle, label = item.label)
        }
        AnimatedVisibility(
            visible = done && options.isNotEmpty(),
            enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) + fadeIn(),
            exit = shrinkVertically(tween(200)) + fadeOut(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 116.dp, bottom = 10.dp),
            ) {
                options.forEachIndexed { i, label ->
                    ChoicePill(label, checkIn?.value == i, item.category.color, item.category.ink, item.category.tint) { onChoose(i) }
                }
            }
        }
        AnimatedVisibility(
            visible = done && expanded && (isMood || isMeal),
            enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(tween(220)) + fadeOut(tween(160)),
        ) {
            Box(Modifier.padding(start = 76.dp, end = 18.dp, bottom = 14.dp)) {
                if (isMood) {
                    MoodSlider(value = checkIn?.value ?: -1, onChange = { onDetail(it, null) })
                } else if (checkIn != null) {
                    MealDetail(item, portion = checkIn.value, note = checkIn.note, onSave = onDetail)
                }
            }
        }
        if (showDivider) Box(Modifier.fillMaxWidth().padding(start = 18.dp).height(1.dp).background(Palette.Bg))
    }
}

/** A short burst of colored confetti when the day is complete. */
@Composable
private fun Confetti(trigger: Int) {
    if (trigger == 0) return
    val view = LocalView.current
    val progress = remember(trigger) { Animatable(0f) }
    val pieces = remember(trigger) {
        val colors = Category.entries.map { it.color }
        List(70) {
            Triple(Random.nextFloat(), Random.nextFloat() * 0.6f + 0.4f, colors[it % colors.size]) to Random.nextFloat()
        }
    }
    LaunchedEffect(trigger) {
        view.tick()
        progress.animateTo(1f, tween(1800, easing = FastOutSlowInEasing))
    }
    if (progress.value >= 1f) return
    Canvas(Modifier.fillMaxSize()) {
        val p = progress.value
        pieces.forEach { (spec, drift) ->
            val (x, speed, color) = spec
            val y = -40f + p * size.height * speed * 1.2f
            val dx = (drift - 0.5f) * 160f * p
            drawCircle(color.copy(alpha = 1f - p * 0.8f), radius = 5f + drift * 5f, center = Offset(x * size.width + dx, y))
        }
    }
}
