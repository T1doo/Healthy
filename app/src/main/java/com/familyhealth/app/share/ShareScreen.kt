package com.familyhealth.app.share

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.FamilyState
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.settings.GreenSwitch
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** Export size: 375 × 667 dp at 3×. */
private const val EXPORT_DENSITY = 3f
private const val OUT_W = 1125
private const val OUT_H = 2001

private val kinds = listOf("day", "streak", "week")

/**
 * Make a poster of today, a streak or the week and send it to WeChat with the phone's own
 * share sheet (no WeChat SDK). With the QR switch on, the poster carries a link only family
 * members can open in 豚豚.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(container: AppContainer, startKind: String, onBack: () -> Unit, demo: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val maker = remember { PosterMaker(container) }
    val inputs by produceState<PosterMaker.Inputs?>(null) { value = if (demo) ShareDemo.inputs() else maker.load() }
    val familyState by container.cloud.family.collectAsStateWithLifecycle()
    val inFamily = demo || (familyState as? FamilyState.In)?.family?.members?.let { it.size > 1 } == true

    var kind by rememberSaveable { mutableStateOf(kinds.indexOf(startKind).coerceAtLeast(0)) }
    var familyOnly by rememberSaveable { mutableStateOf(true) }
    var showMood by rememberSaveable { mutableStateOf(true) }
    var withQr by rememberSaveable { mutableStateOf(true) }
    var choiceId by rememberSaveable { mutableStateOf<String?>(null) }
    // One link per poster (kind + subject); made on first share, then reused.
    val tokens = remember { mutableStateMapOf<String, String>() }
    val saved = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var showMine by remember { mutableStateOf(false) }

    val i = inputs
    val choices = remember(i, familyOnly) { i?.let { maker.streakChoices(it, familyOnly) }.orEmpty() }
    val choice = choices.firstOrNull { it.id == choiceId } ?: choices.firstOrNull()
    val spec: PosterSpec? = remember(i, kind, familyOnly, showMood, choice) {
        i ?: return@remember null
        when (kind) {
            0 -> maker.day(i, i.today, familyOnly, showMood)
            1 -> choice?.let { maker.streak(i, it, familyOnly) }
            else -> maker.week(i, i.today, familyOnly)
        }
    }
    val key = "${kinds[kind]}:${if (kind == 1) choice?.id ?: "all" else ""}:${i?.today}"
    val token = tokens.getOrPut(key) { ShareLink.newToken() }
    val qrOn = withQr && inFamily
    val link = if (qrOn) ShareLink.url(token) else null

    // The poster is recorded as a Picture only while a share is being prepared, then played back
    // into a plain software bitmap. No hardware layer is read back, which some GPUs choke on.
    val grab = remember { PosterGrab() }
    var capturing by remember { mutableStateOf(false) }

    suspend fun grabBitmap(): Bitmap? {
        grab.picture = null
        capturing = true
        try {
            repeat(3) { androidx.compose.runtime.withFrameNanos { } }
        } finally { capturing = false }
        val p = grab.picture ?: return null
        return Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also {
            android.graphics.Canvas(it).apply { drawColor(android.graphics.Color.WHITE); drawPicture(p) }
        }
    }

    suspend fun posterUri(): Uri? {
        val s = spec ?: return null
        val t = i?.today ?: return null
        if (qrOn && token !in saved) {
            try {
                val days = when (s) { is WeekSpec -> 7; is StreakSpec -> 28; else -> 1 }
                container.cloud.createShareLink(token, kinds[kind], t, days, if (s is StreakSpec) choice?.id else null, titleOf(s))
                saved += token
            } catch (e: CloudException) {
                Toast.makeText(context, "${e.message}。可以先关掉二维码再分享", Toast.LENGTH_LONG).show()
                return null
            }
        }
        val bmp = grabBitmap() ?: return null
        return withContext(Dispatchers.IO) { writePoster(context, bmp) }
    }

    // Screenshot run: go through the real capture once and keep the file, so CI shows the export.
    if (demo) LaunchedEffect(spec) {
        val s = spec ?: return@LaunchedEffect
        kotlinx.coroutines.delay(3000)
        val bmp = grabBitmap() ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val name = when (s) { is DaySpec -> "day"; is StreakSpec -> "streak"; is WeekSpec -> "week" }
            File(context.getExternalFilesDir(null), "poster-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    fun run(action: suspend (Uri) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { posterUri()?.let { action(it) } } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("分享海报", onBack) {
            if (inFamily) Text("我的分享", style = Type.Small.copy(color = Palette.Ink), modifier = Modifier.pressable { showMine = true }.padding(8.dp))
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Card { Box(Modifier.padding(4.dp)) { Segmented(listOf("今日日签", "连续成就", "一周小结"), kind, { kind = it }) } }
            AnimatedVisibility(kind == 1 && choices.size > 1) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { c ->
                        val on = c == choice
                        Text(
                            "${c.label} ${c.days} 天",
                            fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (on) Color.White else Palette.Ink,
                            modifier = Modifier.pressable { choiceId = c.id }.clip(RoundedCornerShape(16.dp))
                                .background(if (on) Palette.Streak else Color.White).padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            // The poster drawn at the preview's own size. Only while a share is being made is it
            // laid out once more at full export size (hidden under a cover) and recorded.
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val w = minOf(maxWidth - 40.dp, 300.dp)
                val h = w * (OUT_H.toFloat() / OUT_W)
                val screen = LocalDensity.current
                Box(Modifier.size(w, h).shadow(18.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(Color.White)) {
                    val s = spec
                    if (s != null) {
                        if (capturing) {
                            val outW = with(screen) { OUT_W.toDp() }
                            val outH = with(screen) { OUT_H.toDp() }
                            Box(
                                Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(outW, outH)
                                    .drawWithCache {
                                        onDrawWithContent {
                                            val pic = android.graphics.Picture()
                                            val c = androidx.compose.ui.graphics.Canvas(pic.beginRecording(size.width.toInt(), size.height.toInt()))
                                            draw(this, layoutDirection, c, size) { this@onDrawWithContent.drawContent() }
                                            pic.endRecording()
                                            grab.picture = pic
                                        }
                                    },
                            ) {
                                CompositionLocalProvider(LocalDensity provides Density(EXPORT_DENSITY, 1f)) { Poster(s, link) }
                            }
                        }
                        val d = with(screen) { w.toPx() } / 375f
                        Crossfade(s, label = "poster", modifier = Modifier.fillMaxSize().background(Color.White)) { shown ->
                            CompositionLocalProvider(LocalDensity provides Density(d, 1f)) { Poster(shown, link) }
                        }
                    }
                }
            }
            Card {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    OptionRow("只放「家人可见」的打卡", null, familyOnly) { familyOnly = it }
                    if (kind == 0) OptionRow("显示心情", null, showMood) { showMood = it }
                    OptionRow(
                        "附上二维码",
                        if (inFamily) "只有家人能用豚豚扫开，看到详细打卡" else "加入家庭后，家人扫码就能看你的详细打卡",
                        qrOn, enabled = inFamily,
                    ) { withQr = it }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton("发给微信", IconPaths.FAMILY, Color(0xFF07C160), Color.White, Modifier.weight(1.4f), busy) {
                    run { uri -> sendTo(context, uri, "com.tencent.mm") }
                }
                ActionButton("存到相册", IconPaths.CAMERA, Color.White, Palette.Ink, Modifier.weight(1f), busy) {
                    run { uri -> saveToAlbum(context, uri) }
                }
                ActionButton("更多", IconPaths.CHEVRON, Color.White, Palette.Ink, Modifier.weight(0.8f), busy) {
                    run { uri -> sendTo(context, uri, null) }
                }
            }
            Text(
                "想发朋友圈：先存到相册，再在微信里发图片就行",
                style = Type.Tiny.copy(color = Palette.Faint),
                modifier = Modifier.navigationBarsPadding().padding(bottom = 16.dp),
            )
        }
    }

    if (showMine) {
        ModalBottomSheet(onDismissRequest = { showMine = false }, containerColor = Palette.Bg) {
            MyLinks(container)
        }
    }
}

/** Debug screenshot page: one poster filling the screen width, without the share controls. */
@Composable
fun PosterFull(container: AppContainer, kind: String) {
    val i = remember { ShareDemo.inputs() }
    val m = remember { PosterMaker(container) }
    val spec = when (kind) {
        "streak" -> m.streak(i, m.streakChoices(i, true).first { it.id == "rehab" }, true)
        "week" -> m.week(i, i.today, true)
        else -> m.day(i, i.today, true, true)
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.TopCenter) {
        val d = with(LocalDensity.current) { maxWidth.toPx() } / 375f
        CompositionLocalProvider(LocalDensity provides Density(d, 1f)) { Poster(spec, ShareLink.url("DemoDemoDemoDemo12")) }
    }
}

