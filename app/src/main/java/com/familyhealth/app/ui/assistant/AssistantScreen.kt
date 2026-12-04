package com.familyhealth.app.ui.assistant

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.AppContainer
import com.familyhealth.app.ai.Action
import com.familyhealth.app.ai.Memories
import com.familyhealth.app.ai.Reply
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.Photos
import com.familyhealth.app.data.AssistantMessage
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.reminder.Briefing
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.Tuntun
import com.familyhealth.app.ui.components.TuntunAvatar
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.family.BubbleInk
import com.familyhealth.app.ui.family.BubbleMine
import com.familyhealth.app.ui.family.ChatGreen
import com.familyhealth.app.ui.family.StickerMessage
import com.familyhealth.app.ui.family.builtinMeta
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Settings for 豚豚 that stay on this phone. */
object TuntunPrefs {
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("tuntun", android.content.Context.MODE_PRIVATE)
    fun autoMemory(c: android.content.Context) = prefs(c).getBoolean("auto_memory", true)
    fun setAutoMemory(c: android.content.Context, on: Boolean) = prefs(c).edit().putBoolean("auto_memory", on).apply()
}

/**
 * Chat with 豚豚. Answers stream in from the shared AI model, can offer to create things (each confirmed
 * on a card first) and can end with a 豚豚 sticker. The conversation is saved and synced to the cloud.
 * Quick-topic chips and offline use answer from the local records.
 */
