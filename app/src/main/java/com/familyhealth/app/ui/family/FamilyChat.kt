package com.familyhealth.app.ui.family

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.time.Instant
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.Family
import com.familyhealth.app.cloud.Message
import com.familyhealth.app.cloud.Photos
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The family chat: text, photos and check-in cards, refreshed every few seconds while open. */
@Composable
fun ChatPane(container: AppContainer, family: Family, contentPadding: PaddingValues) {
    val cloud = container.cloud
    val me = cloud.userId.orEmpty()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = remember(family.id) { mutableStateListOf<Message>() }
    var likes by remember { mutableStateOf<Map<Long, List<String>>>(emptyMap()) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    /** Waiting for 豚豚 to answer an @豚豚 question. */
    var tuntunThinking by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Message?>(null) }
    var hasOlder by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Message?>(null) }
    val poke = remember { kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED) }
    var live by remember { mutableStateOf(false) }
    val list = rememberLazyListState()

    fun addAll(new: List<Message>) {
        val known = messages.map { it.id }.toHashSet()
        messages.addAll(new.filter { it.id !in known })
        messages.sortBy { it.id }
    }

    // Realtime pushes wake the loop below at once; polling stays as a slow safety net.
    LaunchedEffect(family.id) {
        cloud.chatChanges(family.id).collect { live = true; poke.trySend(Unit) }
    }

    LaunchedEffect(family.id) {
        while (true) {
            try {
                val last = messages.lastOrNull()?.id
                val new = if (last == null) cloud.messages() else cloud.messages(afterId = last)
                if (last == null && new.size < 60) hasOlder = false
                addAll(new)
                likes = cloud.likes(messages.takeLast(80).map { it.id })
                error = null
            } catch (e: CloudException) {
                error = e.message
            }
            loaded = true
            kotlinx.coroutines.withTimeoutOrNull(if (live) 30_000L else 5_000L) { poke.receive() }
        }
    }

    // Keep the newest message in view when something arrives and we are near the bottom.
    LaunchedEffect(messages.lastOrNull()?.id) {
        if (messages.isNotEmpty() && list.firstVisibleItemIndex <= 3) list.animateScrollToItem(0)
    }

    // Load older history when scrolled to the top.
    val atTop by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index == list.layoutInfo.totalItemsCount - 1 } }
    LaunchedEffect(atTop, hasOlder) {
        if (!atTop || !hasOlder || messages.isEmpty()) return@LaunchedEffect
        runCatching { cloud.messages(beforeId = messages.first().id) }.onSuccess {
            if (it.size < 60) hasOlder = false
            addAll(it)
        }
    }

    fun send(body: String) {
        val t = body.trim()
        if (t.isEmpty() || sending) return
        sending = true
        scope.launch {
            val sent = try {
                cloud.sendText(t).also { addAll(listOf(it)); if (body == text) text = "" }
            } catch (e: CloudException) { error = e.message; null }
            sending = false
            if (sent != null && t.contains("@豚豚")) {
                tuntunThinking = true
                try {
                    addAll(listOf(cloud.askTuntunInGroup(t.replace("@豚豚", "").trim().ifEmpty { "你好" }, sent.id)))
                } catch (e: CloudException) {
                    error = if (e.code == 503) "豚豚还没接上 AI" else e.message
                }
                tuntunThinking = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        sending = true
        scope.launch {
            try {
                val jpeg = withContext(Dispatchers.IO) { Photos.compress(context, uri) }
                addAll(listOf(cloud.sendImage(jpeg)))
            } catch (e: CloudException) {
                error = e.message
            } catch (e: Exception) {
                error = "照片发送失败"
            }
            sending = false
        }
    }

    fun sendSticker(meta: org.json.JSONObject) {
        scope.launch {
            try { addAll(listOf(cloud.sendSticker(meta))) } catch (e: CloudException) { error = e.message }
        }
    }

    /** Saves a chat photo or sticker into the person's own sticker collection. */
    fun collect(m: Message) {
        val (bucket, path) = when (m.kind) {
            Message.IMAGE -> "photos" to (m.imagePath ?: return)
            else -> m.meta.optString("bucket", "stickers") to m.meta.optString("path")
        }
        scope.launch {
            try {
                val (bytes, mime) = cloud.download(bucket, path)
                cloud.addSticker(bytes, mime)
                error = "已添加到我的表情 ⭐"
                delay(1800)
                if (error == "已添加到我的表情 ⭐") error = null
            } catch (e: CloudException) { error = e.message }
        }
    }

    fun toggleLike(m: Message) {
        val now = likes[m.id].orEmpty()
        val on = me !in now
        likes = likes + (m.id to if (on) now + me else now - me)
        scope.launch { runCatching { cloud.setLike(m.id, on) } }
    }

    val density = LocalDensity.current
    val ime = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val bottom = maxOf(contentPadding.calculateBottomPadding(), ime)
    val newestFirst = messages.asReversed()
    LaunchedEffect(ime > 0.dp) { if (ime > 0.dp) panel = false }

    Column(Modifier.fillMaxSize().padding(bottom = bottom)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (loaded && messages.isEmpty()) {
                EmptyChat(onGreet = ::send)
            } else {
                LazyColumn(
                    state = list,
                    reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (tuntunThinking) item(key = "tuntun-thinking") { TuntunThinking() }
                    itemsIndexed(newestFirst, key = { _, m -> m.id }) { i, m ->
                        val older = newestFirst.getOrNull(i + 1)
                        val showTime = older == null || Duration.between(older.createdAt, m.createdAt).toMinutes() >= 5
                        Column(Modifier.fillMaxWidth().animateItem()) {
                            if (showTime) {
                                Text(timeLabel(m), style = Type.Tiny, color = Palette.Faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                            }
                            MessageRow(
                                m, mine = m.userId == me && m.kind != Message.AI, family = family, me = me,
                                likedBy = likes[m.id].orEmpty(),
                                photo = { path -> photoRequest(context, container, path) },
                                onLike = { toggleLike(m) },
                                onOpenImage = { viewer = it },
                                onLongPress = {
                                    val collectable = m.kind == Message.IMAGE || (m.kind == Message.STICKER && m.meta.optString("src") == "img")
                                    when {
                                        collectable -> menu = m
                                        m.userId == me -> deleting = m
                                    }
                                },
                                sticker = { meta, onLong -> StickerMessage(container, meta, onLongPress = onLong) },
                            )
                        }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(visible = error != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp)) {
                Text(
                    error.orEmpty(), color = Color.White, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Ink.copy(alpha = 0.8f)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        InputBar(
            text = text,
            onText = { text = it },
            sending = sending,
            panelOpen = panel,
            onPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onSticker = { panel = !panel; if (panel) keyboard?.hide() },
            onSend = { send(text) },
            onTuntun = { if (!text.contains("@豚豚")) text = "@豚豚 " + text },
        )
        androidx.compose.animation.AnimatedVisibility(
            visible = panel && ime == 0.dp,
            enter = androidx.compose.animation.expandVertically() + fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + fadeOut(),
        ) {
            StickerPanel(container, onSend = ::sendSticker, onError = { error = it })
        }
    }

    menu?.let { m ->
        AlertDialog(
            onDismissRequest = { menu = null },
            title = { Text(if (m.kind == Message.IMAGE) "这张图片" else "这个表情") },
            text = { Text("收藏后可以在表情面板「我的」里找到。") },
            confirmButton = {
                TextButton(onClick = { menu = null; collect(m) }) { Text("收藏为表情", color = Palette.Ink) }
            },
            dismissButton = {
                if (m.userId == me) TextButton(onClick = { menu = null; deleting = m }) { Text("撤回", color = Palette.Danger) }
                else TextButton(onClick = { menu = null }) { Text("取消", color = Palette.Muted) }
            },
            containerColor = Color.White,
        )
    }

    viewer?.let { path -> PhotoViewer(photoRequest(context, container, path)) { viewer = null } }
    deleting?.let { m ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("撤回这条消息？") },
            text = { Text("家人那边也会看不到。") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch { runCatching { cloud.deleteMessage(m.id) }.onSuccess { messages.removeAll { it.id == m.id } } }
                }) { Text("撤回", color = Palette.Danger) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消", color = Palette.Ink) } },
            containerColor = Color.White,
        )
    }
}

private fun photoRequest(context: android.content.Context, container: AppContainer, path: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(container.cloud.photoUrl(path))
        .apply { container.cloud.photoHeaders().forEach { (k, v) -> addHeader(k, v) } }
        .memoryCacheKey(path)
        .diskCacheKey(path)
        .crossfade(true)
        .build()

private val timeOnly = DateTimeFormatter.ofPattern("H:mm")
private val dayTime = DateTimeFormatter.ofPattern("M月d日 H:mm")

private fun timeLabel(m: Message): String {
    val t = m.createdAt.atZone(ZoneId.systemDefault())
    val d = t.toLocalDate()
    val today = LocalDate.now()
    return when (d) {
        today -> t.format(timeOnly)
        today.minusDays(1) -> "昨天 " + t.format(timeOnly)
        else -> t.format(dayTime)
    }
}

/** My chat bubbles: a fresh leaf green that matches 豚豚's sprout. */
internal val BubbleMine = Brush.verticalGradient(listOf(Color(0xFFD9F2C9), Color(0xFFC6EAB0)))
private val BubbleTheirs = Brush.verticalGradient(listOf(Color.White, Color.White))
internal val BubbleInk = Color(0xFF1F3A19)
internal val ChatGreen = Color(0xFF5DBB63)

@Composable
private fun MessageRow(
    m: Message,
    mine: Boolean,
    family: Family,
    me: String,
    likedBy: List<String>,
    photo: (String) -> ImageRequest,
    onLike: () -> Unit,
    onOpenImage: (String) -> Unit,
    onLongPress: () -> Unit,
    sticker: @Composable (org.json.JSONObject, () -> Unit) -> Unit,
) {
    if (m.kind == Message.AI) {
        TuntunMessage(m, family, sticker)
        return
    }
    val member = family.member(m.userId)
    val name = member?.name ?: "家人"
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (!mine) {
            Avatar(name, m.userId, 34.dp, member?.color.orEmpty())
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 270.dp)) {
            if (!mine) Text(name, style = Type.Tiny, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
            val press = Modifier.pointerInput(m.id) { detectTapGestures(onLongPress = { onLongPress() }) }
            when (m.kind) {
                Message.IMAGE -> m.imagePath?.let { path ->
                    AsyncImage(
                        model = photo(path),
                        contentDescription = "照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(200.dp)
                            .heightIn(min = 140.dp, max = 260.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Palette.Track)
                            .pointerInput(path) { detectTapGestures(onTap = { onOpenImage(path) }, onLongPress = { onLongPress() }) },
                    )
                }
                Message.CHECKIN -> CheckinCard(m, likedBy, me, family, press, onLike)
                Message.STICKER -> sticker(m.meta, onLongPress)
                else -> {
                    // Soft rounded bubbles: mine in 豚豚's leaf green, family in white.
                    val shape = RoundedCornerShape(
                        topStart = if (mine) 18.dp else 5.dp, topEnd = if (mine) 5.dp else 18.dp,
                        bottomStart = 18.dp, bottomEnd = 18.dp,
                    )
                    Text(
                        m.body,
                        color = if (mine) BubbleInk else Palette.Ink,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        modifier = press
                            .shadow(if (mine) 0.dp else 1.dp, shape, ambientColor = Color(0x14000000), spotColor = Color(0x14000000))
                            .clip(shape)
                            .background(if (mine) BubbleMine else BubbleTheirs)
                            .padding(horizontal = 13.dp, vertical = 9.dp),
                    )
                }
            }
        }
        if (mine) Spacer(Modifier.width(2.dp))
    }
}

@Composable
private fun CheckinCard(m: Message, likedBy: List<String>, me: String, family: Family, press: Modifier, onLike: () -> Unit) {
    val cat = runCatching { Category.valueOf(m.meta.optString("color")) }.getOrDefault(Category.Gut)
    val name = m.meta.optString("name", "打卡")
    val count = m.meta.optInt("count", 1)
    val target = m.meta.optInt("target", 1)
    val liked = me in likedBy
    val pop by animateFloatAsState(if (liked) 1f else 0f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium), label = "like")

    Column(
        press
            .width(250.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(cat.tint, Color.White)))
                .padding(14.dp),
        ) {
            IconTile(IconPaths.byKey(m.meta.optString("icon")), cat.color, Color.White, size = 40.dp, iconSize = 21.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("完成了「$name」", style = Type.Label.copy(fontSize = 15.sp))
                Text(if (target > 1) "今天第 $count 次 · 已完成" else "已打卡", style = Type.Tiny.copy(color = cat.ink))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(26.dp).clip(CircleShape).background(cat.color),
            ) { SvgIcon(IconPaths.CHECK, Color.White, size = 15.dp, stroke = 2.8f) }
        }
        if (m.body.isNotBlank()) {
            Text(m.body, style = Type.Body.copy(fontSize = 14.sp, lineHeight = 20.sp), modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .pressable(pressedScale = 0.85f, onClick = onLike)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (liked) Category.Mood.tint else Palette.Field)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Box(Modifier.graphicsLayer { val s = 1f + 0.35f * pop * (1f - pop) * 4f; scaleX = s; scaleY = s }) {
                    SvgIcon(HEART, if (liked) Category.Mood.color else Palette.Muted, size = 16.dp, stroke = if (liked) 2.6f else 2f)
                }
                Spacer(Modifier.width(4.dp))
                Text(if (likedBy.isEmpty()) "赞" else likedBy.size.toString(), fontSize = 13.sp, color = if (liked) Category.Mood.ink else Palette.Muted)
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f).height(22.dp)) {
                likedBy.take(6).forEachIndexed { i, id ->
                    val mem = family.member(id)
                    Box(Modifier.offset(x = 16.dp * i)) { Avatar(mem?.name ?: "家", id, 22.dp, mem?.color.orEmpty(), ring = true) }
                }
            }
        }
    }
}

