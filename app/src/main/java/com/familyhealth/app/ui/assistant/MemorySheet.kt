package com.familyhealth.app.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.AppContainer
import com.familyhealth.app.ai.Memories
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Memory
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.family.ChatGreen
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch

/** 豚豚记得的事: the health profile and everything 豚豚 remembers, all editable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemorySheet(container: AppContainer, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        MemoryContent(container)
    }
}

@Composable
fun MemoryContent(container: AppContainer, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val all by container.db.sync().observeMemories().collectAsState(initial = emptyList())
    var profile by remember { mutableStateOf<Memories.Profile?>(null) }
    var auto by remember { mutableStateOf(TuntunPrefs.autoMemory(context)) }
    var editing by remember { mutableStateOf<Memory?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { profile = Memories.profile(container) }

    fun saveProfile(p: Memories.Profile) {
        profile = p
        scope.launch { Memories.saveProfile(container, p) }
    }

    editing?.let { m ->
        MemoryDialog(m, onDismiss = { editing = null }, onSave = { text, cat ->
            scope.launch { Memories.save(container, m.copy(text = text, category = cat, source = if (m.text.isEmpty()) "manual" else m.source)) }
            editing = null
        }, onDelete = if (m.text.isEmpty()) null else ({ scope.launch { Memories.delete(container, m.uid) }; editing = null }))
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("清空和豚豚的聊天记录？") },
        text = { Text("聊天记录会从这台手机和云端删除，豚豚记得的事不受影响。") },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                scope.launch { container.db.sync().buryChat(); container.db.sync().clearChat() }
            }) { Text("清空", color = Palette.Danger) }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
    ) {
        Text("豚豚记得的事", style = Type.Section)
        Text("豚豚会参考这些内容回答你，只有你自己能看到。都可以改，也可以删。", style = Type.Small)

        Text("健康小档案", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Faint, modifier = Modifier.padding(top = 4.dp))
        profile?.let { p ->
            Card(Modifier.padding(0.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("性别", style = Type.Small, modifier = Modifier.width(64.dp))
                        listOf("女", "男").forEach { g ->
                            val on = p.gender == g
                            Text(
                                g, fontSize = 14.sp, color = if (on) Color.White else Palette.Ink,
                                modifier = Modifier.pressable { saveProfile(p.copy(gender = if (on) "" else g)) }
                                    .clip(RoundedCornerShape(14.dp)).background(if (on) ChatGreen else Palette.Bg)
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                    ProfileField("出生年份", p.birthYear?.toString().orEmpty(), "比如 1965", KeyboardType.Number) { saveProfile(p.copy(birthYear = it.toIntOrNull()?.takeIf { y -> y in 1900..2030 })) }
                    ProfileField("身高 cm", p.heightCm?.toString().orEmpty(), "比如 165", KeyboardType.Number) { saveProfile(p.copy(heightCm = it.toIntOrNull()?.takeIf { h -> h in 50..250 })) }
                    ProfileField("体重 kg", p.weightKg?.let { w -> if (w % 1.0 == 0.0) w.toInt().toString() else w.toString() }.orEmpty(), "比如 60", KeyboardType.Decimal) { saveProfile(p.copy(weightKg = it.toDoubleOrNull()?.takeIf { w -> w in 2.0..400.0 })) }
                    ProfileField("身体情况", p.conditions, "比如 高血压、胃不太好") { saveProfile(p.copy(conditions = it)) }
                    ProfileField("过敏忌口", p.allergies, "比如 海鲜过敏、不吃辣") { saveProfile(p.copy(allergies = it)) }
                    ProfileField("长期用药", p.medicines, "比如 每天早上一片降压药") { saveProfile(p.copy(medicines = it)) }
                    ProfileField("健康目标", p.goal, "比如 早睡、每周运动三次") { saveProfile(p.copy(goal = it)) }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text("豚豚的记忆", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Faint, modifier = Modifier.weight(1f))
            Text(
                "+ 添加", fontSize = 14.sp, color = ChatGreen, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.pressable { editing = Memory(text = "", category = "other", source = "manual") },
            )
        }
        val mem = Memories.visible(all)
        Card {
            if (mem.isEmpty()) Text(
                "还没有。和豚豚多聊聊，它会记住对你有帮助的事；也可以直接说「记住我不吃香菜」。",
                style = Type.Small, modifier = Modifier.padding(14.dp),
            )
            mem.groupBy { it.category }.toSortedMap(compareBy { Memories.categories.keys.indexOf(it).let { i -> if (i < 0) 99 else i } }).forEach { (cat, items) ->
                Text(Memories.categories[cat] ?: "其他", fontSize = 12.sp, color = Palette.Faint, modifier = Modifier.padding(start = 14.dp, top = 10.dp))
                items.forEach { m ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().pressable { editing = m }.padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(m.text, fontSize = 15.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
                        SvgIcon(IconPaths.CHEVRON, Palette.Faint, size = 14.dp)
                    }
                }
            }
        }

        Card {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("自动记住", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                    Text("聊天时豚豚自己整理要记住的事，每次都会告诉你，可以撤销", style = Type.Small)
                }
                Switch(
                    checked = auto, onCheckedChange = { auto = it; TuntunPrefs.setAutoMemory(context, it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.SwitchOn, checkedThumbColor = Color.White),
                )
            }
        }
        Text(
            "清空聊天记录", fontSize = 14.sp, color = Palette.Danger,
            modifier = Modifier.align(Alignment.CenterHorizontally).pressable { confirmClear = true }.padding(8.dp),
        )
    }
}

@Composable
private fun ProfileField(label: String, value: String, hint: String, keyboard: KeyboardType = KeyboardType.Text, onDone: (String) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.Small, modifier = Modifier.width(64.dp))
        InputBox(
            v, { v = it; onDone(it.trim()) }, hint, modifier = Modifier.weight(1f), minHeight = 40.dp, fontSize = 14,
            maxLength = 60, keyboardType = keyboard,
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MemoryDialog(m: Memory, onDismiss: () -> Unit, onSave: (String, String) -> Unit, onDelete: (() -> Unit)?) {
    var text by remember { mutableStateOf(m.text) }
    var cat by remember { mutableStateOf(m.category) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (m.text.isEmpty()) "让豚豚记住" else "豚豚记得") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InputBox(text, { text = it }, "比如：你不吃香菜", singleLine = false, maxLength = 80)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Memories.categories.forEach { (k, label) ->
                        val on = cat == k
                        Text(
                            label, fontSize = 13.sp, color = if (on) Color.White else Palette.Ink,
                            modifier = Modifier.pressable { cat = k }.clip(RoundedCornerShape(12.dp))
                                .background(if (on) ChatGreen else Palette.Bg).padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSave(text.trim(), cat) }) { Text("保存") } },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("删除", color = Palette.Danger) }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}