@Composable
fun AssistantScreen(container: AppContainer, onBack: () -> Unit, quick: String? = null) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val messages by container.db.sync().observeChat().collectAsState(initial = null)
    var insights by remember { mutableStateOf<Insights?>(null) }
    var busy by remember { mutableStateOf(false) }
    /** The answer while it is streaming in, before it is saved. */
    var partial by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    val notes = remember { mutableStateMapOf<String, Memories.Change>() }
    val list = rememberLazyListState()
    var showPlan by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    val session by container.cloud.session.collectAsState()
    /** Messages after this time have not been through a memory update yet. */
    var memorizedAt by remember { mutableStateOf(System.currentTimeMillis()) }

    /**
     * Lets 豚豚 fold the conversation since the last update into its memory (design doc 「什么时候写」).
     * [explicit]: the person said 记住 / 忘掉, so it runs even with automatic updates off and after one message.
     */
    suspend fun consolidate(explicit: Boolean, attachTo: String?) {
        if (container.cloud.userId == null) return
        if (!explicit && !TuntunPrefs.autoMemory(context)) return
        val since = memorizedAt
        val fresh = container.db.sync().recentChat(40).filter { it.createdAt >= since }
        if (fresh.count { it.role == "user" } < if (explicit) 1 else 2) return
        memorizedAt = System.currentTimeMillis()
        val change = Memories.memorize(container, fresh.map { it.role to it.content })
        if (change != null && attachTo != null) notes[attachTo] = change
    }
    // A stretch of chat ends after 3 quiet minutes, or when the person leaves this screen.
    LaunchedEffect(messages?.size) {
        delay(3 * 60_000L)
        consolidate(explicit = false, attachTo = messages?.lastOrNull { it.role == "assistant" }?.uid)
    }
    val consolidateLater by androidx.compose.runtime.rememberUpdatedState<suspend () -> Unit>({ consolidate(false, null) })
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { container.scope.launch { consolidateLater() } }
    }

    LaunchedEffect(Unit) { insights = Insights.load(container) }
    val count = (messages?.size ?: 0) + (if (partial != null || busy) 1 else 0)
    LaunchedEffect(count, partial?.length?.div(40)) {
        if (count > 0) list.animateScrollToItem(list.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
    }

    fun save(role: String, content: String, actions: JSONArray = JSONArray()) =
        AssistantMessage(role = role, content = content, actions = actions.toString())

    fun ask(question: String, topic: Insights.Topic?, photo: java.io.File? = null) {
        if (busy || (question.isBlank() && photo == null)) return
        val q = question.trim().ifEmpty { "帮我看看这顿吃了什么，记到打卡里" }
        busy = true
        scope.launch {
            val past = container.db.sync().recentChat(16)
            container.db.sync().putMessage(save("user", (photo?.let { ChatPhoto.token(it) } ?: "") + q))
            val fresh = Insights.load(container).also { insights = it }
            val local = {
                (topic ?: Insights.route(q))?.let { fresh.answer(it) }
                    ?: "这个问题豚豚暂时还答不上来 🙈\n我可以根据你的打卡记录回答：今天进度、这周回顾、喝水、心情和小建议。"
            }
            var answer: String
            var actions = JSONArray()
            if (topic == null && session != null) {
                answer = try {
                    partial = ""
                    val a = com.familyhealth.app.ai.Ask.ai(container, q, photo, fresh, past) { d -> partial = (partial ?: "") + d }
                    actions = a.actions
                    // Simple records are written straight away; their cards show 已记下 with 撤销.
                    com.familyhealth.app.ai.Ask.autoRun(container, context, actions)
                    a.text
                } catch (e: CloudException) {
                    when (e.code) {
                        503 -> local()
                        429 -> "今天和我聊得有点多啦，明天再来找我吧 🌙\n先给你看看本地的小结：\n\n" + local()
                        else -> (partial?.takeIf { it.isNotBlank() }?.let { Reply.visible(it) + "\n\n（网络断了一下，没说完）" })
                            ?: ("网络好像不太顺畅，先用本地记录回答你：\n\n" + local())
                    }
                } catch (e: Exception) {
                    "网络好像不太顺畅，先用本地记录回答你：\n\n" + local()
                }
            } else {
                delay(450L + (q.length * 12L).coerceAtMost(400L))
                answer = if (topic == null && session == null) local() + "\n\n（登录后可以随便问豚豚问题哦）" else local()
            }
            val reply = save("assistant", answer, actions)
            container.db.sync().putMessage(reply)
            partial = null
            busy = false

            // Asked to remember or forget something: update the memory right away.
            if (topic == null && Memories.askWords.any { q.contains(it) }) consolidate(explicit = true, attachTo = reply.uid)
        }
    }

    // A photo waiting to be sent with the next message, and the ways to get one.
    var attached by remember { mutableStateOf<java.io.File?>(null) }
    var photoMenu by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf<java.io.File?>(null) }
    fun take(uri: android.net.Uri) {
        scope.launch {
            attached = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ChatPhoto.save(context, Photos.compress(context, uri, maxSide = 1024, quality = 80)) }
            }.getOrNull()
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = shot
        if (ok && f != null) take(android.net.Uri.fromFile(f))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::take) }
    if (photoMenu) PhotoChoice(
        onCamera = {
            photoMenu = false
            val f = ChatPhoto.cameraFile(context).also { shot = it }
            runCatching { camera.launch(androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", f)) }
        },
        onGallery = { photoMenu = false; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onDismiss = { photoMenu = false },
    )

    // Shortcuts from the long-press menu of the 豚豚 button.
    var quickDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(quick, messages != null) {
        if (quickDone || messages == null) return@LaunchedEffect
        quickDone = true
        when (quick) {
            "diary" -> ask("帮我根据今天的记录写一篇日记", null)
            "photo" -> photoMenu = true
            "todo" -> text = "帮我加个待办："
            "habit" -> text = "帮我加个打卡："
        }
    }

    /** Changes one action of a saved answer and saves the answer again. */
    suspend fun update(m: AssistantMessage, index: Int, change: (JSONObject) -> Unit) {
        val fresh = container.db.sync().message(m.uid) ?: m
        val arr = runCatching { JSONArray(fresh.actions) }.getOrDefault(JSONArray())
        arr.optJSONObject(index)?.let(change)
        container.db.sync().putMessage(fresh.copy(actions = arr.toString(), dirty = true, updatedAt = System.currentTimeMillis()))
    }

    fun setState(m: AssistantMessage, index: Int, state: String) {
        container.scope.launch { update(m, index) { it.put("state", state) } }
    }

    suspend fun toast(msg: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun confirm(m: AssistantMessage, index: Int) {
        val a = runCatching { JSONArray(m.actions).getJSONObject(index) }.getOrNull() ?: return
        container.scope.launch {
            try {
                val undo = Action.run(container, context, a)
                update(m, index) { it.put("state", Action.DONE).put("undo", undo) }
            } catch (e: Exception) {
                toast("没做成：${e.message ?: "再试一次"}")
            }
        }
    }

    fun undo(m: AssistantMessage, index: Int) {
        val u = runCatching { JSONArray(m.actions).getJSONObject(index).getJSONObject("undo") }.getOrNull() ?: return
        container.scope.launch {
            try {
                Action.undo(container, context, u)
                update(m, index) { it.put("state", Action.UNDONE).remove("undo") }
            } catch (e: Exception) {
                toast("撤销没成功：${e.message ?: "再试一次"}")
            }
        }
    }

    /** The action being changed on the 修改 sheet. */
    var editing by remember { mutableStateOf<Pair<AssistantMessage, Int>?>(null) }
    editing?.let { (m, i) ->
        val a = runCatching { JSONArray(m.actions).getJSONObject(i) }.getOrNull()
        if (a == null) editing = null
        else ActionEditSheet(a, onDismiss = { editing = null }) { values ->
            editing = null
            container.scope.launch {
                // Already written (豚豚 records simple things straight away): take it back, then write the corrected one.
                val cur = runCatching { JSONArray((container.db.sync().message(m.uid) ?: m).actions).getJSONObject(i) }.getOrNull()
                if (cur?.optString("state") == Action.DONE) {
                    cur.optJSONObject("undo")?.let { u -> runCatching { Action.undo(container, context, u) } }
                    update(m, i) { it.put("state", Action.PENDING).remove("undo") }
                }
                update(m, i) { o -> values.forEach { (k, v) -> Action.setField(o, k, v) } }
                // Confirm right away with the changes: that is what 修改 then 保存 means.
                container.db.sync().message(m.uid)?.let { confirm(it, i) }
            }
        }
    }

    if (showPlan) BriefingSheet(onDismiss = { showPlan = false }) { c ->
        Briefing.save(context.applicationContext, c)
        container.scope.launch { Reminders.rescheduleAll(context.applicationContext) }
    }
    if (showMemory) MemorySheet(container, onDismiss = { showMemory = false })

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("豚豚", onBack) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundIcon(IconPaths.HEART) { showMemory = true }
                RoundIcon(IconPaths.BELL) { showPlan = true }
            }
        }
        LazyColumn(
            state = list,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 16.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            val all = messages.orEmpty()
            if (messages != null && all.isEmpty()) {
                item(key = "hero") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).appear(0)) {
                        Tuntun(if (busy) Pose.Think else Pose.Hello, 140.dp)
                        Text("我是豚豚，你的健康小助手", style = Type.Section)
                        Spacer(Modifier.size(4.dp))
                        Text("可以问我问题；说一句「喝了一杯水」，我就帮你记上", style = Type.Small, textAlign = TextAlign.Center)
                    }
                }
                insights?.let { i -> item(key = "greeting") { TuntunBubble(container, i.greeting()) } }
            }
            items(all, key = { it.uid }) { m ->
                Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (m.role == "user") MyBubble(m.content)
                    else {
                        TuntunBubble(container, m.content)
                        val arr = runCatching { JSONArray(m.actions) }.getOrDefault(JSONArray())
                        if (arr.length() > 0) ActionCards(
                            arr,
                            onConfirm = { confirm(m, it) },
                            onEdit = { editing = m to it },
                            onDismiss = { setState(m, it, Action.DISMISSED) },
                            onUndo = { undo(m, it) },
                            onConfirmAll = {
                                container.scope.launch {
                                    // One after another, so each saves on top of the last.
                                    for (i in 0 until arr.length()) if (arr.optJSONObject(i)?.optString("state") == Action.PENDING) {
                                        val cur = container.db.sync().message(m.uid) ?: m
                                        val a = JSONArray(cur.actions).getJSONObject(i)
                                        try {
                                            val u = Action.run(container, context, a)
                                            update(cur, i) { it.put("state", Action.DONE).put("undo", u) }
                                        } catch (e: Exception) { toast("没做成：${e.message ?: "再试一次"}") }
                                    }
                                }
                            },
                        )
                        notes[m.uid]?.let { ch -> MemoryNote(ch, onOpen = { showMemory = true }) { scope.launch { Memories.undo(container, ch); notes.remove(m.uid) } } }
                    }
                }
            }
            val p = partial
            if (p != null && Reply.visible(p).isNotEmpty()) item(key = "partial") { TuntunBubble(container, Reply.visible(p), streaming = true) }
            else if (busy) item(key = "typing") { Typing() }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Insights.Topic.entries.forEach { t ->
                Text(
                    t.label, fontSize = 13.sp, color = Palette.Ink,
                    modifier = Modifier
                        .pressable(pressedScale = 0.92f) { ask(t.label, t) }
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
        Column(Modifier.fillMaxWidth().background(Color.White).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))) {
        AnimatedVisibility(attached != null) {
            attached?.let { f ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp, top = 10.dp)) {
                    PhotoThumb(f, 64.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("发给豚豚看看", style = Type.Tiny, modifier = Modifier.weight(1f))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(end = 12.dp).size(30.dp).pressable { attached = null }.clip(CircleShape).background(Palette.Bg),
                    ) { SvgIcon(IconPaths.CLOSE, Palette.Faint, size = 13.dp, stroke = 2.2f) }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(end = 8.dp).size(44.dp).pressable(pressedScale = 0.86f) { photoMenu = true }.clip(CircleShape).background(Palette.Bg),
            ) { SvgIcon(IconPaths.CAMERA, Palette.Ink, size = 21.dp, stroke = 2f) }
            InputBox(text, { text = it }, if (attached != null) "说点什么，或者直接发送" else "问问豚豚，或者说「明早8点提醒我吃药」", modifier = Modifier.weight(1f), singleLine = false, minHeight = 44.dp, maxLength = 500)
            AnimatedVisibility(text.isNotBlank() || attached != null, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(44.dp)
                        .pressable(pressedScale = 0.86f) { ask(text, null, attached); text = ""; attached = null }
                        .clip(CircleShape)
                        .background(ChatGreen),
                ) { SvgIcon("M5 12h14M13 6l6 6l-6 6", Color.White, size = 20.dp, stroke = 2.4f) }
            }
        }
        }
    }
}

