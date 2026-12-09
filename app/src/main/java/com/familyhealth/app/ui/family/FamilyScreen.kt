package com.familyhealth.app.ui.family

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.Family
import com.familyhealth.app.cloud.FamilyState
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent

/** The 家庭 tab: sign in, make or join a family, then chat and the shared day. */
@Composable
fun FamilyScreen(container: AppContainer, contentPadding: PaddingValues, onLogin: () -> Unit) {
    val session by container.cloud.session.collectAsStateWithLifecycle()
    val family by container.cloud.family.collectAsStateWithLifecycle()
    var loadError by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }

    LaunchedEffect(session?.userId, retry) {
        if (session == null) return@LaunchedEffect
        loadError = null
        try { container.cloud.refreshFamily() } catch (e: CloudException) { loadError = e.message }
    }

    val state = when {
        session == null -> "out"
        family is FamilyState.In -> "in"
        family is FamilyState.None -> "none"
        else -> "loading"
    }
    Column(Modifier.fillMaxSize()) {
    if (state != "in") Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
    ) {
        Text("家庭", style = Type.Title, modifier = Modifier.weight(1f))
        com.familyhealth.app.ui.settings.SettingsButton(container, com.familyhealth.app.ui.settings.LocalOpenSettings.current)
    }
    AnimatedContent(state, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "family", modifier = Modifier.weight(1f)) { s ->
        when (s) {
            "out" -> Welcome(contentPadding, onLogin)
            "none" -> SetupFamily(container, contentPadding)
            "in" -> (family as? FamilyState.In)?.let { FamilyHome(container, it.family, contentPadding) }
            else -> Loading(contentPadding, loadError) { retry++ }
        }
    }
    }
}

@Composable
private fun Page(contentPadding: PaddingValues, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
        content = content,
    )
}

@Composable
private fun Welcome(contentPadding: PaddingValues, onLogin: () -> Unit) = Page(contentPadding) {
    item {
        Card(Modifier.appear(1)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 20.dp, start = 20.dp, end = 20.dp),
            ) {
                com.familyhealth.app.ui.components.Tuntun(com.familyhealth.app.ui.components.Pose.Love, 108.dp)
                Spacer(Modifier.size(8.dp))
                Text("和家人一起打卡", style = Type.Section)
                Spacer(Modifier.size(6.dp))
                Text("登录后建一个家庭群，\n彼此的打卡、照片和消息都能看到。", style = Type.Small, textAlign = TextAlign.Center)
                Spacer(Modifier.size(16.dp))
                PrimaryButton("登录 / 注册", Modifier.fillMaxWidth(), onClick = onLogin)
            }
        }
    }
    val features = listOf(
        Triple(Category.Water, IconPaths.FAMILY, "家庭群聊" to "发文字、发照片，像微信一样简单"),
        Triple(Category.Meal, IconPaths.CHECK, "打卡卡片" to "完成打卡自动发到群里，家人能点赞"),
        Triple(Category.Gut, IconPaths.CALENDAR, "群空间" to "按天看每个人完成了什么、写了什么"),
    )
    item {
        // What a family gets, in one list instead of three big cards.
        Card(Modifier.appear(2)) {
            Column(Modifier.padding(vertical = 6.dp)) {
                features.forEach { (cat, icon, text) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        IconTile(icon, cat.color, cat.tint, size = 34.dp, iconSize = 17.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(text.first, style = Type.Label.copy(fontSize = 14.sp))
                            Text(text.second, style = Type.Small.copy(fontSize = 12.sp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Loading(contentPadding: PaddingValues, error: String?, onRetry: () -> Unit) = Page(contentPadding) {
    item {
        Card {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 24.dp),
            ) {
                FamilyOrbit(84.dp)
                Spacer(Modifier.size(14.dp))
                Text(error ?: "正在连接家庭…", style = Type.Small, textAlign = TextAlign.Center)
                if (error != null) {
                    Spacer(Modifier.size(16.dp))
                    PrimaryButton("重试", Modifier.width(140.dp), onClick = onRetry)
                }
            }
        }
    }
}

@Composable
private fun SetupFamily(container: AppContainer, contentPadding: PaddingValues) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try { block() } catch (e: CloudException) { error = e.message } catch (e: Exception) { error = "出了点问题，稍后再试" }
            busy = false
        }
    }

    Page(contentPadding) {
        item {
            Card(Modifier.appear(1)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(IconPaths.FAMILY, Category.Water.color, Category.Water.tint, size = 40.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("建一个家庭", style = Type.Label)
                            Text("建好后把邀请码发给家人", style = Type.Small)
                        }
                    }
                    InputBox(name, { name = it }, "家庭名字，比如：幸福一家", maxLength = 16)
                    PrimaryButton(if (busy) "请稍候…" else "创建家庭", Modifier.fillMaxWidth(), enabled = !busy) {
                        run { container.cloud.createFamily(name.ifBlank { "我们家" }) }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp).appear(2)) {
                Box(Modifier.weight(1f).height(1.dp).background(Palette.Off))
                Text("  或者  ", style = Type.Tiny)
                Box(Modifier.weight(1f).height(1.dp).background(Palette.Off))
            }
        }
        item {
            Card(Modifier.appear(3)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(IconPaths.HEART, Category.Mood.color, Category.Mood.tint, size = 40.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("加入家人的家庭", style = Type.Label)
                            Text("输入家人发给你的 6 位邀请码", style = Type.Small)
                        }
                    }
                    InputBox(
                        code, { v -> code = v.filter { it.isLetterOrDigit() }.uppercase().take(6) }, "邀请码",
                        fontSize = 18, maxLength = 6,
                    )
                    PrimaryButton(
                        if (busy) "请稍候…" else "加入", Modifier.fillMaxWidth(),
                        enabled = !busy && code.length == 6, color = Category.Mood.color,
                    ) { run { container.cloud.joinFamily(code) } }
                }
            }
        }
        if (error != null) {
            item { Text(error.orEmpty(), color = Palette.Danger, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
    }
}

/** Overlapping member avatars, newest on top. */
@Composable
fun AvatarStack(family: Family, size: androidx.compose.ui.unit.Dp = 30.dp, max: Int = 5) {
    val shown = family.members.take(max)
    Box(Modifier.width(size + (size * 0.62f) * (shown.size - 1).coerceAtLeast(0)).height(size)) {
        shown.forEachIndexed { i, m ->
            Box(Modifier.offset(x = size * 0.62f * i).zIndex((shown.size - i).toFloat())) {
                Avatar(m.name, m.userId, size, m.color, ring = true)
            }
        }
    }
}

/** Signed in and in a family: header, then chat or the shared day. */
@Composable
private fun FamilyHome(container: AppContainer, family: Family, contentPadding: PaddingValues) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var showInfo by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var jumpTo by remember { mutableStateOf<Long?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(family.name, style = Type.Title, maxLines = 1)
                Text("${family.members.size} 位家人", style = Type.Small)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(end = 8.dp).size(40.dp).pressable(pressedScale = 0.9f) { searching = true }
                    .clip(CircleShape).background(Color.White),
            ) { SvgIcon(SEARCH, Palette.Ink, size = 19.dp) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .pressable(pressedScale = 0.94f) { showInfo = true }
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White)
                    .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
            ) {
                AvatarStack(family, 28.dp, 4)
                Spacer(Modifier.width(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(24.dp).clip(CircleShape).background(Palette.Ink),
                ) { SvgIcon(IconPaths.PLUS, Color.White, size = 14.dp, stroke = 2.6f) }
            }
            Spacer(Modifier.width(8.dp))
            com.familyhealth.app.ui.settings.SettingsButton(container, com.familyhealth.app.ui.settings.LocalOpenSettings.current)
        }
        // Once per phone: offer the settings that keep family messages coming with the screen off.
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var intro by remember {
            mutableStateOf(!com.familyhealth.app.push.FamilyLink.introDone(ctx) && !com.familyhealth.app.push.FamilyLink.unrestricted(ctx))
        }
        var pushSheet by remember { mutableStateOf(false) }
        androidx.compose.animation.AnimatedVisibility(intro) {
            com.familyhealth.app.ui.settings.PushIntroBanner(
                onSetup = { pushSheet = true },
                onLater = { intro = false; com.familyhealth.app.push.FamilyLink.markIntroDone(ctx) },
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
            )
        }
        if (pushSheet) com.familyhealth.app.ui.settings.PushSetupSheet {
            pushSheet = false; intro = false; com.familyhealth.app.push.FamilyLink.markIntroDone(ctx)
        }
        // Swipe sideways between the chat and the shared space; the underline follows the finger.
        val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = tab) { 2 }
        val tabScope = androidx.compose.runtime.rememberCoroutineScope()
        LaunchedEffect(pager.settledPage) { tab = pager.settledPage }
        LaunchedEffect(tab) { if (pager.currentPage != tab && !pager.isScrollInProgress) pager.animateScrollToPage(tab) }
        TabSwitch(pager) { tabScope.launch { pager.animateScrollToPage(it, animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) } }
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            key = { it },
            modifier = Modifier.weight(1f),
        ) { t ->
            if (t == 0) ChatPane(container, family, contentPadding, jumpTo = jumpTo, onJumped = { jumpTo = null })
            else SpacePane(container, family, contentPadding)
        }
    }
    if (showInfo) FamilySheet(container, family) { showInfo = false }
    if (searching) ChatSearch(container, family, onPick = { searching = false; tab = 0; jumpTo = it.id }) { searching = false }
}

