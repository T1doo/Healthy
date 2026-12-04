package com.familyhealth.app.ui.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.theme.Palette
import org.json.JSONObject

/**
 * 看图识餐: 豚豚's estimate for a photo of a meal. Only shows things; the meal itself is recorded by the
 * check-in card next to it. Calories are rough on purpose ("约").
 */
@Composable
fun NutritionCard(a: JSONObject) {
    val foods = a.optJSONArray("foods")?.let { f -> (0 until f.length()).mapNotNull { f.optJSONObject(it) } }.orEmpty()
    val kcal = a.optInt("kcal").takeIf { it > 0 } ?: foods.sumOf { it.optInt("kcal") }
    val balance = a.optJSONObject("balance") ?: JSONObject()
    val tip = a.optString("tip").trim()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(1.dp, Category.Meal.color.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Category.Meal.tint),
            ) { SvgIcon(IconPaths.BOWL, Category.Meal.color, size = 19.dp, stroke = 2.2f) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("这顿饭的营养", fontSize = 11.sp, color = Category.Meal.ink, fontWeight = FontWeight.SemiBold)
                Text("豚豚估算，仅供参考", fontSize = 12.sp, color = Palette.Faint)
            }
            if (kcal > 0) Row(verticalAlignment = Alignment.Bottom) {
                Text("约 ", fontSize = 12.sp, color = Palette.Faint)
                Text("$kcal", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                Text(" 千卡", fontSize = 12.sp, color = Palette.Faint, modifier = Modifier.padding(bottom = 3.dp))
            }
        }

        if (foods.isNotEmpty()) Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Field).padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            foods.take(8).forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.optString("name"), fontSize = 14.sp, color = Palette.Ink, fontWeight = FontWeight.Medium)
                    f.optString("amount").takeIf { it.isNotBlank() }?.let {
                        Text("  $it", fontSize = 12.sp, color = Palette.Faint)
                    }
                    Spacer(Modifier.weight(1f))
                    f.optInt("kcal").takeIf { it > 0 }?.let { Text("$it 千卡", fontSize = 12.sp, color = Palette.Muted) }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            BalanceBar("主食", balance.optInt("staple", -1), Category.Meal, Modifier.weight(1f))
            BalanceBar("蛋白质", balance.optInt("protein", -1), Category.Weight, Modifier.weight(1f))
            BalanceBar("蔬菜", balance.optInt("veg", -1), Category.Gut, Modifier.weight(1f))
        }

        if (tip.isNotEmpty()) Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Category.Meal.tint.copy(alpha = 0.55f)).padding(10.dp),
        ) {
            SvgIcon(IconPaths.SPARK, Category.Meal.color, size = 16.dp, stroke = 2f)
            Spacer(Modifier.width(6.dp))
            Text(tip, fontSize = 13.sp, lineHeight = 19.sp, color = Category.Meal.ink)
        }
    }
}

/** One part of the plate: four steps from 没有 to 偏多, filling in when the card appears. */
@Composable
private fun BalanceBar(label: String, level: Int, cat: Category, modifier: Modifier) {
    val lv = level.coerceIn(-1, 3)
    val word = when (lv) { 0 -> "没有"; 1 -> "少了"; 2 -> "刚好"; 3 -> "偏多"; else -> "—" }
    val fill = remember { Animatable(0f) }
    LaunchedEffect(lv) { fill.animateTo((lv.coerceAtLeast(0)) / 3f, tween(700, easing = FastOutSlowInEasing)) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 12.sp, color = Palette.Muted)
            Spacer(Modifier.weight(1f))
            Text(word, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (lv == 2) cat.ink else if (lv < 0) Palette.Faint else Palette.Ink)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Palette.Track)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fill.value).clip(RoundedCornerShape(4.dp)).background(if (lv == 2) cat.color else cat.color.copy(alpha = 0.6f)))
        }
    }
}
