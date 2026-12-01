package com.familyhealth.app.ui.family

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.Family
import com.familyhealth.app.cloud.Message
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/* ---------------- voice ---------------- */

/** Records one voice message to an AAC file in the cache. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var started = 0L

    fun start(): Boolean = runCatching {
        val f = File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioChannels(1)
        r.setAudioSamplingRate(16_000)
        r.setAudioEncodingBitRate(32_000)
        r.setOutputFile(f.absolutePath)
        r.prepare()
        r.start()
        recorder = r; file = f; started = System.currentTimeMillis()
        true
    }.getOrElse { cancel(); false }

    /** Seconds recorded so far. */
    fun seconds(): Int = if (recorder == null) 0 else ((System.currentTimeMillis() - started) / 1000).toInt()

    /** Stops and returns the clip and its length in seconds, or null when it failed. */
    fun stop(): Pair<File, Int>? {
        val r = recorder ?: return null
        val ms = System.currentTimeMillis() - started
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        val f = file ?: return null
        if (!ok) { f.delete(); return null }
        return f to ((ms + 500) / 1000).toInt().coerceAtLeast(1)
    }

    fun cancel() {
        recorder?.let { runCatching { it.stop() }; it.release() }
        recorder = null
        file?.delete()
    }
}

/** Plays one voice message at a time; [playing] is the id of the one playing. */
object VoicePlayer {
    var playing by mutableStateOf<Long?>(null)
        private set
    private var player: MediaPlayer? = null

    suspend fun toggle(container: AppContainer, context: Context, m: Message) {
        if (playing == m.id) { stop(); return }
        stop()
        val path = m.meta.optString("path")
        val f = File(context.cacheDir, "chat-voice/${path.substringAfterLast('/')}")
        if (!f.exists()) {
            val (bytes, _) = container.cloud.download("chat-media", path)
            withContext(Dispatchers.IO) { f.parentFile?.mkdirs(); f.writeBytes(bytes) }
        }
        val p = MediaPlayer()
        runCatching {
            p.setDataSource(f.absolutePath)
            p.setOnCompletionListener { stop() }
            p.prepare()
            p.start()
            player = p
            playing = m.id
        }.onFailure { p.release(); throw CloudException("这条语音放不出来") }
    }

    fun stop() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        playing = null
    }
}

/** "按住 说话": hold to record, slide up to cancel, let go to send. */
@Composable
internal fun HoldToTalk(onStart: () -> Boolean, onFinish: (cancel: Boolean) -> Unit, onCancelHint: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    var held by remember { mutableStateOf(false) }
    val cancelDistance = with(LocalDensity.current) { 90.dp.toPx() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (held) Palette.Off else Palette.Field)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!onStart()) return@awaitEachGesture
                    held = true
                    var cancel = false
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        val up = down.position.y - c.position.y > cancelDistance
                        if (up != cancel) { cancel = up; onCancelHint(up) }
                        c.consume()
                        if (!c.pressed) break
                    }
                    held = false
                    onFinish(cancel)
                }
            },
    ) {
        Text(if (held) "松开 发送" else "按住 说话", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    }
}

