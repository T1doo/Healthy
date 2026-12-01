package com.familyhealth.app.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.AppContainer
import com.familyhealth.app.ai.Memories
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.Tuntun
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.family.BubbleInk
import com.familyhealth.app.ui.family.ChatGreen
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 豚豚的记忆: one free-text note 豚豚 keeps revising, which the person can read and edit. */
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
    val row by container.db.sync().observeMemories().collectAsState(initial = null)
    val stored = row?.firstOrNull { it.uid == Memories.NOTES }
    var text by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(TuntunPrefs.autoMemory(context)) }
    var confirmClear by remember { mutableStateOf(false) }

    // Follow what 豚豚 writes, except while the person is typing.
    LaunchedEffect(stored?.text, editing) { if (!editing) text = stored?.text.orEmpty() }
    // Save a moment after the person stops typing.
    LaunchedEffect(text) {
        val t = text ?: return@LaunchedEffect
        if (!editing || t.trim() == stored?.text.orEmpty()) return@LaunchedEffect
        delay(800)
        Memories.save(container, t)
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("清空和豚豚的聊天记录？") },
        text = { Text("聊天记录会从这台手机和云端删除，豚豚的记忆不受影响。") },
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tuntun(Pose.Think, 64.dp, still = true)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("豚豚的记忆", style = Type.Section)
                Text(
                    stored?.let { "豚豚 ${if (it.source == "chat") "上次整理" else "你上次修改"}：" + when_(it.updatedAt) } ?: "和豚豚多聊聊，它会慢慢记住你",
                    style = Type.Small,
                )
            }
        }

        Card {
            Column(Modifier.padding(16.dp)) {
                val t = text.orEmpty()
                BasicTextField(
                    value = t,
                    onValueChange = { editing = true; text = it.take(3000) },
                    textStyle = TextStyle(fontSize = 15.sp, lineHeight = 24.sp, color = Palette.Ink),
                    cursorBrush = SolidColor(ChatGreen),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
                    decorationBox = { inner ->
                        if (t.isEmpty()) Text(
                            "这里是豚豚记得的关于你的事，比如身体情况、饮食习惯、作息和目标。\n\n豚豚每次聊完会自己补充和调整，你也可以直接在这里写，比如「我对海鲜过敏」。",
                            fontSize = 15.sp, lineHeight = 24.sp, color = Palette.Faint,
                        )
                        inner()
                    },
                )
            }
        }
        Text("只有你自己能看到，豚豚回答你时会参考这些。", style = Type.Small)

        Card {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("聊天时自动整理", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                    Text("豚豚聊完会补充、修正这份记忆，每次都会告诉你，可以撤销", style = Type.Small)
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

private fun when_(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val today = java.time.LocalDate.now()
    val day = when (t.toLocalDate()) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        else -> "${t.monthValue}月${t.dayOfMonth}日"
    }
    return day + " " + t.format(DateTimeFormatter.ofPattern("HH:mm"))
}
