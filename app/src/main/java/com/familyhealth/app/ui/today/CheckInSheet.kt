package com.familyhealth.app.ui.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.TaskState
import com.familyhealth.app.ui.clock
import com.familyhealth.app.ui.components.ChoicePill
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.MoodSlider
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.SectionLabel
import com.familyhealth.app.ui.components.Stepper
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.delay

/**
 * Opens from a check-in row: check in (or count up), answer the item's question,
 * and fill its details (mood, meal, gut).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckInSheet(
    task: TaskState,
    onDismiss: () -> Unit,
    onCheck: () -> Unit,
    onAddOne: () -> Unit,
    onRemoveOne: () -> Unit,
    onSave: (value: Int, note: String?) -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val h = task.habit
    val cat = h.category
    val latest = task.latest
    val save by rememberUpdatedState(onSave)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(h.iconPath, cat.color, cat.tint, size = 48.dp, iconSize = 24.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.name, style = Type.Title.copy(fontSize = 21.sp))
                    Text(
                        when {
                            h.target > 1 -> "今天 ${task.count}/${h.target} 次"
                            latest != null -> "${latest.createdAt.clock()} 已打卡"
                            else -> "还没打卡"
                        },
                        style = Type.Small,
                    )
                }
                if (h.target == 1) {
                    AnimatedContent(
                        task.done,
                        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.8f)) togetherWith fadeOut() },
                        label = "checkBtn",
                    ) { done ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(40.dp)
                                .pressable(pressedScale = 0.92f, onClick = onCheck)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (done) cat.tint else cat.color)
                                .padding(horizontal = 16.dp),
                        ) {
                            SvgIcon(if (done) IconPaths.UNDO else IconPaths.CHECK, if (done) cat.ink else Color.White, size = 16.dp, stroke = 2.6f)
                            Spacer(Modifier.width(6.dp))
                            Text(if (done) "取消打卡" else "打卡", color = if (done) cat.ink else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (h.target > 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("今天完成了", style = Type.Body, modifier = Modifier.weight(1f))
                    Stepper(
                        value = task.count,
                        onChange = { v -> if (v > task.count) onAddOne() else onRemoveOne() },
                        min = 0, max = h.target * 3, color = cat.color, suffix = "/ ${h.target}",
                    )
                }
            }

            when (h.detail) {
                Detail.MOOD -> {
                    SectionLabel(h.prompt.ifEmpty { "心情怎么样？" })
                    MoodSlider(value = latest?.value ?: -1, onChange = { save(it, latest?.note) })
                }
                Detail.GUT -> {
                    SectionLabel(h.prompt.ifEmpty { "今天怎么样？" })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Habits.gutOptions.forEachIndexed { i, label ->
                            ChoicePill(label, latest?.value == i, cat.color, cat.ink, cat.tint) { save(i, latest?.note) }
                        }
                    }
                }
                Detail.MEAL -> {
                    MealDetail(h, portion = latest?.value ?: 0, note = latest?.note, onSave = { v, n -> save(v, n) })
                }
            }

            if (h.detail != Detail.MEAL) {
                // A sentence about it: "slept well", "a bit tired"... saved as you type.
                val saved = latest?.note.orEmpty()
                var text by remember(h.id) { mutableStateOf(saved) }
                LaunchedEffect(text) {
                    if (text == saved) return@LaunchedEffect
                    delay(500)
                    save(latest?.value ?: if (h.detail == Detail.MOOD || h.detail == Detail.GUT) -1 else 0, text.trim().ifEmpty { null })
                }
                SectionLabel(if (h.detail == Detail.NONE && h.prompt.isNotEmpty()) h.prompt else "记一句")
                InputBox(
                    value = text, onValueChange = { text = it },
                    placeholder = if (latest == null) "写下来会自动打卡" else "感觉怎么样，想记点什么…",
                    singleLine = false, minHeight = 88.dp, cursor = cat.color,
                )
            }

            PrimaryButton("好了", Modifier.fillMaxWidth().padding(top = 4.dp), onClick = onDismiss)
        }
    }
}
