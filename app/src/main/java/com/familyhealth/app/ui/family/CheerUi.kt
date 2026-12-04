package com.familyhealth.app.ui.family

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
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
        if (stickers > 0) CountChip("🎁", stickers, Category.Fruit.tint, Category.Fruit.ink)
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
        SheetHero(check, owner, cheers, mine, c)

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

/** Top of the cheer sheet, in the poster look: warm rays, 3D 豚豚 and the check-in as a headline. */
@Composable
private fun SheetHero(check: SharedCheck, owner: Member, cheers: List<Cheer>, mine: Boolean, c: Category) {
    val pose = when {
        mine -> com.familyhealth.app.ui.components.Pose.Love
        check.done -> com.familyhealth.app.ui.components.Pose.Cheer
        else -> com.familyhealth.app.ui.components.Pose.Hello
    }
    val rays = androidx.compose.animation.core.rememberInfiniteTransition(label = "rays")
    val turn by rays.animateFloat(
        0f, 360f,
        androidx.compose.animation.core.infiniteRepeatable(tween(40_000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "turn",
    )
    Box(
        Modifier.fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(26.dp), ambientColor = Color(0x33FF8A3D), spotColor = Color(0x33FF8A3D))
            .clip(RoundedCornerShape(26.dp)).background(Peach),
    ) {
        // Slowly turning sun rays behind 豚豚, like an award.
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val cx = size.width - 72.dp.toPx(); val cy = size.height / 2
            val r = size.maxDimension
            for (k in 0 until 14) {
                val a = Math.toRadians((turn + k * 360f / 14).toDouble())
                val b = Math.toRadians((turn + k * 360f / 14 + 9f).toDouble())
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(cx, cy)
                    lineTo(cx + (r * kotlin.math.cos(a)).toFloat(), cy + (r * kotlin.math.sin(a)).toFloat())
                    lineTo(cx + (r * kotlin.math.cos(b)).toFloat(), cy + (r * kotlin.math.sin(b)).toFloat())
                    close()
                }
                drawPath(path, Color.White.copy(alpha = 0.22f))
            }
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(cx, cy), radius = 80.dp.toPx()),
                radius = 80.dp.toPx(), center = androidx.compose.ui.geometry.Offset(cx, cy),
            )
        }
        Row(Modifier.padding(start = 18.dp, top = 16.dp, bottom = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow(if (mine) "MY CHEERS" else "CHEER UP", if (mine) "收到的鼓励" else "为家人加油", Color(0xFFD9692E))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(owner.name, owner.userId, 26.dp, owner.color)
                    Spacer(Modifier.width(6.dp))
                    Text(if (mine) "我的打卡" else "${owner.name}的打卡", fontSize = 13.sp, color = CocoaSoft, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    check.name, fontFamily = HeadlineFont, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp,
                    color = Cocoa, maxLines = 2,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.9f)).padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        SvgIcon(com.familyhealth.app.data.IconPaths.byKey(check.icon), c.color, size = 13.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when {
                                check.done && check.target > 1 -> "完成 ${check.count}/${check.target}"
                                check.done -> "已完成"
                                else -> "进行中 ${check.count}/${check.target}"
                            },
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.ink,
                        )
                    }
                    if (cheers.isNotEmpty()) TallyChip("💝", "${cheers.size} 个鼓励")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        mine && cheers.isEmpty() -> "家人还没来，先给自己一个赞"
                        mine -> "大家都在为你骄傲"
                        check.done -> "已经做完啦，夸夸${owner.name}"
                        else -> "还没做完，给${owner.name}打打气"
                    },
                    fontSize = 12.sp, color = CocoaSoft,
                )
            }
            com.familyhealth.app.ui.components.Tuntun(pose, 118.dp)
        }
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
            .shadow(if (on) 8.dp else 2.dp, RoundedCornerShape(22.dp), ambientColor = cat.color.copy(alpha = 0.3f), spotColor = cat.color.copy(alpha = 0.3f))
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color.White, bg)))
            .border(1.5.dp, if (on) cat.color.copy(alpha = 0.35f) else Color.Transparent, RoundedCornerShape(22.dp))
            .padding(vertical = 16.dp),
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

/* ---------- the poster look: soft gradients, 3D 豚豚, letter-spaced eyebrow, serif headline ---------- */

private val Peach = Brush.verticalGradient(listOf(Color(0xFFFFF4E8), Color(0xFFFFE3D3), Color(0xFFFFD6CF)))
private val Blush = Color(0xFFE2557A)
private val Cocoa = Color(0xFF4A2E22)
private val CocoaSoft = Color(0xFF8A6656)
private val HeadlineFont = FontFamily.Serif
private val ThanksBrush = Brush.horizontalGradient(listOf(Color(0xFFFF8A8A), Color(0xFFFF6F91)))

@Composable
private fun Eyebrow(latin: String, zh: String, color: Color) {
    Text(
        "$latin  ·  $zh", fontSize = 10.sp, letterSpacing = 2.4.sp, fontWeight = FontWeight.Bold, color = color,
        maxLines = 1,
    )
}