/** The floating card shown while recording. */
@Composable
internal fun RecordingOverlay(seconds: Int, cancel: Boolean) {
    val t = rememberInfiniteTransition(label = "rec")
    val pulse by t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(600, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "pulse")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (cancel) Palette.Danger.copy(alpha = 0.92f) else Color(0xE6222222))
            .padding(horizontal = 28.dp, vertical = 20.dp),
    ) {
        if (cancel) SvgIcon(IconPaths.BACK, Color.White, size = 34.dp)
        else Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(5) { i ->
                Box(Modifier.width(5.dp).height((10 + 18 * (if (i % 2 == 0) pulse else 1.4f - pulse)).dp).clip(RoundedCornerShape(3.dp)).background(Color.White))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("${seconds}″", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(if (cancel) "松开手指，取消发送" else "手指上滑，取消发送", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
    }
}

/** A voice message: wider for longer clips, with moving bars while it plays. */
@Composable
internal fun VoiceBubble(m: Message, mine: Boolean, onPlay: () -> Unit, press: Modifier) {
    val sec = m.meta.optInt("sec", 1)
    val playing = VoicePlayer.playing == m.id
    val t = rememberInfiniteTransition(label = "voice")
    val wave by t.animateFloat(0f, 3f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "wave")
    val shape = RoundedCornerShape(topStart = if (mine) 18.dp else 5.dp, topEnd = if (mine) 5.dp else 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        modifier = press
            .width((76 + sec * 4).coerceAtMost(220).dp)
            .clip(shape)
            .background(if (mine) BubbleMine else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White, Color.White)))
            .pointerInput(m.id) { detectTapGestures(onTap = { onPlay() }) }
            .padding(horizontal = 13.dp, vertical = 10.dp),
    ) {
        val bars: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { i ->
                    val on = !playing || wave.toInt() >= i
                    Box(Modifier.width(3.dp).height((8 + i * 5).dp).clip(RoundedCornerShape(2.dp)).background(if (mine) BubbleInk.copy(alpha = if (on) 1f else 0.3f) else Palette.Ink.copy(alpha = if (on) 1f else 0.3f)))
                }
            }
        }
        if (mine) {
            Text("${sec}″", fontSize = 15.sp, color = BubbleInk)
            Spacer(Modifier.width(8.dp)); bars()
        } else {
            bars(); Spacer(Modifier.width(8.dp))
            Text("${sec}″", fontSize = 15.sp, color = Palette.Ink)
        }
    }
}

/* ---------------- files ---------------- */

internal fun sizeLabel(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1048576.0)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

private fun fileColor(name: String): Color = when (name.substringAfterLast('.', "").lowercase()) {
    "pdf" -> Color(0xFFE5484D)
    "doc", "docx" -> Color(0xFF2F6FED)
    "xls", "xlsx", "csv" -> Color(0xFF1F9D55)
    "ppt", "pptx" -> Color(0xFFF2761B)
    "zip", "rar", "7z" -> Color(0xFF8E6CEF)
    "mp4", "mov" -> Color(0xFF14A3B8)
    else -> Color(0xFF8E8E93)
}

