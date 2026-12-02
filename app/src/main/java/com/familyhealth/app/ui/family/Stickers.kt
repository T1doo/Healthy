package com.familyhealth.app.ui.family

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.Sticker
import com.familyhealth.app.cloud.StickerImages
import com.familyhealth.app.cloud.StickerPack
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/* ---------------- built-in animated stickers ---------------- */

private enum class Motion { Bounce, Pulse, Wiggle, Float, Nod, Shake, Sway }

/** A built-in sticker: one of 豚豚's 3D poses that moves, with a short caption. */
private data class Builtin(
    val id: String,
    val pose: com.familyhealth.app.ui.components.Pose,
    val caption: String,
    val ink: Color,
    val motion: Motion,
    val listed: Boolean = true,
)

private val builtins = listOf(
    Builtin("morning", com.familyhealth.app.ui.components.Pose.Wakeup, "早上好", Color(0xFFE08A1E), Motion.Sway),
    Builtin("hello", com.familyhealth.app.ui.components.Pose.Hello, "你好呀", Color(0xFF4E9A4A), Motion.Wiggle),
    Builtin("love", com.familyhealth.app.ui.components.Pose.Love, "爱你哦", Color(0xFFE0507A), Motion.Pulse),
    Builtin("great", com.familyhealth.app.ui.components.Pose.Cheer, "真棒！", Color(0xFFE08A1E), Motion.Bounce),
    Builtin("cheer", com.familyhealth.app.ui.components.Pose.Exercise, "加油！", Color(0xFFE0632E), Motion.Bounce),
    Builtin("water", com.familyhealth.app.ui.components.Pose.Drink, "喝水啦", Color(0xFF2F86D9), Motion.Float),
    Builtin("eat", com.familyhealth.app.ui.components.Pose.Eat, "吃饭了吗", Color(0xFF4E9A4A), Motion.Wiggle),
    Builtin("medicine", com.familyhealth.app.ui.components.Pose.Medicine, "记得吃药", Color(0xFF8A5CD6), Motion.Nod),
    Builtin("brush", com.familyhealth.app.ui.components.Pose.Brush, "刷牙啦", Color(0xFF1FA3A3), Motion.Shake),
    Builtin("walk", com.familyhealth.app.ui.components.Pose.Rehab, "动起来", Color(0xFF1FA38A), Motion.Sway),
    Builtin("remind", com.familyhealth.app.ui.components.Pose.Reminder, "到点啦", Color(0xFFE0632E), Motion.Shake),
    Builtin("ok", com.familyhealth.app.ui.components.Pose.Standard, "收到", Color(0xFF4E9A4A), Motion.Nod),
    Builtin("think", com.familyhealth.app.ui.components.Pose.Think, "让我想想", Color(0xFF6B7280), Motion.Wiggle),
    Builtin("miss", com.familyhealth.app.ui.components.Pose.Peek, "想你了", Color(0xFF8A5CD6), Motion.Float),
    Builtin("sleepy", com.familyhealth.app.ui.components.Pose.Sleep, "困了", Color(0xFF5B5FD6), Motion.Float),
    Builtin("night", com.familyhealth.app.ui.components.Pose.Goodnight, "晚安", Color(0xFF5B5FD6), Motion.Sway),
    // Older sticker ids, kept so earlier messages still show something sensible.
    Builtin("hug", com.familyhealth.app.ui.components.Pose.Love, "抱抱", Color(0xFFE0507A), Motion.Pulse, listed = false),
    Builtin("haha", com.familyhealth.app.ui.components.Pose.Hello, "哈哈哈", Color(0xFFE08A1E), Motion.Shake, listed = false),
)

fun builtinMeta(id: String): JSONObject = JSONObject().put("src", "builtin").put("id", id)

/**
 * Animated sticker packs shipped inside the app, under assets/stickers/ (see README.md there).
 * Each pack is a folder of animated WebP files listed in assets/stickers/stickers.json
 * (see design/tuntun/stickers.md): 豚豚's four packs, 日常聊天, 健康打卡, 节日问候 and 家人互动.
 */
data class AssetSticker(val id: String, val file: String, val caption: String)
data class AssetPack(val id: String, val name: String, val cover: String, val items: List<AssetSticker>)

object AssetPacks {
    @Volatile private var cache: List<AssetPack>? = null