@Composable
private fun RoundIcon(path: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(40.dp).pressable(onClick = onClick).clip(CircleShape).background(Color.White),
    ) { SvgIcon(path, Palette.Ink, size = 19.dp, stroke = 2f) }
}

@Composable
private fun MyBubble(content: String) {
    val photo = ChatPhoto.file(content)
    val text = ChatPhoto.strip(content, "")
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(start = 48.dp)) {
        if (photo != null) PhotoThumb(photo, 150.dp)
        if (text.isNotBlank()) Text(
            text, fontSize = 15.sp, lineHeight = 22.sp, color = BubbleInk,
            modifier = Modifier
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                .background(BubbleMine)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

private val stickerToken = Regex("\\[\\[sticker:([a-z]+)]]")

/** 豚豚's answer: avatar, white bubble, and the sticker it chose (if any) underneath. */
@Composable
private fun TuntunBubble(container: AppContainer, raw: String, streaming: Boolean = false) {
    val sticker = stickerToken.find(raw)?.groupValues?.get(1)
    val text = raw.replace(stickerToken, "").trim()
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(end = 36.dp)) {
        TuntunAvatar(34.dp)
        Spacer(Modifier.width(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (text.isNotEmpty()) Text(
                text + if (streaming) " ▍" else "",
                fontSize = 15.sp, lineHeight = 23.sp, color = Palette.Ink,
                modifier = Modifier
                    .shadow(1.dp, RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp), clip = false)
                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
            if (sticker != null) StickerMessage(container, builtinMeta(sticker))
        }
    }
}

/**
 * What 豚豚 offered to do, each on its own card. Nothing happens without a tap:
 * 确认 does it, 修改 opens the fields first, × drops it, and once done 撤销 puts things back.
 */
@Composable
private fun ActionCards(
    arr: JSONArray,
    onConfirm: (Int) -> Unit,
    onEdit: (Int) -> Unit,
    onDismiss: (Int) -> Unit,
    onUndo: (Int) -> Unit,
    onConfirmAll: () -> Unit,
) {
    val pending = (0 until arr.length()).count { arr.optJSONObject(it)?.optString("state") == Action.PENDING }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(start = 42.dp, end = 8.dp)) {
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            ActionCard(a, onConfirm = { onConfirm(i) }, onEdit = { onEdit(i) }, onDismiss = { onDismiss(i) }, onUndo = { onUndo(i) })
        }
        if (pending > 1) Text(
            "全部确认（$pending）", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().pressable(onClick = onConfirmAll).clip(RoundedCornerShape(14.dp)).background(ChatGreen).padding(vertical = 10.dp),
        )
    }
}

