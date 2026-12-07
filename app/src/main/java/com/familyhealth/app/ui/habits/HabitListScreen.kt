package com.familyhealth.app.ui.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.scheduleText
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch

@Composable
fun HabitListScreen(container: AppContainer, onBack: () -> Unit, onEdit: (String) -> Unit, onOpenWater: () -> Unit) {
    val habits by container.plan.allHabits.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val on = habits.filter { it.enabled }
    val off = habits.filter { !it.enabled }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("打卡项目", onBack) {
            Text(
                "新建", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                modifier = Modifier.pressable { onEdit("new") }.clip(RoundedCornerShape(16.dp)).background(Palette.Ink)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "点一项可以改名字、时间、重复和提醒方式；打开开关就会出现在“今天”。长按上下拖动可以调整顺序。",
                    style = Type.Small, modifier = Modifier.padding(horizontal = 4.dp).appear(0),
                )
            }
            listOf("正在打卡" to on, "已关闭" to off).forEachIndexed { gi, (title, list) ->
                if (list.isEmpty()) return@forEachIndexed
                item(key = title) {
                    Card(Modifier.appear(gi + 1)) {
                        Text(title, style = Type.Small.copy(fontWeight = FontWeight.Medium), modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp))
                        // Items being checked in can be long-pressed and dragged into the order 今天 shows.
                        com.familyhealth.app.ui.components.ReorderColumn(
                            items = list,
                            key = { it.id },
                            enabled = gi == 0,
                            onReorder = { moved -> scope.launch { container.plan.reorderHabits(moved.map { it.id }) } },
                        ) { h, lifted ->
                            if (list.firstOrNull()?.id != h.id && !lifted) HorizontalDivider(color = Palette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(start = 66.dp))
                            HabitRow(
                                h, lifted,
                                onClick = { if (!justDropped()) { if (h.isWater) onOpenWater() else onEdit(h.id) } },
                                onToggle = { scope.launch { container.plan.setHabitEnabled(h.id, it) } },
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitRow(h: Habit, lifted: Boolean, onClick: () -> Unit, onToggle: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(if (lifted) 14.dp else 0.dp)).background(Color.White).pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        IconTile(h.iconPath, h.category.color, h.category.tint, size = 38.dp, iconSize = 19.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.name, style = Type.Label.copy(fontSize = 15.sp))
                if (h.remind == 2) {
                    Spacer(Modifier.width(5.dp))
                    SvgIcon(IconPaths.ALARM, h.category.color, size = 14.dp)
                }
            }
            Text(scheduleText(h), style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Switch(
            checked = h.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Palette.SwitchOn, checkedThumbColor = Color.White, checkedBorderColor = Palette.SwitchOn,
                uncheckedTrackColor = Palette.Track, uncheckedThumbColor = Color.White, uncheckedBorderColor = Palette.Off,
            ),
        )
    }
}
