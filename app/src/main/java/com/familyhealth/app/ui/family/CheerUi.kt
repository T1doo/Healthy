package com.familyhealth.app.ui.family

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.Cheer
import com.familyhealth.app.cloud.CheckKey
import com.familyhealth.app.cloud.Family
import com.familyhealth.app.cloud.Member
import com.familyhealth.app.cloud.SharedCheck
import com.familyhealth.app.cloud.cheers
import com.familyhealth.app.cloud.key
import com.familyhealth.app.cloud.sendCheer
import com.familyhealth.app.cloud.takeBackCheer
import com.familyhealth.app.data.Category
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.components.tick
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate

val SharedCheck.key get() = CheckKey(userId, day, habitId)

/** The stickers offered first when cheering someone on: warm ones from 家人互动 and 日常聊天. */
private val cheerStickers = listOf(
    "family" to "d01_hug", "family" to "d03_love", "family" to "d06_tea", "family" to "d07_takecare",
    "daily" to "a08_heart", "health" to "b06_run", "health" to "b07_stretch", "family" to "d04_kiss",
)

/**
 * The family's cheers for the days on screen, kept fresh by realtime plus a slow poll, with
 * optimistic sending so a tap feels instant.
 */
class CheerBoard(private val container: AppContainer) {
    var all by mutableStateOf<List<Cheer>>(emptyList())
        private set
    private var pending by mutableStateOf<List<Cheer>>(emptyList())
    private var removed by mutableStateOf<Set<Pair<CheckKey, String>>>(emptySet())

    /** Cheers shown on screen: the server's, minus ones I just took back, plus ones I just sent. */
    val shown: List<Cheer> get() = all.filter { (it.key to it.kind) !in removed || it.fromUser != container.cloud.userId } + pending

    fun on(key: CheckKey): List<Cheer> = shown.filter { it.key == key }

    private var range: Pair<LocalDate, LocalDate>? = null

    suspend fun load(from: LocalDate, to: LocalDate) {
        range = from to to
        runCatching { container.cloud.cheers(from, to) }.onSuccess { all = it }
    }

    private suspend fun reload() { range?.let { (a, b) -> load(a, b) } }

    /** Sends (or for a like / 加油 already given, takes back) a cheer. Returns an error to show, if any. */
    suspend fun toggle(check: SharedCheck, kind: String, meta: JSONObject = JSONObject()): String? {
        val me = container.cloud.userId ?: return "请先登录"
        val mine = on(check.key).any { it.fromUser == me && it.kind == kind }
        val mark = check.key to kind
        if (mine && kind != Cheer.STICKER) {
            removed = removed + mark
            pending = pending.filterNot { it.key == check.key && it.kind == kind }
            return try {
                container.cloud.takeBackCheer(check.key, kind); reload(); null
            } catch (e: Exception) {
                e.message ?: "没撤回成功，再试一次"
            } finally {
                removed = removed - mark
            }
        }
        val temp = Cheer(
            -System.nanoTime(), me, check.userId, check.day, check.habitId, kind,
            JSONObject(meta.toString()).put("name", check.name), seen = false, createdAt = java.time.Instant.now(),
        )
        pending = pending + temp
        return try {
            container.cloud.sendCheer(check, kind, meta); reload(); null
        } catch (e: Exception) {
            e.message ?: "没发出去，再试一次"
        } finally {
            pending = pending.filterNot { it.id == temp.id }
        }
    }
}

/** A [CheerBoard] for [from]..[to] that refreshes when anyone in the family cheers. */
@Composable
fun rememberCheerBoard(container: AppContainer, family: Family, from: LocalDate, to: LocalDate = from): CheerBoard {
    val board = remember(family.id) { CheerBoard(container) }
    LaunchedEffect(family.id, from, to) {
        board.load(from, to)
        launch { container.cloud.chatChanges(family.id).filter { it == "cheers" }.collect { board.load(from, to) } }
        while (true) { delay(30_000); board.load(from, to) }
    }
    return board
}

/** Little counts under a check-in: ❤️ 2  💪 1  and the stickers it got. */
@Composable
fun CheerCounts(cheers: List<Cheer>, modifier: Modifier = Modifier) {
    if (cheers.isEmpty()) return
    val likes = cheers.count { it.kind == Cheer.LIKE }
    val pushes = cheers.count { it.kind == Cheer.CHEER }
    val stickers = cheers.count { it.kind == Cheer.STICKER }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        if (likes > 0) CountChip("❤️", likes, Category.Mood.tint, Category.Mood.ink)
        if (pushes > 0) CountChip("💪", pushes, Palette.StreakTint, Palette.StreakInk)
        if (stickers > 0) CountChip("🐹", stickers, Category.Fruit.tint, Category.Fruit.ink)
    }
}