@Composable
private fun ActionCard(a: JSONObject, onConfirm: () -> Unit, onEdit: () -> Unit, onDismiss: () -> Unit, onUndo: () -> Unit) {
    if (a.optString("type") == Action.NUTRITION) { NutritionCard(a); return }
    val look = Action.look(a)
    val state = a.optString("state", Action.PENDING)
    val faded = state == Action.DISMISSED || state == Action.UNDONE
    // A little pop when the card flips to done.
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(state) {
        if (state == Action.DONE) { pop.snapTo(0.94f); pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 500f)) }
    }
    val canEdit = Action.editable(a).isNotEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (faded) 0.55f else 1f; scaleX = pop.value; scaleY = pop.value }
            .clip(RoundedCornerShape(16.dp))
            .background(if (state == Action.DONE) look.category.tint.copy(alpha = 0.45f) else Color.White)
            .border(1.dp, look.category.color.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(look.category.tint),
            ) { SvgIcon(look.icon, look.category.color, size = 19.dp, stroke = 2.2f) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(look.label, fontSize = 11.sp, color = look.category.ink, fontWeight = FontWeight.SemiBold)
                Text(look.title, fontSize = 15.sp, color = Palette.Ink, fontWeight = FontWeight.SemiBold, maxLines = if (a.optString("type") == "diary") 4 else 2)
                if (look.detail.isNotEmpty()) Text(look.detail, fontSize = 12.sp, color = Palette.Faint, maxLines = 2)
            }
            when (state) {
                Action.DONE -> Text(if (a.optBoolean("auto")) "✓ 已记下" else "✓ 好了", fontSize = 13.sp, color = ChatGreen, fontWeight = FontWeight.SemiBold)
                Action.DISMISSED -> Text("不要了", fontSize = 13.sp, color = Palette.Faint)
                Action.UNDONE -> Text("已撤销", fontSize = 13.sp, color = Palette.Faint)
                else -> Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(30.dp).pressable(onClick = onDismiss).clip(CircleShape).background(Palette.Bg),
                ) { SvgIcon(IconPaths.CLOSE, Palette.Faint, size = 13.dp, stroke = 2.2f) }
            }
        }
        when (state) {
            Action.PENDING, "" -> Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            ) {
                if (canEdit) CardButton("修改", Modifier.weight(1f), fill = Palette.Bg, ink = Palette.Ink, onClick = onEdit)
                CardButton("确认", Modifier.weight(1f), fill = look.category.color, ink = Color.White, onClick = onConfirm)
            }
            Action.DONE -> if (a.has("undo")) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                // Written straight away by 豚豚: it can still be corrected.
                if (a.optBoolean("auto") && canEdit) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.pressable(onClick = onEdit).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    SvgIcon(IconPaths.NOTE, Palette.Faint, size = 13.dp, stroke = 2.2f)
                    Spacer(Modifier.width(4.dp))
                    Text("修改", fontSize = 12.sp, color = Palette.Ink)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.pressable(onClick = onUndo).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    SvgIcon(IconPaths.UNDO, Palette.Faint, size = 13.dp, stroke = 2.2f)
                    Spacer(Modifier.width(4.dp))
                    Text("撤销", fontSize = 12.sp, color = Palette.Ink)
                }
            }
            else -> {}
        }
    }
}

