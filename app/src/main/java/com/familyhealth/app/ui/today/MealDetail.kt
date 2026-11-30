package com.familyhealth.app.ui.today

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.MealNote
import com.familyhealth.app.ui.components.ChoicePill
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.delay

/** What was eaten and how much: quick picks, a portion, a free note, and (later) a photo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MealDetail(item: Habit, portion: Int, note: String?, onSave: (portion: Int, note: String?) -> Unit) {
    val cat = item.category
    val saved = remember(note) { MealNote.decode(note) }
    var foods by remember { mutableStateOf(saved.foods) }
    var text by remember { mutableStateOf(saved.text) }
    val latestSave by rememberUpdatedState(onSave)
    val latestPortion by rememberUpdatedState(portion)
    val focus = LocalFocusManager.current

    // Typing is saved shortly after the last keystroke.
    LaunchedEffect(text) {
        if (text == saved.text) return@LaunchedEffect
        delay(600)
        latestSave(latestPortion, MealNote(foods, text).encode())
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Text("吃了什么", style = Type.Tiny)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (Habits.mealFoods[item.id] ?: Habits.mealFoods.getValue("lunch")).forEach { food ->
                val on = food in foods
                val bg by animateColorAsState(if (on) cat.color else Palette.Field, tween(180), label = "food")
                val fg by animateColorAsState(if (on) Color.White else Palette.Ink, tween(180), label = "foodText")
                Text(
                    food,
                    color = fg, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .pressable(pressedScale = 0.9f) {
                            foods = if (on) foods - food else foods + food
                            onSave(portion, MealNote(foods, text).encode())
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        Text("吃得怎么样", style = Type.Tiny)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Habits.portions.forEachIndexed { i, label ->
                val v = i + 1
                ChoicePill(label, portion == v, cat.color, cat.ink, cat.tint) {
                    onSave(if (portion == v) 0 else v, MealNote(foods, text).encode())
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Palette.Field)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (text.isEmpty()) Text("还吃了什么、味道如何…", style = Type.Small.copy(color = Palette.Faint))
                BasicTextField(
                    value = text,
                    onValueChange = { if (it.length <= 60) text = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = Palette.Ink),
                    cursorBrush = SolidColor(cat.color),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focus.clearFocus()
                        onSave(portion, MealNote(foods, text).encode())
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            // Photos arrive with the online version, so the button shows but waits.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Palette.Hairline, RoundedCornerShape(12.dp))
                    .padding(vertical = 6.dp),
            ) {
                SvgIcon(IconPaths.CAMERA, Palette.Off, size = 18.dp)
                Spacer(Modifier.height(2.dp))
                Text("拍照", fontSize = 11.sp, color = Palette.Faint)
                Text("联网版", fontSize = 9.sp, color = Palette.Off)
            }
        }
    }
}