@Composable
private fun EmptyChat(onGreet: (String) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize().padding(24.dp),
    ) {
        com.familyhealth.app.ui.components.Tuntun(com.familyhealth.app.ui.components.Pose.Hello, 130.dp)
        Spacer(Modifier.height(6.dp))
        Text("群里还很安静", style = Type.Section)
        Spacer(Modifier.height(4.dp))
        Text("打个招呼吧，打卡完成后也会自动发到这里", style = Type.Small, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        listOf("大家早上好呀 ☀️", "今天也要好好吃饭哦", "记得多喝水 💧").forEach { g ->
            Text(
                g, fontSize = 14.sp, color = Palette.Ink,
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .pressable(pressedScale = 0.94f) { onGreet(g) }
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun InputBar(
    text: String, onText: (String) -> Unit, sending: Boolean, panelOpen: Boolean,
    onPhoto: () -> Unit, onSticker: () -> Unit, onSend: () -> Unit, onTuntun: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(44.dp).pressable(pressedScale = 0.88f, onClick = onPhoto).clip(CircleShape).background(Palette.Field),
        ) { SvgIcon(IconPaths.CAMERA, Palette.Ink, size = 21.dp) }
        Spacer(Modifier.width(6.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(44.dp).pressable(pressedScale = 0.88f, onClick = onSticker).clip(CircleShape)
                .background(if (panelOpen) ChatGreen else Palette.Field),
        ) { SvgIcon(IconPaths.MOOD, if (panelOpen) Color.White else Palette.Ink, size = 22.dp) }
        Spacer(Modifier.width(8.dp))
        InputBox(
            text, onText, if (sending) "发送中…" else "说点什么，@豚豚 可以问它",
            modifier = Modifier.weight(1f), singleLine = false, minHeight = 44.dp, maxLength = 500,
            leading = {
                com.familyhealth.app.ui.components.TuntunAvatar(28.dp, onTap = onTuntun)
            },
        )
        Spacer(Modifier.width(8.dp))
        val ready = text.isNotBlank() && !sending
        AnimatedVisibility(ready, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).pressable(pressedScale = 0.86f, onClick = onSend).clip(CircleShape).background(ChatGreen),
            ) { SvgIcon(SEND, Color.White, size = 19.dp, stroke = 2.2f) }
        }
    }
}

@Composable
private fun PhotoViewer(request: ImageRequest, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures(onTap = { onClose() }) },
        ) {
            AsyncImage(model = request, contentDescription = "照片", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

/** 豚豚's answer in the family chat: its own avatar and name, a white bubble with a green edge, maybe a sticker. */
@Composable
private fun TuntunMessage(m: Message, family: Family, sticker: @Composable (org.json.JSONObject, () -> Unit) -> Unit) {
    val asker = family.member(m.userId)?.name
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        com.familyhealth.app.ui.components.TuntunAvatar(34.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.widthIn(max = 270.dp)) {
            Text(if (asker != null) "豚豚 · 回复$asker" else "豚豚", style = Type.Tiny, color = BubbleInk, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
            val shape = RoundedCornerShape(topStart = 5.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
            if (m.body.isNotBlank()) Text(
                m.body, color = Palette.Ink, fontSize = 15.sp, lineHeight = 21.sp,
                modifier = Modifier
                    .clip(shape)
                    .background(Color(0xFFF4FBEF))
                    .border(1.dp, Color(0xFFCDEBB8), shape)
                    .padding(horizontal = 13.dp, vertical = 9.dp),
            )
            m.meta.optString("sticker").takeIf { it.isNotEmpty() }?.let { id ->
                Spacer(Modifier.height(6.dp))
                sticker(builtinMeta(id)) {}
            }
        }
    }
}

@Composable
private fun TuntunThinking() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        com.familyhealth.app.ui.components.TuntunAvatar(34.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            "豚豚在翻看大家的记录…", style = Type.Small, color = BubbleInk,
            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFFF4FBEF)).padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

private const val SEND = "M4 12l16 -8l-6 16l-3 -7zM11 13l9 -9"

/** Sample conversation used only by the debug screenshot run, to review chat styling without an account. */
@Composable
internal fun ChatPreview(container: AppContainer) {
    val me = "me"
    val family = Family(
        "demo", "我们家", "",
        listOf(com.familyhealth.app.cloud.Member(me, "我", "owner", ""), com.familyhealth.app.cloud.Member("mom", "妈妈", "member", ""), com.familyhealth.app.cloud.Member("dad", "爸爸", "member", "")),
    )
    val now = Instant.now()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun msg(id: Long, who: String, kind: String, body: String = "", meta: org.json.JSONObject = org.json.JSONObject()) =
        Message(id, who, kind, body, null, meta, now.minusSeconds(600 - id * 30))
    val msgs = listOf(
        msg(1, "mom", Message.TEXT, "早上好呀，今天降温了，出门多穿点"),
        msg(2, "mom", Message.STICKER, meta = builtinMeta("morning")),
        msg(3, me, Message.TEXT, "收到～我已经喝了两杯水了"),
        msg(4, me, Message.STICKER, meta = builtinMeta("water")),
        msg(5, "dad", Message.TEXT, "中午记得按时吃饭，别又忙忘了"),
        msg(6, me, Message.TEXT, "好的好的，晚上回家吃饭"),
        msg(7, "dad", Message.STICKER, meta = builtinMeta("great")),
        msg(8, "mom", Message.TEXT, "@豚豚 这周谁喝水最少呀"),
        msg(9, "mom", Message.AI, "这周爸爸喝水最少哦，平均每天才 900 ml，比目标少了一半 💧 妈妈你每天都喝够了，真棒！爸爸记得在桌上放个水杯呀～", org.json.JSONObject().put("bot", "tuntun").put("sticker", "water")),
    )
    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        LazyColumn(
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
            contentPadding = PaddingValues(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(msgs.asReversed(), key = { it.id }) { m ->
                MessageRow(
                    m, mine = m.userId == me, family = family, me = me, likedBy = emptyList(),
                    photo = { ImageRequest.Builder(ctx).data(it).build() },
                    onLike = {}, onOpenImage = {}, onLongPress = {},
                    sticker = { meta, _ -> StickerMessage(container, meta) },
                )
            }
        }
    }
}
