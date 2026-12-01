package com.familyhealth.app.ui.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.FamilyState
import com.familyhealth.app.cloud.SharedCheck
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.delay
import java.time.LocalDate

/** A small "how is everyone doing today" card for the 今天 page; nothing shows outside a family. */
@Composable
fun FamilyPulse(container: AppContainer, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val state by container.cloud.family.collectAsStateWithLifecycle()
    val family = (state as? FamilyState.In)?.family ?: return
    var rows by remember { mutableStateOf<List<SharedCheck>>(emptyList()) }
    LaunchedEffect(family.id) {
        while (true) {
            runCatching { container.cloud.checkins(LocalDate.now()) }.onSuccess { rows = it }
            delay(60_000)
        }
    }
    val me = container.cloud.userId
    val others = family.members.filter { it.userId != me }
    if (others.isEmpty()) return
    val byUser = rows.filter { it.detail != Detail.WATER }.groupBy { it.userId }

    Card(modifier.pressable(pressedScale = 0.98f, onClick = onOpen)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("家人今天", style = Type.Label, modifier = Modifier.weight(1f))
                Text(family.name, style = Type.Tiny)
                Spacer(Modifier.width(2.dp))
                SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 14.dp)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                others.take(6).forEach { m ->
                    val list = byUser[m.userId].orEmpty()
                    val done = list.count { it.done }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(contentAlignment = Alignment.Center) {
                            ProgressRing(if (list.isEmpty()) 0f else done.toFloat() / list.size, memberCategory(m.userId, m.color).color, 48.dp)
                            Avatar(m.name, m.userId, 36.dp, m.color)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(m.name, style = Type.Tiny.copy(color = Palette.Ink), maxLines = 1)
                        Text(if (list.isEmpty()) "未打卡" else "$done/${list.size}", style = Type.Tiny)
                    }
                }
            }
        }
    }
}