    fun all(context: android.content.Context): List<AssetPack> = cache ?: runCatching {
        val text = context.assets.open("stickers/stickers.json").bufferedReader().use { it.readText() }
        val arr = org.json.JSONObject(text).getJSONArray("packs")
        (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            val items = p.getJSONArray("stickers")
            AssetPack(
                id = p.getString("id"),
                name = p.optString("name"),
                cover = p.optString("cover"),
                items = (0 until items.length()).map { j ->
                    val it = items.getJSONObject(j)
                    AssetSticker(it.getString("id"), it.getString("file"), it.optString("label", it.optString("caption")))
                },
            )
        }
    }.getOrDefault(emptyList()).also { cache = it }

    /** [file] is relative to assets/stickers/, for example "daily/tuntun_a01_ok.webp". */
    @Suppress("UNUSED_PARAMETER")
    fun uri(pack: String, file: String) = "file:///android_asset/stickers/$file"
    fun meta(pack: String, id: String): JSONObject = JSONObject().put("src", "builtin").put("pack", pack).put("id", id)
}

/** An animated sticker from a shipped pack, with its caption under it when it has one. */
@Composable
fun AssetStickerImage(pack: String, id: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val item = AssetPacks.all(context).firstOrNull { it.id == pack }?.items?.firstOrNull { it.id == id }
    if (item == null) { BuiltinSticker("ok", size, modifier); return }
    AsyncImage(
        model = AssetPacks.uri(pack, item.file),
        contentDescription = item.caption.ifBlank { "表情" },
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}

/** A built-in sticker: 豚豚 moves in a little loop above a caption. */
@Composable
fun BuiltinSticker(id: String, size: Dp, modifier: Modifier = Modifier) {
    val b = builtins.firstOrNull { it.id == id } ?: builtins.first()
    val t = rememberInfiniteTransition(label = "sticker")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "phase")
    val wave = sin(phase * 2 * PI).toFloat()
    val small = size < 80.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.width(size)) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(b.pose.res),
            contentDescription = b.caption,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size * if (small) 0.86f else 0.82f)
                .graphicsLayer {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                    when (b.motion) {
                        Motion.Bounce -> { translationY = -kotlin.math.abs(wave) * size.toPx() * 0.08f; val q = 1f + 0.05f * (1f - kotlin.math.abs(wave)); scaleX = q; scaleY = 2f - q }
                        Motion.Pulse -> { val q = 1f + 0.06f * wave; scaleX = q; scaleY = q }
                        Motion.Wiggle -> rotationZ = 7f * wave
                        Motion.Float -> translationY = wave * size.toPx() * 0.035f
                        Motion.Nod -> { scaleY = 1f - 0.04f * kotlin.math.abs(wave); rotationZ = 3f * wave }
                        Motion.Shake -> { translationX = sin(phase * 6 * PI).toFloat() * size.toPx() * 0.02f; rotationZ = 4f * wave }
                        Motion.Sway -> { translationX = wave * size.toPx() * 0.04f; rotationZ = -5f * wave }
                    }
                },
        )
        Text(
            b.caption,
            color = b.ink,
            fontWeight = FontWeight.Bold,
            fontSize = if (small) 10.sp else 12.sp,
            maxLines = 1,
            modifier = Modifier
                .offset(y = (-2).dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .border(1.dp, b.ink.copy(alpha = 0.18f), RoundedCornerShape(50))
                .padding(horizontal = if (small) 6.dp else 9.dp, vertical = 1.dp),
        )
    }
}

/* ---------------- shared rendering ---------------- */