@Composable
private fun CountChip(emoji: String, n: Int, bg: Color, ink: Color) {
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(n) { pop.snapTo(0.7f); pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .clip(RoundedCornerShape(9.dp)).background(bg).padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(emoji, fontSize = 10.sp)
        Spacer(Modifier.width(2.dp))
        Text("$n", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ink)
    }
}

/**
 * The sheet that opens from a family member's check-in: ❤️ 赞, 💪 加油 or a 豚豚 sticker, and who has
 * cheered so far. On my own check-in it only lists who cheered me.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CheerSheet(
    check: SharedCheck,
    owner: Member,
    family: Family,
    cheers: List<Cheer>,
    me: String,
    onToggle: (kind: String, meta: JSONObject) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Palette.Bg) {
        CheerSheetBody(check, owner, family, cheers, me, onToggle)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheerSheetBody(
    check: SharedCheck,
    owner: Member,
    family: Family,
    cheers: List<Cheer>,
    me: String,
    onToggle: (kind: String, meta: JSONObject) -> Unit,
) {
    val mine = check.userId == me
    val c = runCatching { Category.valueOf(check.color) }.getOrDefault(Category.Med)
    var more by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding().verticalScroll(rememberScrollState()),
    ) {
        Card {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(owner.name, owner.userId, 44.dp, owner.color)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (mine) "我的「${check.name}」" else "${owner.name}的「${check.name}」", style = Type.Label)
                    Text(
                        when {
                            mine && cheers.isEmpty() -> "家人还没来鼓励，完成更多打卡吧"
                            mine -> "收到 ${cheers.size} 个鼓励"
                            check.done -> "已经完成啦，夸夸${owner.name}"
                            else -> "还没完成，给${owner.name}打打气"
                        },
                        style = Type.Small,
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.tint),
                ) { SvgIcon(com.familyhealth.app.data.IconPaths.byKey(check.icon), c.color, size = 20.dp) }
            }
        }

        if (!mine) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigCheerButton(
                    "❤️", if (check.done) "点赞" else "关心一下", cheers.any { it.fromUser == me && it.kind == Cheer.LIKE },
                    Category.Mood, Modifier.weight(1f),
                ) { onToggle(Cheer.LIKE, JSONObject()) }
                BigCheerButton(
                    "💪", "加油", cheers.any { it.fromUser == me && it.kind == Cheer.CHEER },
                    Category.Sun, Modifier.weight(1f),
                ) { onToggle(Cheer.CHEER, JSONObject()) }
            }
            Card {
                Column(Modifier.padding(14.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("送个豚豚贴纸", style = Type.Label, modifier = Modifier.weight(1f))
                        Text(
                            if (more) "收起" else "更多", fontSize = 13.sp, color = Palette.Muted,
                            modifier = Modifier.pressable { more = !more }.padding(4.dp),
                        )
                    }
                    val list = if (!more) cheerStickers else
                        AssetPacks.all(context).filter { it.id != "festival" }.flatMap { p -> p.items.map { p.id to it.id } }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        maxItemsInEachRow = 4,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        list.forEach { (pack, id) ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.weight(1f).height(78.dp)
                                    .pressable(pressedScale = 0.86f) { onToggle(Cheer.STICKER, AssetPacks.meta(pack, id)) }
                                    .clip(RoundedCornerShape(14.dp)).background(Palette.Field),
                            ) { AssetStickerImage(pack, id, 70.dp) }
                        }
                    }
                }
            }
        }

        if (cheers.isNotEmpty()) {
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (mine) "谁给我鼓励了" else "大家的鼓励", style = Type.Label)
                    cheers.sortedByDescending { it.createdAt }.forEach { x ->
                        val who = family.member(x.fromUser)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(who?.name ?: "家人", x.fromUser, 28.dp, who?.color.orEmpty())
                            Spacer(Modifier.width(10.dp))
                            Text(
                                (if (x.fromUser == me) "我" else who?.name ?: "家人") + when (x.kind) {
                                    Cheer.LIKE -> " 点了赞"
                                    Cheer.CHEER -> " 喊了加油"
                                    else -> " 送了贴纸"
                                },
                                style = Type.Small.copy(color = Palette.Ink), modifier = Modifier.weight(1f),
                            )
                            when (x.kind) {
                                Cheer.LIKE -> Text("❤️", fontSize = 16.sp)
                                Cheer.CHEER -> Text("💪", fontSize = 16.sp)
                                else -> AssetStickerImage(x.meta.optString("pack"), x.meta.optString("id"), 40.dp)
                            }
                        }
                    }
                }
            }
        }
        Text(
            "只有家人可见的打卡能被鼓励，私密的不会出现在这里",
            style = Type.Tiny, modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun BigCheerButton(emoji: String, label: String, on: Boolean, cat: Category, modifier: Modifier, onClick: () -> Unit) {
    val view = LocalView.current
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val bg by androidx.compose.animation.animateColorAsState(if (on) cat.tint else Color.White, label = "cheerBg")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .pressable(pressedScale = 0.94f) {
                view.tick()
                scope.launch { pop.snapTo(0.6f); pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow)) }
                onClick()
            }
            .clip(RoundedCornerShape(20.dp)).background(bg).padding(vertical = 14.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            FloatUp(on, emoji)
            Text(emoji, fontSize = 30.sp, modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value })
        }
        Spacer(Modifier.height(4.dp))
        Text(if (on) "已$label" else label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (on) cat.ink else Palette.Ink)
    }
}

/** When a cheer turns on, a few copies of its emoji drift up and fade. */
@Composable
private fun FloatUp(on: Boolean, emoji: String) {
    val p = remember { Animatable(1f) }
    LaunchedEffect(on) { if (on) { p.snapTo(0f); p.animateTo(1f, tween(900)) } }
    if (p.value >= 1f) return
    listOf(-22f to 0f, 0f to 0.12f, 22f to 0.22f).forEach { (dx, lag) ->
        val t = ((p.value - lag) / (1f - lag)).coerceIn(0f, 1f)
        Text(
            emoji, fontSize = 16.sp,
            modifier = Modifier.graphicsLayer {
                translationX = dx * density / 2f * (1f + t)
                translationY = -t * 60f * density
                alpha = if (t <= 0f) 0f else 1f - t
                scaleX = 0.7f + 0.5f * t; scaleY = scaleX
            },
        )
    }
}