@Composable
private fun CardButton(label: String, modifier: Modifier, fill: Color, ink: Color, onClick: () -> Unit) {
    Text(
        label, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = modifier.pressable(pressedScale = 0.94f, onClick = onClick).clip(RoundedCornerShape(12.dp)).background(fill).padding(vertical = 8.dp),
    )
}

/** 修改: the action's main fields as text boxes; 保存并确认 does it with the changes. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ActionEditSheet(a: JSONObject, onDismiss: () -> Unit, onSave: (Map<String, String>) -> Unit) {
    val fields = remember(a) { Action.editable(a) }
    val values = remember(a) { mutableStateMapOf<String, String>().apply { fields.forEach { (k, _) -> put(k, Action.field(a, k)) } } }
    val look = Action.look(a)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
        ) {
            Text("修改 · ${look.label}", style = Type.Section)
            fields.forEach { (k, label) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = Type.Tiny)
                    InputBox(
                        values[k].orEmpty(), { values[k] = it }, label, modifier = Modifier.fillMaxWidth(),
                        singleLine = k !in setOf("text", "note"), minHeight = if (k == "text") 96.dp else 44.dp, maxLength = 2000,
                    )
                }
            }
            CardButton("保存并确认", Modifier.fillMaxWidth(), fill = look.category.color, ink = Color.White) { onSave(values.toMap()) }
        }
    }
}

/** Take a photo or pick one, to send to 豚豚. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PhotoChoice(onCamera: () -> Unit, onGallery: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Text("发张照片给豚豚", style = Type.Section)
            Text("拍下你吃的东西，豚豚帮你记到打卡里", style = Type.Tiny)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PhotoOption(IconPaths.CAMERA, "拍照", Category.Meal, Modifier.weight(1f), onCamera)
                PhotoOption("M4 5h16v14H4z M8 13l3-3l5 5 M14 11l2-2l4 4", "从相册选", Category.Water, Modifier.weight(1f), onGallery)
            }
        }
    }
}

@Composable
private fun PhotoOption(icon: String, label: String, cat: Category, modifier: Modifier, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.pressable(onClick = onClick).clip(RoundedCornerShape(18.dp)).background(cat.tint).padding(vertical = 18.dp),
    ) {
        SvgIcon(icon, cat.color, size = 28.dp, stroke = 2f)
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 14.sp, color = cat.ink, fontWeight = FontWeight.SemiBold)
    }
}

/** A photo in the chat, from this phone; a grey tile when it is not on this phone. */
@Composable
private fun PhotoThumb(f: java.io.File, size: androidx.compose.ui.unit.Dp) {
    val bmp by produceState<android.graphics.Bitmap?>(null, f) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                android.graphics.BitmapFactory.decodeFile(f.path, opts)
            }.getOrNull()
        }
    }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(Palette.Bg)) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), "照片", contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        else SvgIcon(IconPaths.CAMERA, Palette.Faint, size = 22.dp, stroke = 2f)
    }
}