internal fun storageRequest(context: android.content.Context, container: AppContainer, bucket: String, path: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(container.cloud.storageUrl(bucket, path))
        .apply { container.cloud.photoHeaders().forEach { (k, v) -> addHeader(k, v) } }
        .memoryCacheKey("$bucket/$path")
        .diskCacheKey("$bucket/$path")
        .build()

/** A sticker in a chat message: built-in or an uploaded image, with a little pop when it appears. */
@Composable
fun StickerMessage(container: AppContainer, meta: JSONObject, modifier: Modifier = Modifier, onLongPress: () -> Unit = {}) {
    val context = LocalContext.current
    val press = Modifier.pointerInput(meta.toString()) { detectTapGestures(onLongPress = { onLongPress() }) }
    val pack = meta.optString("pack")
    if (meta.optString("src") == "builtin" && pack.isNotEmpty() && pack != "tuntun") {
        AssetStickerImage(pack, meta.optString("id"), 96.dp, modifier.then(press))
    } else if (meta.optString("src") == "builtin") {
        BuiltinSticker(meta.optString("id"), 96.dp, modifier.then(press))
    } else {
        AsyncImage(
            model = storageRequest(context, container, meta.optString("bucket", "stickers"), meta.optString("path")),
            contentDescription = "表情",
            contentScale = ContentScale.Fit,
            modifier = modifier.then(press).size(108.dp).clip(RoundedCornerShape(14.dp)),
        )
    }
}

/* ---------------- the panel under the chat input ---------------- */

/**
 * Sticker drawer: built-in stickers, the person's own collection (add from the gallery, GIFs
 * included; long-press to remove), installed official packs, and a door to the store.
 */
@Composable
fun StickerPanel(container: AppContainer, onSend: (JSONObject) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("builtin") }
    var mine by remember { mutableStateOf<List<Sticker>?>(null) }
    var packs by remember { mutableStateOf<List<StickerPack>>(emptyList()) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Sticker?>(null) }
    var store by remember { mutableStateOf(false) }

    suspend fun reload() {
        runCatching { container.cloud.myStickers() }.onSuccess { mine = it }.onFailure { mine = mine ?: emptyList() }
        runCatching { container.cloud.stickerPacks() }.onSuccess { packs = it }
    }
    LaunchedEffect(Unit) { reload() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        adding = true
        scope.launch {
            try {
                val (bytes, mime) = withContext(Dispatchers.IO) { StickerImages.prepare(context, uri) }
                val s = container.cloud.addSticker(bytes, mime)
                mine = listOf(s) + mine.orEmpty()
                tab = "mine"
            } catch (e: CloudException) {
                onError(e.message ?: "添加失败")
            } catch (e: Exception) {
                onError("添加失败，换一张试试")
            }
            adding = false
        }
    }

    val installed = packs.filter { it.installed }
    val assetPacks = remember { AssetPacks.all(context) }
    Column(Modifier.fillMaxWidth().height(290.dp).background(Color.White)) {
        AnimatedContent(tab, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "tab", modifier = Modifier.weight(1f)) { t ->
            val grid = Modifier.fillMaxSize()
            val pad = PaddingValues(12.dp)
            when (t) {
                "builtin" -> LazyVerticalGrid(GridCells.Fixed(4), grid, contentPadding = pad, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(builtins.filter { it.listed }, key = { it.id }) { b ->
                        Box(Modifier.aspectRatio(1f).pressable(pressedScale = 0.86f) { onSend(builtinMeta(b.id)) }, contentAlignment = Alignment.Center) {
                            BuiltinSticker(b.id, 66.dp)
                        }
                    }
                }
                in assetPacks.map { "asset:" + it.id } -> {
                    val ap = assetPacks.first { "asset:" + it.id == t }
                    LazyVerticalGrid(GridCells.Fixed(4), grid, contentPadding = pad, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(ap.items, key = { it.id }) { a ->
                            AsyncImage(
                                model = AssetPacks.uri(ap.id, a.file),
                                contentDescription = a.caption,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.aspectRatio(1f).pressable(pressedScale = 0.86f) { onSend(AssetPacks.meta(ap.id, a.id)) },
                            )
                        }
                    }
                }
                "mine" -> LazyVerticalGrid(GridCells.Fixed(4), grid, contentPadding = pad, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(key = "add") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .pressable(pressedScale = 0.9f) { if (!adding) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.5.dp, Palette.Track, RoundedCornerShape(16.dp))
                                .background(Palette.Field),
                        ) {
                            SvgIcon(IconPaths.PLUS, Palette.Muted, size = 22.dp)
                            Text(if (adding) "上传中…" else "添加", fontSize = 11.sp, color = Palette.Muted)
                        }
                    }
                    items(mine.orEmpty(), key = { it.id }) { s ->
                        AsyncImage(
                            model = storageRequest(context, container, s.bucket, s.path),
                            contentDescription = "我的表情",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Palette.Field)
                                .pointerInput(s.id) { detectTapGestures(onTap = { onSend(s.meta()) }, onLongPress = { removing = s }) },
                        )
                    }
                    if (mine?.isEmpty() == true) {
                        item(key = "hint", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(3) }) {
                            Text("从相册选图片或动图，做成自己的表情包。\n在聊天里长按别人的图片也能收藏哦", style = Type.Tiny, modifier = Modifier.padding(8.dp))
                        }
                    }
                }
                else -> {
                    val pack = installed.firstOrNull { it.id == t }
                    LazyVerticalGrid(GridCells.Fixed(4), grid, contentPadding = pad, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(pack?.stickers.orEmpty(), key = { it.id }) { s ->
                            AsyncImage(
                                model = storageRequest(context, container, s.bucket, s.path),
                                contentDescription = pack?.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.aspectRatio(1f).pressable(pressedScale = 0.86f) { onSend(s.meta()) },
                            )
                        }
                    }
                }
            }
        }
        // Tab strip: built-in, mine, installed packs, store.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().background(Palette.Field).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            PanelTab(tab == "builtin", { tab = "builtin" }) { com.familyhealth.app.ui.components.TuntunAvatar(26.dp) }
            assetPacks.forEach { ap ->
                PanelTab(tab == "asset:" + ap.id, { tab = "asset:" + ap.id }) {
                    AsyncImage(AssetPacks.uri(ap.id, ap.cover.ifBlank { ap.items.firstOrNull()?.file.orEmpty() }), ap.name, Modifier.size(26.dp), contentScale = ContentScale.Fit)
                }
            }
            PanelTab(tab == "mine", { tab = "mine" }) { SvgIcon(STAR, if (tab == "mine") Palette.Ink else Palette.Muted, size = 20.dp) }
            installed.forEach { p ->
                PanelTab(tab == p.id, { tab = p.id }) {
                    val cover = p.cover ?: p.stickers.firstOrNull()?.path
                    if (cover != null) {
                        AsyncImage(storageRequest(context, container, "sticker-packs", cover), p.name, Modifier.size(26.dp), contentScale = ContentScale.Fit)
                    } else Text(p.name.take(1), fontSize = 14.sp)
                }
            }
            Spacer(Modifier.width(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.pressable(pressedScale = 0.9f) { store = true }.clip(RoundedCornerShape(18.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                SvgIcon(BAG, Palette.Ink, size = 16.dp)
                Spacer(Modifier.width(4.dp))
                Text("表情商店", fontSize = 13.sp, color = Palette.Ink)
            }
        }
    }

    if (store) {
        StickerStore(container, packs, onDismiss = { store = false }) { p, on ->
            scope.launch {
                try {
                    container.cloud.setPackInstalled(p.id, on)
                    packs = packs.map { if (it.id == p.id) it.copy(installed = on) else it }
                    if (on) tab = p.id else if (tab == p.id) tab = "builtin"
                } catch (e: CloudException) {
                    onError(e.message ?: "操作失败")
                }
            }
        }
    }
    removing?.let { s ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("删除这个表情？") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    mine = mine.orEmpty() - s
                    scope.launch { runCatching { container.cloud.removeSticker(s) } }
                }) { Text("删除", color = Palette.Danger) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消", color = Palette.Ink) } },
            containerColor = Color.White,
        )
    }
}