/** Hearts and sparkles drifting slowly around 豚豚. */
@Composable
private fun Sparkles(modifier: Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "sparkles")
    val p by t.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(tween(3200, easing = androidx.compose.animation.core.LinearEasing)),
        label = "p",
    )
    Box(modifier) {
        listOf(
            Triple("💗", 0.08f to 0.30f, 0f), Triple("✨", 0.82f to 0.12f, 0.33f),
            Triple("💛", 0.88f to 0.62f, 0.66f), Triple("✦", 0.02f to 0.70f, 0.5f),
        ).forEach { (glyph, pos, lag) ->
            val q = (p + lag) % 1f
            val wave = kotlin.math.sin(q * 2 * Math.PI).toFloat()
            Text(
                glyph, fontSize = if (glyph == "✦") 12.sp else 14.sp, color = Color(0xFFFFB547),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        translationX = pos.first * 104.dp.toPx()
                        translationY = pos.second * 104.dp.toPx() - wave * 6.dp.toPx()
                        alpha = 0.55f + 0.45f * kotlin.math.abs(wave)
                        scaleX = 0.85f + 0.2f * kotlin.math.abs(wave); scaleY = scaleX
                    },
            )
        }
    }
}

@Composable
private fun TallyChip(emoji: String, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.85f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(emoji, fontSize = 11.sp)
        Spacer(Modifier.width(3.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Cocoa)
    }
}

private fun ago(t: java.time.Instant): String {
    val m = java.time.Duration.between(t, java.time.Instant.now()).toMinutes()
    return when {
        m < 1 -> "刚刚"
        m < 60 -> "$m 分钟前"
        m < 24 * 60 -> "${m / 60} 小时前"
        else -> "昨天"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheersInboxCard(family: Family, unseen: List<Cheer>, onThanks: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val people = unseen.map { it.fromUser }.distinct().mapNotNull { family.member(it)?.name }
    val likes = unseen.count { it.kind == Cheer.LIKE }
    val pushes = unseen.count { it.kind == Cheer.CHEER }
    val stickers = unseen.count { it.kind == Cheer.STICKER }
    val who = when {
        people.isEmpty() -> "家人"
        people.size <= 2 -> people.joinToString("和")
        else -> "${people.take(2).joinToString("、")}等 ${people.size} 人"
    }
    Box(
        Modifier.fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(26.dp), ambientColor = Color(0x33FF7A6B), spotColor = Color(0x33FF7A6B))
            .clip(RoundedCornerShape(26.dp)).background(Peach),
    ) {
        // A soft glow behind 豚豚.
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp).size(150.dp)
                .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Transparent)), CircleShape),
        )
        Column(Modifier.padding(18.dp)) {
            Row {
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    Eyebrow("FAMILY LOVE", "家人的鼓励", Blush.copy(alpha = 0.85f))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${who}\n给你加油啦！", fontFamily = HeadlineFont, fontWeight = FontWeight.Bold,
                        fontSize = 22.sp, lineHeight = 30.sp, color = Cocoa,
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (likes > 0) TallyChip("❤️", "$likes 个赞")
                        if (pushes > 0) TallyChip("💪", "$pushes 声加油")
                        if (stickers > 0) TallyChip("🎁", "$stickers 张贴纸")
                    }
                }
                Box(Modifier.size(118.dp), contentAlignment = Alignment.BottomCenter) {
                    Sparkles(Modifier.matchParentSize())
                    com.familyhealth.app.ui.components.Tuntun(com.familyhealth.app.ui.components.Pose.Love, 104.dp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.78f)).padding(12.dp),
            ) {
                unseen.takeLast(3).reversed().forEach { x ->
                    val m = family.member(x.fromUser)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(m?.name ?: "家人", x.fromUser, 30.dp, m?.color.orEmpty())
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(x.sentence(m?.name ?: "家人"), fontSize = 14.sp, color = Cocoa, maxLines = 2)
                            Text(ago(x.createdAt), fontSize = 11.sp, color = CocoaSoft)
                        }
                        if (x.kind == Cheer.STICKER) {
                            Spacer(Modifier.width(6.dp))
                            AssetStickerImage(x.meta.optString("pack"), x.meta.optString("id"), 46.dp)
                        }
                    }
                }
                if (unseen.size > 3) Text("还有 ${unseen.size - 3} 个鼓励", fontSize = 12.sp, color = CocoaSoft)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "收下", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = CocoaSoft,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).pressable(pressedScale = 0.95f, onClick = onDismiss)
                        .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.7f)).padding(vertical = 11.dp),
                )
                Text(
                    "回个谢谢 🥰", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1.4f).pressable(pressedScale = 0.95f) { onThanks(people) }
                        .shadow(6.dp, RoundedCornerShape(50), ambientColor = Color(0x55FF6F91), spotColor = Color(0x55FF6F91))
                        .clip(RoundedCornerShape(50)).background(ThanksBrush).padding(vertical = 11.dp),
                )
            }
        }
    }
}
