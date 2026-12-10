package com.familyhealth.app.ui.family

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.ui.text.withStyle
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
import androidx.compose.runtime.DisposableEffect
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

/**
 * The family chat, close to WeChat: text, photos, voice, files, stickers and check-in cards;
 * reply with a quote, recall within 2 minutes, search, and @豚豚. Realtime pushes refresh it at
 * once, with a slow poll as a safety net.
 */
@Composable
fun ChatPane(
    container: AppContainer, family: Family, contentPadding: PaddingValues,
    jumpTo: Long? = null, onJumped: () -> Unit = {},
) {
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
    /** The green 「@豚豚」 tag in the input: only this asks 豚豚, never plain text like "@豚豚辉". */
    var askTuntun by rememberSaveable { mutableStateOf(false) }
    /** Waiting for 豚豚 to answer an @豚豚 question. */
    var tuntunThinking by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<String?>(null) }
    var hasOlder by remember { mutableStateOf(true) }
    /** The drawer under the input: null, "sticker" or "more". */
    var panel by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<Message?>(null) }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var voiceMode by rememberSaveable { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var recSeconds by remember { mutableStateOf(0) }
    var recCancel by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf<Long?>(null) }
    var flash by remember { mutableStateOf<Long?>(null) }
    /** Text of my own recalled messages, so "重新编辑" can put it back. */
    val recalledText = remember { androidx.compose.runtime.mutableStateMapOf<Long, String>() }
    val recorder = remember { VoiceRecorder(context.applicationContext) }
    val poke = remember { kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED) }
    var live by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    var markedRead by remember { mutableStateOf(0L) }

    fun addAll(new: List<Message>) {
        val byId = new.associateBy { it.id }
        // Replace messages we already have (a recall changes them), then add the new ones.
        for (i in messages.indices) byId[messages[i].id]?.let { if (it != messages[i]) messages[i] = it }
        val known = messages.map { it.id }.toHashSet()
        messages.addAll(new.filter { it.id !in known })
        messages.sortBy { it.id }
    }

    fun markRecalled(ids: Map<Long, Instant>) {
        for (i in messages.indices) {
            val m = messages[i]
            val at = ids[m.id] ?: continue
            if (!m.recalled) messages[i] = m.copy(recalledAt = at, body = "", meta = org.json.JSONObject(), imagePath = null)
        }
    }

    // Realtime pushes wake the loop below at once; polling stays as a slow safety net.
    LaunchedEffect(family.id) {
        cloud.chatChanges(family.id).collect { live = true; poke.trySend(Unit) }
    }
    // Back in the app with the chat showing: mark what arrived meanwhile as read.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.currentStateFlow.collect { if (it.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) poke.trySend(Unit) }
    }

    LaunchedEffect(family.id) {
        while (true) {
            try {
                val last = messages.lastOrNull()?.id
                val new = if (last == null) cloud.messages() else cloud.messages(afterId = last)
                if (last == null && new.size < 60) hasOlder = false
                addAll(new)
                messages.firstOrNull()?.let { markRecalled(cloud.recalledSince(it.id)) }
                likes = cloud.likes(messages.takeLast(80).map { it.id })
                val newest = messages.lastOrNull()?.id ?: 0L
                // Left on screen while the app is in the background, the chat must not mark messages read.
                if (newest > markedRead && ChatWatch.foreground) {
                    cloud.markRead(newest); markedRead = newest
                    ChatWatch.seen(newest)
                }
                error = null
            } catch (e: CloudException) {
                error = e.message
            }
            loaded = true
            kotlinx.coroutines.withTimeoutOrNull(if (live) 30_000L else 5_000L) { poke.receive() }
        }
    }
    DisposableEffect(Unit) { ChatWatch.open = true; onDispose { ChatWatch.open = false; VoicePlayer.stop() } }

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

    /** Scrolls to a message, loading older pages if needed, and makes it glow for a moment. */
    fun jump(id: Long) {
        scope.launch {
            var pages = 0
            while (messages.none { it.id == id } && hasOlder && pages < 15 && messages.isNotEmpty()) {
                val older = runCatching { cloud.messages(beforeId = messages.first().id) }.getOrNull() ?: break
                if (older.size < 60) hasOlder = false
                addAll(older); pages++
            }
            val idx = messages.asReversed().indexOfFirst { it.id == id }
            if (idx < 0) { error = "这条消息太早了，找不到了"; return@launch }
            list.animateScrollToItem(idx + if (tuntunThinking) 1 else 0)
            flash = id
            delay(1600)
            if (flash == id) flash = null
        }
    }
    LaunchedEffect(jumpTo, loaded) { if (jumpTo != null && loaded) { jump(jumpTo); onJumped() } }

    fun send(body: String) {
        val t = body.trim()
        if (t.isEmpty() || sending) return
        sending = true
        val quote = replyTo
        // Only the tag asks 豚豚, and only for what is typed now (not a greeting tapped on the empty chat).
        val ask = askTuntun && body == text
        scope.launch {
            val sent = try {
                cloud.sendText(if (ask) "$TUNTUN_TAG $t" else t, quote?.id).also {
                    addAll(listOf(it)); if (body == text) text = ""; replyTo = null
                    if (ask) askTuntun = false
                }
            } catch (e: CloudException) { error = e.message; null }
            sending = false
            if (sent != null && ask) {
                tuntunThinking = true
                try {
                    addAll(listOf(cloud.askTuntunInGroup(t, sent.id)))
                } catch (e: CloudException) {
                    error = if (e.code == 503) "豚豚还没接上 AI" else e.message
                }
                tuntunThinking = false
            }
        }
    }

    /** Runs an upload with the "sending" state and friendly errors. */
    fun upload(failure: String, block: suspend () -> Message) {
        sending = true
        scope.launch {
            try { addAll(listOf(block())); replyTo = null }
            catch (e: CloudException) { error = e.message }
            catch (e: Exception) { error = failure }
            sending = false
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val quote = replyTo?.id
        upload("照片发送失败") {
            val jpeg = withContext(Dispatchers.IO) { Photos.compress(context, uri) }
            cloud.sendImage(jpeg, replyTo = quote)
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val quote = replyTo?.id
        upload("文件发送失败") {
            val (bytes, name, mime) = withContext(Dispatchers.IO) { readPicked(context, uri) }
            cloud.sendFile(bytes, name, mime, quote)
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) error = "需要麦克风权限才能发语音"
    }

    fun startRecording(): Boolean {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
            return false
        }
        VoicePlayer.stop()
        if (!recorder.start()) { error = "麦克风被占用了，稍后再试"; return false }
        recording = true; recCancel = false; recSeconds = 0
        return true
    }
    LaunchedEffect(recording) {
        while (recording) {
            delay(250)
            recSeconds = recorder.seconds()
            if (recSeconds >= 60) { recording = false; finishRecording(recorder, false, replyTo?.id, ::upload, cloud) { error = it } }
        }
    }

    fun sendSticker(meta: org.json.JSONObject) {
        val quote = replyTo?.id
        scope.launch {
            try { addAll(listOf(cloud.sendSticker(meta, quote))); replyTo = null } catch (e: CloudException) { error = e.message }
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

    fun recall(m: Message) {
        scope.launch {
            try {
                cloud.recall(m.id)
                if (m.kind == Message.TEXT) recalledText[m.id] = m.body
                markRecalled(mapOf(m.id to Instant.now()))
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
    val byId = remember(messages.size, messages.lastOrNull()) { messages.associateBy { it.id } }
    LaunchedEffect(ime > 0.dp) { if (ime > 0.dp) panel = null }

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
                        val glow by androidx.compose.animation.animateColorAsState(if (flash == m.id) Color(0x33F5A300) else Color.Transparent, label = "flash")
                        Column(Modifier.fillMaxWidth().animateItem().clip(RoundedCornerShape(12.dp)).background(glow)) {
                            if (showTime) {
                                Text(timeLabel(m), style = Type.Tiny, color = Palette.Faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                            }
                            if (m.recalled) {
                                RecalledLine(
                                    who = if (m.userId == me && m.kind != Message.AI) "你" else if (m.kind == Message.AI) "豚豚" else family.member(m.userId)?.name ?: "家人",
                                    onEdit = recalledText[m.id]?.let { t -> { text = t; recalledText.remove(m.id) } },
                                )
                            } else MessageRow(
                                m, mine = m.userId == me && m.kind != Message.AI, family = family, me = me,
                                likedBy = likes[m.id].orEmpty(),
                                photo = { path -> photoRequest(context, container, path) },
                                onLike = { toggleLike(m) },
                                onOpenImage = { viewer = it },
                                onLongPress = { menu = m },
                                sticker = { meta, onLong -> StickerMessage(container, meta, onLongPress = onLong) },
                                quoted = m.replyTo?.let { byId[it] },
                                onQuote = { m.replyTo?.let(::jump) },
                                onPlay = { scope.launch { try { VoicePlayer.toggle(container, context, m) } catch (e: CloudException) { error = e.message } } },
                                onOpenFile = {
                                    if (opening == null) scope.launch {
                                        opening = m.id
                                        try { openChatFile(container, context, m) } catch (e: CloudException) { error = e.message }
                                        opening = null
                                    }
                                },
                                opening = opening == m.id,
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
            if (recording) Box(Modifier.align(Alignment.Center)) { RecordingOverlay(recSeconds, recCancel) }
        }
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        replyTo?.let { r -> ReplyStrip(r, family, me) { replyTo = null } }
        // Typing "@" (or "@豚豚") offers the tag right above the input, like picking someone in WeChat.
        val mentionHint = !askTuntun && !voiceMode && mentionStart(text) != null
        androidx.compose.animation.AnimatedVisibility(
            visible = mentionHint,
            enter = androidx.compose.animation.expandVertically() + fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + fadeOut(),
        ) {
            MentionHint { text = text.substring(0, mentionStart(text) ?: text.length); askTuntun = true }
        }
        InputBar(
            text = text,
            onText = { v ->
                // "@豚豚" followed by a space or punctuation turns into the tag; "@豚豚辉" stays plain text.
                val m = TYPED_TAG.find(v)
                if (!askTuntun && m != null) { text = v.removeRange(m.range).trimStart(); askTuntun = true } else text = v
            },
            askTuntun = askTuntun,
            onClearTuntun = { askTuntun = false },
            sending = sending,
            panel = panel,
            voiceMode = voiceMode,
            onVoiceMode = { voiceMode = !voiceMode; if (voiceMode) { keyboard?.hide(); panel = null } },
            onHoldStart = ::startRecording,
            onHoldEnd = { cancel ->
                if (recording) {
                    recording = false
                    finishRecording(recorder, cancel, replyTo?.id, ::upload, cloud) { error = it }
                }
            },
            onCancelHint = { recCancel = it },
            onSticker = { panel = if (panel == "sticker") null else "sticker"; if (panel != null) keyboard?.hide() },
            onMore = { panel = if (panel == "more") null else "more"; if (panel != null) keyboard?.hide() },
            onSend = { send(text) },
            onTuntun = { askTuntun = !askTuntun },
        )
        androidx.compose.animation.AnimatedVisibility(
            visible = panel != null && ime == 0.dp,
            enter = androidx.compose.animation.expandVertically() + fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + fadeOut(),
        ) {
            if (panel == "more") MorePanel(
                onPhoto = { panel = null; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onFile = { panel = null; filePicker.launch(arrayOf("*/*")) },
                onTuntun = { panel = null; voiceMode = false; askTuntun = true },
            )
            else StickerPanel(container, onSend = ::sendSticker, onError = { error = it })
        }
    }

    menu?.let { m ->
        val mine = m.userId == me && m.kind != Message.AI
        val canRecall = mine && Duration.between(m.createdAt, Instant.now()).toSeconds() < 120
        val collectable = m.kind == Message.IMAGE || (m.kind == Message.STICKER && m.meta.optString("src") == "img")
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        val actions = buildList {
            add(MenuAction("回复", REPLY) { replyTo = m; voiceMode = false })
            if (m.kind == Message.TEXT || m.kind == Message.AI) add(MenuAction("复制", COPY) {
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(m.body)); error = "已复制"
                scope.launch { delay(1200); if (error == "已复制") error = null }
            })
            if (collectable) add(MenuAction("收藏", STAR_ICON) { collect(m) })
            if (canRecall) add(MenuAction("撤回", UNDO, danger = true) { recall(m) })
        }
        MessageMenu(m, actions) { menu = null }
    }

    viewer?.let { path -> ZoomPhotoViewer(container, photoRequest(context, container, path), path) { viewer = null } }
}

/** Stops a recording and sends it, unless it was cancelled or too short. */
private fun finishRecording(
    recorder: VoiceRecorder, cancel: Boolean, replyTo: Long?,
    upload: (String, suspend () -> Message) -> Unit, cloud: com.familyhealth.app.cloud.Cloud, onError: (String) -> Unit,
) {
    if (cancel) { recorder.cancel(); return }
    val (file, sec) = recorder.stop() ?: run { onError("没录上，再试一次"); return }
    if (sec < 1 || file.length() < 1500) { file.delete(); onError("说话时间太短"); return }
    upload("语音发送失败") {
        val bytes = withContext(Dispatchers.IO) { file.readBytes().also { file.delete() } }
        cloud.sendVoice(bytes, sec, replyTo)
    }
}

/** "妈妈撤回了一条消息", with 重新编辑 for my own text. */
@Composable
private fun RecalledLine(who: String, onEdit: (() -> Unit)?) {
    Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text("${who}撤回了一条消息", style = Type.Tiny, color = Palette.Faint)
        if (onEdit != null) Text(" 重新编辑", style = Type.Tiny, color = Color(0xFF2E8B3A), modifier = Modifier.pressable(onClick = onEdit))
    }
}

/** The "+" drawer: photo, file, and asking 豚豚. */
@Composable
private fun MorePanel(onPhoto: () -> Unit, onFile: () -> Unit, onTuntun: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        @Composable
        fun tile(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressable(pressedScale = 0.9f, onClick = onClick)) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(Palette.Field)) { icon() }
                Spacer(Modifier.height(6.dp))
                Text(label, style = Type.Tiny.copy(color = Palette.Ink))
            }
        }
        tile("照片", onPhoto) { SvgIcon(PHOTO, Palette.Ink, size = 26.dp) }
        tile("文件", onFile) { SvgIcon(FILE, Palette.Ink, size = 26.dp) }
        tile("问豚豚", onTuntun) { com.familyhealth.app.ui.components.TuntunAvatar(40.dp) }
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
    quoted: Message? = null,
    onQuote: () -> Unit = {},
    onPlay: () -> Unit = {},
    onOpenFile: () -> Unit = {},
    opening: Boolean = false,
) {
    if (m.kind == Message.AI) {
        TuntunMessage(m, family, sticker, onLongPress)
        if (m.replyTo != null) Box(Modifier.padding(start = 42.dp)) { QuoteBox(quoted, family, me, onQuote) }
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
                Message.VOICE -> VoiceBubble(m, mine, onPlay, press)
                Message.FILE -> FileBubble(m, press, onOpenFile, opening)
                else -> {
                    // Soft rounded bubbles: mine in 豚豚's leaf green, family in white.
                    val shape = RoundedCornerShape(
                        topStart = if (mine) 18.dp else 5.dp, topEnd = if (mine) 5.dp else 18.dp,
                        bottomStart = 18.dp, bottomEnd = 18.dp,
                    )
                    Text(
                        withTuntunTag(m.body),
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
            if (m.replyTo != null) QuoteBox(quoted, family, me, onQuote)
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
    text: String, onText: (String) -> Unit, sending: Boolean, panel: String?,
    voiceMode: Boolean, onVoiceMode: () -> Unit,
    onHoldStart: () -> Boolean, onHoldEnd: (Boolean) -> Unit, onCancelHint: (Boolean) -> Unit,
    onSticker: () -> Unit, onMore: () -> Unit, onSend: () -> Unit, onTuntun: () -> Unit,
    askTuntun: Boolean = false, onClearTuntun: () -> Unit = {},
) {
    @Composable
    fun round(icon: String, on: Boolean, onClick: () -> Unit, size: Int = 21) = Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(44.dp).pressable(pressedScale = 0.88f, onClick = onClick).clip(CircleShape)
            .background(if (on) ChatGreen else Palette.Field),
    ) { SvgIcon(icon, if (on) Color.White else Palette.Ink, size = size.dp) }

    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        round(if (voiceMode) KEYBOARD else MIC, false, onVoiceMode)
        Spacer(Modifier.width(6.dp))
        if (voiceMode) {
            HoldToTalk(onHoldStart, onHoldEnd, onCancelHint, Modifier.weight(1f))
        } else {
            InputBox(
                text, onText,
                when { sending -> "发送中…"; askTuntun -> "想问豚豚什么？"; else -> "说点什么，点豚豚可以问它" },
                modifier = Modifier.weight(1f), singleLine = false, minHeight = 44.dp, maxLength = 500,
                leading = {
                    androidx.compose.animation.AnimatedContent(
                        askTuntun, label = "tuntunTag",
                        transitionSpec = { (fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.7f)) togetherWith fadeOut() },
                    ) { on ->
                        if (on) TuntunTag(onClearTuntun)
                        else com.familyhealth.app.ui.components.TuntunAvatar(28.dp, onTap = onTuntun)
                    }
                },
            )
        }
        Spacer(Modifier.width(6.dp))
        round(IconPaths.MOOD, panel == "sticker", onSticker, 22)
        Spacer(Modifier.width(6.dp))
        val ready = text.isNotBlank() && !sending && !voiceMode
        androidx.compose.animation.Crossfade(ready, label = "sendOrMore") { r ->
            if (r) Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).pressable(pressedScale = 0.86f, onClick = onSend).clip(CircleShape).background(ChatGreen),
            ) { SvgIcon(SEND, Color.White, size = 19.dp, stroke = 2.2f) }
            else round(IconPaths.PLUS, panel == "more", onMore, 22)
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
private fun TuntunMessage(m: Message, family: Family, sticker: @Composable (org.json.JSONObject, () -> Unit) -> Unit, onLongPress: () -> Unit = {}) {
    val asker = family.member(m.userId)?.name
    val summary = remember(m.id, m.meta) { DailySummary.from(m.meta) }
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        com.familyhealth.app.ui.components.TuntunAvatar(34.dp)
        Spacer(Modifier.width(8.dp))
        if (summary != null) {
            Column(Modifier.widthIn(max = 300.dp)) {
                Text("豚豚 · 每日小结", style = Type.Tiny, color = BubbleInk, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
                DailySummaryCard(summary, m.body, family, onLongPress)
            }
            return@Row
        }
        Column(Modifier.widthIn(max = 270.dp)) {
            // No quoted question means it came from 「让豚豚提醒…」 in 群空间, not from an @豚豚 in the chat.
            val label = when {
                asker == null -> "豚豚"
                m.replyTo == null -> "豚豚 · ${asker}请它来提醒"
                else -> "豚豚 · 回复$asker"
            }
            Text(label, style = Type.Tiny, color = BubbleInk, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
            val shape = RoundedCornerShape(topStart = 5.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
            if (m.body.isNotBlank()) Text(
                m.body, color = Palette.Ink, fontSize = 15.sp, lineHeight = 21.sp,
                modifier = Modifier
                    .pointerInput(m.id) { detectTapGestures(onLongPress = { onLongPress() }) }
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

private const val TUNTUN_TAG = "@豚豚"
/** "@豚豚" typed by hand and closed with a space or punctuation, so "@豚豚辉" never matches. */
private val TYPED_TAG = Regex("@豚豚(?=[\\s，。,.!?！？、：:；;])")

/** Where a trailing "@", "@豚" or "@豚豚" starts, if the text ends with one. */
private fun mentionStart(text: String): Int? =
    listOf("@豚豚", "@豚", "@").firstOrNull { text.endsWith(it) }?.let { text.length - it.length }

/** A message that asks 豚豚 starts with "@豚豚 "; show that part as a green tag. */
private fun withTuntunTag(body: String): androidx.compose.ui.text.AnnotatedString =
    if (body.startsWith("$TUNTUN_TAG ")) androidx.compose.ui.text.buildAnnotatedString {
        withStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFF2E8B3A), fontWeight = FontWeight.SemiBold)) { append(TUNTUN_TAG) }
        append(body.substring(TUNTUN_TAG.length))
    } else androidx.compose.ui.text.AnnotatedString(body)

/** The green capsule shown in the input while the message will ask 豚豚; × takes it off. */
@Composable
private fun TuntunTag(onClear: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(ChatGreen)
            .pressable(pressedScale = 0.9f, onClick = onClear)
            .padding(start = 3.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
    ) {
        com.familyhealth.app.ui.components.TuntunAvatar(22.dp)
        Spacer(Modifier.width(4.dp))
        Text("@豚豚", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(4.dp))
        Text("×", color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
    }
}

/** Offered above the input after typing "@": one tap turns it into the tag. */
@Composable
private fun MentionHint(onPick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp)).background(Color(0xFFF4FBEF))
            .border(1.dp, Color(0xFFCDEBB8), RoundedCornerShape(14.dp))
            .pressable(pressedScale = 0.97f, onClick = onPick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        com.familyhealth.app.ui.components.TuntunAvatar(30.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("@豚豚", style = Type.Label.copy(fontSize = 15.sp, color = Color(0xFF2E8B3A)))
            Text("点这里召唤豚豚助手，它会看大家分享的记录来回答", style = Type.Tiny)
        }
    }
}

/** Sample conversation used only by the debug screenshot run, to review chat styling without an account. */
@Composable
internal fun ChatPreview(container: AppContainer, mention: Int = 0) {
    val me = "me"
    val family = Family(
        "demo", "我们家", "",
        listOf(com.familyhealth.app.cloud.Member(me, "我", "owner", ""), com.familyhealth.app.cloud.Member("mom", "妈妈", "member", ""), com.familyhealth.app.cloud.Member("dad", "爸爸", "member", "")),
    )
    val now = Instant.now()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun msg(id: Long, who: String, kind: String, body: String = "", meta: org.json.JSONObject = org.json.JSONObject(), reply: Long? = null, recalled: Boolean = false) =
        Message(id, who, kind, body, null, meta, now.minusSeconds(600 - id * 30), reply, if (recalled) now else null)
    val msgs = listOf(
        msg(1, "mom", Message.TEXT, "早上好呀，今天降温了，出门多穿点"),
        msg(2, "mom", Message.STICKER, meta = AssetPacks.meta("family", "d08_morning")),
        msg(3, me, Message.TEXT, "收到～我已经喝了两杯水了"),
        msg(4, me, Message.STICKER, meta = AssetPacks.meta("health", "b04_water")),
        msg(5, "dad", Message.FILE, "体检报告.pdf", org.json.JSONObject().put("name", "爸爸体检报告 2026.pdf").put("size", 1_830_000).put("mime", "application/pdf")),
        msg(6, me, Message.TEXT, "我看了，血压比去年好多了 👍", reply = 5),
        msg(7, "dad", Message.TEXT, "", recalled = true),
        msg(8, "dad", Message.VOICE, "[语音]", org.json.JSONObject().put("sec", 9)),
        msg(9, "mom", Message.TEXT, "@豚豚 这周谁喝水最少呀"),
        msg(10, "mom", Message.AI, "这周爸爸喝水最少哦，平均每天才 900 ml，比目标少了一半 💧 妈妈你每天都喝够了，真棒！爸爸记得在桌上放个水杯呀～", org.json.JSONObject().put("bot", "tuntun").put("sticker", "water"), reply = 9),
        msg(11, "me", Message.AI, "妈妈今天太棒啦！康复训练两次都做完了，三餐也按时吃，再多喝两杯水就满分了 💪 我今天有点忙，午饭好像漏掉了，明天记得按时吃饭哦。爸爸今天也辛苦啦～大家早点休息，晚安 🌙", org.json.JSONObject().put("bot", "tuntun").put("summary", demoSummary())),
        // Sent from 「让豚豚提醒…」 in 群空间: no quoted question.
        msg(12, "dad", Message.AI, "妈妈～豚豚数了一下，今天还差喝水和康复训练哦。不着急，一件件来，豚豚陪着你 🌱", org.json.JSONObject().put("bot", "tuntun")),
    )
    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        LazyColumn(
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
            contentPadding = PaddingValues(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(msgs.asReversed(), key = { it.id }) { m ->
                if (m.recalled) RecalledLine("爸爸", null)
                else MessageRow(
                    m, mine = m.userId == me, family = family, me = me, likedBy = emptyList(),
                    photo = { ImageRequest.Builder(ctx).data(it).build() },
                    onLike = {}, onOpenImage = {}, onLongPress = {},
                    sticker = { meta, _ -> StickerMessage(container, meta) },
                    quoted = m.replyTo?.let { r -> msgs.firstOrNull { it.id == r } },
                )
            }
        }
        // mention: 0 = plain, 1 = just typed "@" (hint shows), 2 = the 「@豚豚」 tag is on.
        if (mention == 0) ReplyStrip(msgs[7], family, me) {}
        if (mention == 1) MentionHint {}
        InputBar(
            text = when (mention) { 1 -> "@"; 2 -> "今天谁还没喝够水"; else -> "" },
            onText = {}, sending = false, panel = null, voiceMode = false, onVoiceMode = {},
            onHoldStart = { false }, onHoldEnd = {}, onCancelHint = {},
            onSticker = {}, onMore = {}, onSend = {}, onTuntun = {},
            askTuntun = mention == 2,
        )
    }
}