/** Photos sent to 豚豚: kept in the app's files, marked in the message as [[photo:path]]. */
object ChatPhoto {
    private val token = Regex("\\[\\[photo:([^\\]]+)]]\\n?")

    fun token(f: java.io.File) = "[[photo:${f.path}]]\n"
    fun file(content: String): java.io.File? = token.find(content)?.groupValues?.get(1)?.let { java.io.File(it) }
    fun strip(content: String, with: String = "[照片] "): String = content.replace(token, with)

    fun save(context: android.content.Context, jpeg: ByteArray): java.io.File {
        val dir = java.io.File(context.filesDir, "chat-photos").apply { mkdirs() }
        return java.io.File(dir, "p" + System.currentTimeMillis().toString(36) + ".jpg").apply { writeBytes(jpeg) }
    }

    /** A file the camera app writes into; shared through the app's file provider. */
    fun cameraFile(context: android.content.Context): java.io.File {
        val dir = java.io.File(context.cacheDir, "chat-files").apply { mkdirs() }
        return java.io.File(dir, "camera.jpg").apply { delete() }
    }

    fun base64(f: java.io.File): String = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
}

/** "豚豚记住了：…" under an answer: tap to see the whole memory, or undo. */
@Composable
private fun MemoryNote(change: Memories.Change, onOpen: () -> Unit, onUndo: () -> Unit) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(start = 42.dp, end = 8.dp)
            .clip(RoundedCornerShape(12.dp)).background(Color(0xFFEFF8E8)).pressable(onClick = onOpen).padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text("🌱", fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        Text("豚豚记住了：${change.summary}", fontSize = 12.sp, lineHeight = 17.sp, color = BubbleInk, modifier = Modifier.weight(1f))
        Text("撤销", fontSize = 12.sp, color = ChatGreen, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp).pressable(onClick = onUndo))
    }
}

