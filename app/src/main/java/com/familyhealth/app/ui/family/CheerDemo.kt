package com.familyhealth.app.ui.family

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.familyhealth.app.cloud.Cheer
import com.familyhealth.app.cloud.Family
import com.familyhealth.app.cloud.Member
import com.familyhealth.app.cloud.SharedCheck
import com.familyhealth.app.data.Detail
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/* Sample data used only by the debug screenshot run, to review the cheer screens without an account. */

private val demoFamily = Family(
    "demo", "我们家", "",
    listOf(Member("me", "我", "owner", ""), Member("mom", "妈妈", "member", "Mood"), Member("dad", "爸爸", "member", "")),
)
private val today = LocalDate.now()
private fun check(who: String, id: String, name: String, icon: String, color: String, count: Int, target: Int = 1, detail: String = Detail.NONE) =
    SharedCheck(who, today, id, name, icon, color, count, target, "", detail)

private val momChecks = listOf(
    check("mom", "rehab", "踝泵训练", "walk", "Weight", 3, 3),
    check("mom", "breakfast", "早饭", "bowl", "Meal", 1),
    check("mom", "meds", "吃钙片", "pill", "Med", 1),
    check("mom", "sun", "晒太阳", "sun", "Sun", 0),
    check("mom", "water", "喝水", "drop", "Water", 1200, 2000, Detail.WATER),
)
private val myChecks = listOf(
    check("me", "wake", "早起", "sun", "Sleep", 1),
    check("me", "walk", "散步", "walk", "Fruit", 1),
    check("me", "wash", "洗漱", "brush", "Wash", 1),
)
private var nextId = 1L
private fun cheer(from: String, to: String, item: String, name: String, kind: String, meta: JSONObject = JSONObject()) =
    Cheer(nextId++, from, to, today, item, kind, JSONObject(meta.toString()).put("name", name), false, Instant.now().minusSeconds(600 - nextId * 60))

private val demoCheers = listOf(
    cheer("dad", "mom", "rehab", "踝泵训练", Cheer.LIKE),
    cheer("me", "mom", "rehab", "踝泵训练", Cheer.CHEER),
    cheer("dad", "mom", "rehab", "踝泵训练", Cheer.STICKER, AssetPacks.meta("family", "d06_tea")),
    cheer("dad", "mom", "meds", "吃钙片", Cheer.LIKE),
    cheer("mom", "me", "walk", "散步", Cheer.LIKE),
    cheer("mom", "me", "walk", "散步", Cheer.CHEER),
    cheer("dad", "me", "wake", "早起", Cheer.STICKER, AssetPacks.meta("family", "d01_hug")),
)

/** 今天 page card plus the 群空间 cards, with cheers on them. */
@Composable
internal fun CheerPreview() {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().background(Palette.Bg).verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("今天页：收到的鼓励", style = Type.Tiny)
        CheersInboxCard(demoFamily, demoCheers.filter { it.toUser == "me" }, onThanks = {}, onDismiss = {})
        Text("群空间：点打卡就能鼓励", style = Type.Tiny)
        val on = { c: SharedCheck -> demoCheers.filter { it.toUser == c.userId && it.habitId == c.habitId } }
        MemberDay(demoFamily.members[1], momChecks, emptyList(), today, isMe = false, loading = false, modifier = Modifier, cheersOn = on, onCheer = {})
        MemberDay(demoFamily.members[0], myChecks, emptyList(), today, isMe = true, loading = false, modifier = Modifier, cheersOn = on, onCheer = {})
    }
}

/** The cheer sheet for 妈妈's 踝泵训练, tappable so the motion run can record the effects. */
@Composable
internal fun CheerSheetPreview() {
    val target = momChecks[0]
    var list by remember { mutableStateOf(demoCheers.filter { it.toUser == "mom" && it.habitId == "rehab" && it.fromUser != "me" }) }
    Column(Modifier.fillMaxSize().background(Palette.Bg).padding(top = 24.dp)) {
        CheerSheetBody(target, demoFamily.members[1], demoFamily, list, "me") { kind, meta ->
            val mine = list.firstOrNull { it.fromUser == "me" && it.kind == kind }
            list = if (mine != null && kind != Cheer.STICKER) list - mine
            else list + cheer("me", "mom", "rehab", "踝泵训练", kind, meta)
        }
    }
}