private fun titleOf(s: PosterSpec): String = when (s) {
    is DaySpec -> "${s.date.monthValue}月${s.date.dayOfMonth}日 今日日签"
    is StreakSpec -> "${s.what} ${s.days} 天"
    is WeekSpec -> "${s.from.monthValue}月${s.from.dayOfMonth}日起 一周小结"
}

@Composable
private fun OptionRow(label: String, sub: String?, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = Type.Body.copy(color = if (enabled) Palette.Ink else Palette.Faint))
            if (sub != null) Text(sub, style = Type.Tiny.copy(color = Palette.Faint))
        }
        GreenSwitch(on) { if (enabled) onChange(it) }
    }
}

@Composable
private fun ActionButton(label: String, icon: String, bg: Color, fg: Color, modifier: Modifier, busy: Boolean, onClick: () -> Unit) {
    Row(
        modifier.height(48.dp).pressable(enabled = !busy, pressedScale = 0.95f, onClick = onClick).clip(RoundedCornerShape(24.dp)).background(bg),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SvgIcon(icon, fg, size = 17.dp, stroke = 2.2f)
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The links I have shared, newest first, each with a button to withdraw it. */
@Composable
private fun MyLinks(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows = remember { mutableStateListOf<Pair<String, String>>() }
    var state by remember { mutableStateOf("loading") }
    LaunchedEffect(Unit) {
        state = try {
            val arr = container.cloud.myShareLinks()
            rows.clear()
            for (k in 0 until arr.length()) arr.getJSONObject(k).let { rows += it.getString("token") to it.optString("title") }
            "ok"
        } catch (e: CloudException) { e.message ?: "网络不太好" }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("我分享过的二维码", style = Type.Section)
        Text("作废后，家人再扫这张海报上的二维码就看不到了。", style = Type.Small)
        when {
            state == "loading" -> Text("正在加载…", style = Type.Small)
            state != "ok" -> Text(state, style = Type.Small)
            rows.isEmpty() -> Text("还没有分享过带二维码的海报", style = Type.Small)
        }
        rows.toList().forEach { (token, title) ->
            Card {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title.ifBlank { "海报" }, style = Type.Body, modifier = Modifier.weight(1f))
                    Text(
                        "作废", color = Palette.Danger, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.pressable {
                            scope.launch {
                                try {
                                    container.cloud.revokeShareLink(token)
                                    rows.removeAll { it.first == token }
                                } catch (e: CloudException) {
                                    Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }.clip(CircleShape).background(Color(0xFFFFECEE)).padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ files and intents */

private class PosterGrab { var picture: android.graphics.Picture? = null }

private fun writePoster(context: Context, bmp: Bitmap): Uri {
    val dir = File(context.cacheDir, "posters").apply { mkdirs() }
    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
    val f = File(dir, "tuntun-${System.currentTimeMillis()}.png")
    f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
}

private fun sendTo(context: Context, uri: Uri, pkg: String?) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (pkg != null) setPackage(pkg)
    }
    try {
        context.startActivity(if (pkg == null) Intent.createChooser(send, "分享海报").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) else send)
    } catch (e: android.content.ActivityNotFoundException) {
        if (pkg != null) {
            Toast.makeText(context, "没有找到微信，换个方式分享吧", Toast.LENGTH_SHORT).show()
            sendTo(context, uri, null)
        }
    }
}

private suspend fun saveToAlbum(context: Context, uri: Uri) {
    if (Build.VERSION.SDK_INT < 29) {
        Toast.makeText(context, "这台手机请用「更多」里的保存", Toast.LENGTH_SHORT).show()
        sendTo(context, uri, null)
        return
    }
    val ok = withContext(Dispatchers.IO) {
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "豚豚海报-${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/豚豚")
            }
            val r = context.contentResolver
            val out = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
            r.openOutputStream(out)!!.use { o -> r.openInputStream(uri)!!.use { it.copyTo(o) } }
        }.isSuccess
    }
    Toast.makeText(context, if (ok) "已存到相册「豚豚」" else "没存上，换「更多」试试", Toast.LENGTH_SHORT).show()
}