/** Two big text tabs with an underline that tracks the pager as you swipe. */
@Composable
private fun TabSwitch(pager: androidx.compose.foundation.pager.PagerState, onSelect: (Int) -> Unit) {
    val labels = listOf("家庭群", "群空间")
    val centers = remember { androidx.compose.runtime.mutableStateListOf(0f, 0f) }
    Box(Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            labels.forEachIndexed { i, label ->
                // 0 when this tab is fully selected, 1 when the pager is a whole page away.
                val away = { kotlin.math.abs(pager.currentPage + pager.currentPageOffsetFraction - i).coerceIn(0f, 1f) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .onGloballyPositioned { centers[i] = it.positionInParent().x + it.size.width / 2f }
                        .pressable(pressedScale = 0.92f) { onSelect(i) },
                ) {
                    Text(
                        label,
                        fontSize = 17.sp,
                        fontWeight = if (pager.targetPage == i) FontWeight.Bold else FontWeight.Normal,
                        color = Palette.Ink,
                        modifier = Modifier.graphicsLayer {
                            val a = away()
                            val s = 1f - 0.12f * a
                            scaleX = s; scaleY = s
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                            alpha = 1f - 0.5f * a
                        },
                    )
                    Spacer(Modifier.height(7.dp))
                }
            }
        }
        // The underline slides between the two labels with the page, stretching on the way.
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, labels.size - 1f)
            val i = pos.toInt().coerceAtMost(labels.size - 2)
            val f = pos - i
            val cx = centers[i] + (centers[i + 1] - centers[i]) * f
            val w = 18.dp.toPx() + 22.dp.toPx() * kotlin.math.sin(f * Math.PI).toFloat()
            drawRoundRect(
                Palette.Ink,
                topLeft = androidx.compose.ui.geometry.Offset(cx - w / 2, size.height - 3.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(w, 3.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            )
        }
    }
}