/** A file message: name, size and a coloured tile with the file type. */
@Composable
internal fun FileBubble(m: Message, press: Modifier, onOpen: () -> Unit, opening: Boolean) {
    val name = m.meta.optString("name", m.body)
    val ext = name.substringAfterLast('.', "").uppercase().take(4).ifEmpty { "文件" }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = press
            .width(240.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .pointerInput(m.id) { detectTapGestures(onTap = { onOpen() }) }
            .padding(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = Type.Label.copy(fontSize = 15.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(if (opening) "正在打开…" else sizeLabel(m.meta.optLong("size")), style = Type.Tiny)
        }
        Spacer(Modifier.width(10.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(fileColor(name))) {
            Text(ext, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Downloads a chat file once and opens it with whatever app the phone has for it. */
internal suspend fun openChatFile(container: AppContainer, context: Context, m: Message) {
    val path = m.meta.optString("path")
    val name = m.meta.optString("name", "文件").replace('/', '_')
    val dir = File(context.cacheDir, "chat-files/${path.substringAfterLast('/').substringBefore('.')}")
    val f = File(dir, name)
    if (!f.exists()) {
        val (bytes, _) = container.cloud.download("chat-media", path)
        withContext(Dispatchers.IO) { dir.mkdirs(); f.writeBytes(bytes) }
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
    val mime = m.meta.optString("mime").ifBlank { "*/*" }
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(Intent.createChooser(view, "用什么打开").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { throw CloudException("手机上没有能打开这个文件的应用") }
}

/** Reads a picked document: its bytes, display name and type. */
internal fun readPicked(context: Context, uri: android.net.Uri): Triple<ByteArray, String, String> {
    val cr = context.contentResolver
    var name = "文件"
    var size = -1L
    cr.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
            c.getColumnIndex(android.provider.OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
        }
    }
    if (size > 20L * 1024 * 1024) throw CloudException("文件太大了，最大 20 MB")
    val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: throw CloudException("读不到这个文件")
    return Triple(bytes, name, cr.getType(uri).orEmpty())
}

/* ---------------- quotes and the long-press menu ---------------- */

/** The grey quote under a reply, like WeChat: who said it and what. Tap to jump there. */
@Composable
internal fun QuoteBox(quoted: Message?, family: Family, me: String, onTap: () -> Unit) {
    val who = when {
        quoted == null -> ""
        quoted.kind == Message.AI -> "豚豚"
        quoted.userId == me -> "我"
        else -> family.member(quoted.userId)?.name ?: "家人"
    }
    Text(
        if (quoted == null) "引用的消息" else "$who：${quoted.preview()}",
        style = Type.Tiny, maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .padding(top = 4.dp)
            .widthIn(max = 250.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFFE9E9EC))
            .pressable(pressedScale = 0.97f, onClick = onTap)
            .padding(horizontal = 9.dp, vertical = 6.dp),
    )
}

/** "Replying to …" strip above the input. */
@Composable
internal fun ReplyStrip(m: Message, family: Family, me: String, onClose: () -> Unit) {
    val who = if (m.kind == Message.AI) "豚豚" else if (m.userId == me) "我" else family.member(m.userId)?.name ?: "家人"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().background(Color.White).padding(start = 14.dp, end = 6.dp, top = 8.dp),
    ) {
        Box(Modifier.width(3.dp).height(30.dp).clip(RoundedCornerShape(2.dp)).background(ChatGreen))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("回复 $who", style = Type.Tiny.copy(color = BubbleInk, fontWeight = FontWeight.SemiBold))
            Text(m.preview(), style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp).pressable(onClick = onClose)) {
            SvgIcon(CLOSE, Palette.Muted, size = 16.dp)
        }
    }
}

data class MenuAction(val label: String, val icon: String, val danger: Boolean = false, val run: () -> Unit)

/** Long-press menu: big, labelled buttons that are easy to hit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageMenu(m: Message, actions: List<MenuAction>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(m.preview(), style = Type.Small, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                actions.forEach { a ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).pressable(pressedScale = 0.92f) { onDismiss(); a.run() }
                            .clip(RoundedCornerShape(16.dp)).background(Color.White).padding(vertical = 14.dp),
                    ) {
                        SvgIcon(a.icon, if (a.danger) Palette.Danger else Palette.Ink, size = 22.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(a.label, fontSize = 13.sp, color = if (a.danger) Palette.Danger else Palette.Ink)
                    }
                }
            }
        }
    }
}

/* ---------------- photo viewer ---------------- */

/** Full-screen photo: pinch or double-tap to zoom, tap to close, save to the phone's gallery. */
@Composable
internal fun ZoomPhotoViewer(container: AppContainer, request: ImageRequest, path: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) { if (note != null) { delay(1800); note = null } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = request, contentDescription = "照片", contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onClose() },
                            onDoubleTap = { if (scale > 1.1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f },
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale <= 1f) Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
            )
            Text(
                "保存", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(20.dp)
                    .pressable {
                        scope.launch {
                            note = try {
                                val (bytes, _) = container.cloud.download("photos", path)
                                saveToGallery(context, bytes); "已保存到相册"
                            } catch (e: Exception) { e.message ?: "保存失败" }
                        }
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.18f))
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            )
            note?.let {
                Text(
                    it, color = Color.White, fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color(0xCC222222)).padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}

private suspend fun saveToGallery(context: Context, jpeg: ByteArray) = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < 29) throw CloudException("这台手机的系统版本太旧，长按图片收藏吧")
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "豚豚_${System.currentTimeMillis()}.jpg")
        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/豚豚")
    }
    val uri = context.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw CloudException("保存失败")
    context.contentResolver.openOutputStream(uri)?.use { it.write(jpeg) }
}

/* ---------------- search ---------------- */