/**
 * On the 今天 page: cheers family sent me that I haven't seen yet. "收下" hides them; "回个谢谢"
 * says thanks in the family chat.
 */
@Composable
fun CheersInbox(container: AppContainer, modifier: Modifier = Modifier) {
    val unseen by CheerWatch.unseen.collectAsStateWithLifecycle()
    val family = container.cloud.familyNow ?: return
    AnimatedVisibility(unseen.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically(), modifier = modifier) {
        CheersInboxCard(
            family, unseen,
            onThanks = { people ->
                container.scope.launch {
                    runCatching { container.cloud.sendText("谢谢${people.joinToString("、")}的鼓励 🥰") }
                }
                CheerWatch.dismiss(unseen.map { it.id })
            },
            onDismiss = { CheerWatch.dismiss(unseen.map { it.id }) },
        )
    }
}

@Composable
fun CheersInboxCard(family: Family, unseen: List<Cheer>, onThanks: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val people = unseen.map { it.fromUser }.distinct().mapNotNull { family.member(it)?.name }
    val sticker = unseen.lastOrNull { it.kind == Cheer.STICKER }
    Card {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("家人给你鼓励啦", style = Type.Label)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        unseen.takeLast(3).reversed().forEach { x ->
                            val who = family.member(x.fromUser)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(who?.name ?: "家人", x.fromUser, 24.dp, who?.color.orEmpty())
                                Spacer(Modifier.width(8.dp))
                                Text(x.sentence(who?.name ?: "家人"), style = Type.Small.copy(color = Palette.Ink), maxLines = 2)
                            }
                        }
                        if (unseen.size > 3) Text("还有 ${unseen.size - 3} 个鼓励", style = Type.Tiny)
                    }
                }
                if (sticker != null) {
                    Spacer(Modifier.width(8.dp))
                    AssetStickerImage(sticker.meta.optString("pack"), sticker.meta.optString("id"), 76.dp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "收下", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Muted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).pressable(pressedScale = 0.95f, onClick = onDismiss)
                        .clip(RoundedCornerShape(14.dp)).background(Palette.Field).padding(vertical = 10.dp),
                )
                Text(
                    "回个谢谢 🥰", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).pressable(pressedScale = 0.95f) { onThanks(people) }
                        .clip(RoundedCornerShape(14.dp)).background(Palette.SwitchOn).padding(vertical = 10.dp),
                )
            }
        }
    }
}