/** Three dots bobbing one after another while 豚豚 thinks. */
@Composable
private fun Typing() {
    val t = rememberInfiniteTransition(label = "typing")
    val phase by t.animateFloat(0f, 3f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "phase")
    Row(verticalAlignment = Alignment.CenterVertically) {
        TuntunAvatar(34.dp)
        Spacer(Modifier.width(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White).padding(horizontal = 16.dp, vertical = 11.dp),
        ) {
            repeat(3) { i ->
                val lift = (1f - kotlin.math.abs(((phase - i + 3f) % 3f) - 0.5f) * 2f).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .graphicsLayer { translationY = -4.dp.toPx() * lift }
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Palette.Faint.copy(alpha = 0.5f + 0.5f * lift)),
                )
            }
        }
    }
}

/** Morning and evening summary settings: a toggle and a time for each. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun BriefingSheet(onDismiss: () -> Unit, onSave: (Briefing.Config) -> Unit) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("豚豚的小结和关心", style = Type.Section)
            Spacer(Modifier.height(4.dp))
            Text("豚豚会在设定的时间发通知，告诉你今天的安排、完成情况，每周日再写一份周报。小结也会出现在这里的聊天里。", style = Type.Small)
            Spacer(Modifier.height(16.dp))
            BriefingSettings(onSave)
        }
    }
}

/** The three scheduled summaries with their switches and times. */
@Composable
internal fun BriefingSettings(onSave: (Briefing.Config) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var c by remember { mutableStateOf(Briefing.config(ctx)) }
    fun update(n: Briefing.Config) { c = n; onSave(n) }
    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            BriefRow("☀️", "早安小结", "今天的安排和待办", c.morningOn, c.morning, { update(c.copy(morningOn = it)) }) { update(c.copy(morning = it)) }
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Palette.Track))
            BriefRow("🌙", "晚间回顾", "今天的完成情况和小建议", c.eveningOn, c.evening, { update(c.copy(eveningOn = it)) }) { update(c.copy(evening = it)) }
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Palette.Track))
            BriefRow("📋", "每周周报", "每周日，睡眠饮食打卡心情", c.weeklyOn, c.weekly, { update(c.copy(weeklyOn = it)) }) { update(c.copy(weekly = it)) }
        }
    }
    Spacer(Modifier.height(12.dp))
    CareSetting()
}

/** 主动关心 on or off. */
@Composable
internal fun CareSetting() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(com.familyhealth.app.reminder.Care.isOn(ctx)) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("💗", fontSize = 24.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("主动关心", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                Text("喝水太少、睡得太晚、没吃午饭、心情连着低落时，豚豚轻轻说一句。一天最多 2 条，免打扰时不发", style = Type.Small)
            }
            Spacer(Modifier.width(10.dp))
            androidx.compose.material3.Switch(
                checked = on,
                onCheckedChange = {
                    on = it
                    com.familyhealth.app.reminder.Care.setOn(ctx, it)
                    scope.launch { Reminders.rescheduleAll(ctx.applicationContext) }
                },
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Palette.SwitchOn, checkedThumbColor = Color.White),
            )
        }
    }
}

@Composable
private fun BriefRow(
    emoji: String, title: String, sub: String, on: Boolean, at: java.time.LocalTime,
    onToggle: (Boolean) -> Unit, onTime: (java.time.LocalTime) -> Unit,
) {
    val clock = com.familyhealth.app.ui.components.rememberClockPicker()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(emoji, fontSize = 24.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            Text(sub, style = Type.Small)
        }
        Text(
            "%02d:%02d".format(at.hour, at.minute),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            color = if (on) Palette.Ink else Palette.Faint,
            modifier = Modifier
                .pressable {
                    clock(at, title) { onTime(it) }
                }
                .clip(RoundedCornerShape(10.dp))
                .background(Palette.Bg)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Spacer(Modifier.width(10.dp))
        androidx.compose.material3.Switch(
            checked = on, onCheckedChange = onToggle,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Palette.SwitchOn, checkedThumbColor = Color.White),
        )
    }
}