/** Search the family chat: text and file names, newest first. Tap a result to jump to it. */
@Composable
internal fun ChatSearch(container: AppContainer, family: Family, onPick: (Message) -> Unit, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Message>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val me = container.cloud.userId.orEmpty()
    LaunchedEffect(q) {
        val t = q.trim()
        if (t.isEmpty()) { results = null; return@LaunchedEffect }
        delay(350)
        try { results = container.cloud.searchMessages(t); error = null } catch (e: CloudException) { error = e.message }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                InputBox(q, { q = it }, "搜索聊天记录、文件名", modifier = Modifier.weight(1f), singleLine = true, minHeight = 44.dp, maxLength = 40)
                Text("取消", fontSize = 15.sp, color = Palette.Ink, modifier = Modifier.pressable(onClick = onClose).padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
            }
            val list = results
            when {
                error != null -> Text(error.orEmpty(), style = Type.Small, modifier = Modifier.padding(20.dp))
                list == null -> Text("可以搜家人说过的话，比如「体检」「药」", style = Type.Small, modifier = Modifier.padding(20.dp))
                list.isEmpty() -> Text("没有找到「${q.trim()}」", style = Type.Small, modifier = Modifier.padding(20.dp))
                else -> LazyColumn(Modifier.fillMaxSize().navigationBarsPadding()) {
                    items(list, key = { it.id }) { m ->
                        val name = if (m.kind == Message.AI) "豚豚" else if (m.userId == me) "我" else family.member(m.userId)?.name ?: "家人"
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { onPick(m) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            if (m.kind == Message.AI) com.familyhealth.app.ui.components.TuntunAvatar(36.dp)
                            else Avatar(name, m.userId, 36.dp, family.member(m.userId)?.color.orEmpty())
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row {
                                    Text(name, style = Type.Tiny, modifier = Modifier.weight(1f))
                                    Text(shortTime(m), style = Type.Tiny)
                                }
                                Text(highlight(m.preview(), q.trim()), style = Type.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun highlight(text: String, q: String) = androidx.compose.ui.text.buildAnnotatedString {
    append(text)
    if (q.isEmpty()) return@buildAnnotatedString
    var i = text.indexOf(q, ignoreCase = true)
    while (i >= 0) {
        addStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFF2E8B3A), fontWeight = FontWeight.SemiBold), i, i + q.length)
        i = text.indexOf(q, i + q.length, ignoreCase = true)
    }
}

private fun shortTime(m: Message): String {
    val t = m.createdAt.atZone(java.time.ZoneId.systemDefault())
    return if (t.toLocalDate() == java.time.LocalDate.now()) "%d:%02d".format(t.hour, t.minute) else "${t.monthValue}/${t.dayOfMonth}"
}

internal const val CLOSE = "M6 6l12 12M18 6l-12 12"
internal const val REPLY = "M10 9l-5 4l5 4M5 13h9a5 5 0 0 1 5 5v1"
internal const val COPY = "M9 9h11v11h-11zM5 15h-1v-11h11v1"
internal const val STAR_ICON = "M12 3l2.8 5.7l6.2 .9l-4.5 4.4l1 6.2l-5.5 -2.9l-5.5 2.9l1 -6.2l-4.5 -4.4l6.2 -.9z"
internal const val UNDO = "M9 14l-5 -5l5 -5M4 9h10a6 6 0 0 1 0 12h-3"
internal const val MIC = "M12 3a3 3 0 0 0 -3 3v6a3 3 0 0 0 6 0v-6a3 3 0 0 0 -3 -3zM5 11a7 7 0 0 0 14 0M12 18v3"
internal const val KEYBOARD = "M3 6h18v12h-18zM7 10h.01M11 10h.01M15 10h.01M7 14h10"
internal const val SEARCH = "M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0 -14zM20 20l-4 -4"
internal const val FILE = "M14 3h-7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2v-11zM14 3v5h5"
internal const val PHOTO = "M4 5h16v14h-16zM4 16l5 -5l4 4l3 -3l4 4M15 9h.01"