@Composable
private fun PanelTab(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .pressable(pressedScale = 0.88f, onClick = onClick)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color.White else Color.Transparent),
    ) { content() }
}

/** The official sticker store: packs the owner published, with install / remove. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StickerStore(container: AppContainer, packs: List<StickerPack>, onDismiss: () -> Unit, onToggle: (StickerPack, Boolean) -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("表情商店", style = Type.Section)
            Spacer(Modifier.height(4.dp))
            Text("官方精选表情包，添加后在聊天里就能用", style = Type.Small)
            Spacer(Modifier.height(14.dp))
            if (packs.isEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp)) {
                    BuiltinSticker("miss", 88.dp)
                    Spacer(Modifier.height(12.dp))
                    Text("还没有上架的表情包，敬请期待", style = Type.Small, textAlign = TextAlign.Center)
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                items(packs, key = { it.id }) { p ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = Type.Label)
                                Text(p.description.ifBlank { "${p.stickers.size} 个表情" }, style = Type.Tiny)
                            }
                            Text(
                                if (p.installed) "已添加" else "添加",
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                color = if (p.installed) Palette.Muted else Color.White,
                                modifier = Modifier
                                    .pressable(pressedScale = 0.9f) { onToggle(p, !p.installed) }
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (p.installed) Palette.Field else Palette.Ink)
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            p.stickers.take(12).forEach { s ->
                                AsyncImage(
                                    storageRequest(context, container, s.bucket, s.path), null,
                                    Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Field),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val STAR = "M12 17.75l-6.17 3.24l1.18 -6.87l-5 -4.86l6.9 -1l3.09 -6.26l3.09 6.26l6.9 1l-5 4.86l1.18 6.87z"
private const val BAG = "M6 7h12l1 13h-14zM9 7a3 3 0 0 1 6 0"
