package com.familyhealth.app.update

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.Tuntun
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type

private val Peach = Color(0xFFFF8A5B)
private val Mint = Color(0xFF34C759)
private val CardTop = Brush.verticalGradient(listOf(Color(0xFFFFF1E6), Color(0xFFFFFFFF)))

/**
 * 「豚豚有新版本啦」: what is new, then download with progress, then the system installer.
 * Lives over every page; [AppUpdate.prompt] decides when it shows.
 */
@Composable
fun UpdateCard() {
    val context = LocalContext.current
    val show by AppUpdate.prompt.collectAsStateWithLifecycle()
    val state by AppUpdate.state.collectAsStateWithLifecycle()
    // Back from the 「安装未知应用」 page with the switch on: go straight to the installer.
    var waitingForPermission by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val s = AppUpdate.state.value
        if (waitingForPermission && s is AppUpdate.State.Ready && AppUpdate.canInstall(context)) {
            waitingForPermission = false
            AppUpdate.install(context, s.file)
        }
    }
    val visible = show && (state is AppUpdate.State.Available || state is AppUpdate.State.Downloading ||
        state is AppUpdate.State.Ready || (state is AppUpdate.State.Failed && (state as AppUpdate.State.Failed).release != null))
    if (visible) BackHandler { if (state is AppUpdate.State.Available) AppUpdate.later(context) else AppUpdate.dismiss() }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(tween(220)), exit = fadeOut(tween(180))) {
            Box(
                Modifier.fillMaxSize().background(Color(0x66000000)).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                ) { if (state is AppUpdate.State.Available) AppUpdate.later(context) else AppUpdate.dismiss() },
            )
        }
        AnimatedVisibility(
            visible,
            enter = scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.82f) + fadeIn(tween(160)),
            exit = scaleOut(tween(160), targetScale = 0.9f) + fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val release = when (val s = state) {
                is AppUpdate.State.Available -> s.release
                is AppUpdate.State.Downloading -> s.release
                is AppUpdate.State.Ready -> s.release
                is AppUpdate.State.Failed -> s.release
                else -> null
            } ?: return@AnimatedVisibility
            Box(Modifier.padding(horizontal = 28.dp).widthIn(max = 380.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(top = 58.dp)
                        .fillMaxWidth()
                        .shadow(24.dp, RoundedCornerShape(28.dp), ambientColor = Peach, spotColor = Peach.copy(alpha = 0.4f))
                        .clip(RoundedCornerShape(28.dp))
                        .background(CardTop)
                        .padding(start = 22.dp, end = 22.dp, top = 70.dp, bottom = 18.dp),
                ) {
                    Text(
                        when (state) {
                            is AppUpdate.State.Ready -> "新版本下载好啦"
                            is AppUpdate.State.Downloading -> "豚豚正在搬新家…"
                            else -> "豚豚有新版本啦"
                        },
                        style = Type.Title.copy(fontSize = 21.sp), textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "v${release.name}" + if (release.size > 0) " · ${"%.1f".format(release.size / 1_000_000f)} MB" else "",
                        style = Type.Small,
                    )
                    Spacer(Modifier.height(14.dp))
                    if (release.notes.isNotEmpty()) Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFFFFF7F0)).padding(14.dp),
                    ) {
                        Text("这次更新了", style = Type.Tiny.copy(fontWeight = FontWeight.SemiBold, color = Color(0xFFB4532A)))
                        release.notes.forEach { line ->
                            Row {
                                Box(Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(Peach))
                                Spacer(Modifier.width(9.dp))
                                Text(line, style = Type.Body.copy(fontSize = 14.sp, lineHeight = 20.sp))
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    AnimatedContent(
                        targetState = state::class,
                        transitionSpec = { (fadeIn(tween(200)) + slideInVertically { it / 4 }) togetherWith fadeOut(tween(120)) },
                        label = "update-stage",
                    ) { _ ->
                        when (val s = state) {
                            is AppUpdate.State.Downloading -> Downloading(s.progress, onHide = { AppUpdate.dismiss() })
                            is AppUpdate.State.Ready -> ReadyToInstall(
                                canInstall = AppUpdate.canInstall(context),
                                onInstall = {
                                    if (AppUpdate.canInstall(context)) AppUpdate.install(context, s.file)
                                    else { waitingForPermission = true; AppUpdate.openInstallPermission(context) }
                                },
                                onLater = { AppUpdate.dismiss() },
                            )
                            is AppUpdate.State.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(s.message, style = Type.Small.copy(color = Palette.Danger), textAlign = TextAlign.Center)
                                Spacer(Modifier.height(10.dp))
                                Buttons("继续下载", "稍后再说", { AppUpdate.download(context, release) }, { AppUpdate.dismiss() })
                            }
                            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Buttons("现在更新", "稍后再说", { AppUpdate.download(context, release) }, { AppUpdate.later(context) })
                                Spacer(Modifier.height(8.dp))
                                Text("打卡、聊天和设置都会保留", style = Type.Tiny.copy(color = Palette.Faint))
                            }
                        }
                    }
                }
                Tuntun(
                    when (state) {
                        is AppUpdate.State.Ready -> Pose.Cheer
                        is AppUpdate.State.Downloading -> Pose.Exercise
                        else -> Pose.Hello
                    },
                    120.dp,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }
}

@Composable
private fun Buttons(primary: String, secondary: String, onPrimary: () -> Unit, onSecondary: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            primary, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .pressable(pressedScale = 0.97f, onClick = onPrimary)
                .clip(RoundedCornerShape(16.dp))
                .background(Palette.Ink)
                .padding(vertical = 14.dp),
        )
        Text(
            secondary, style = Type.Label.copy(color = Palette.Muted, fontWeight = FontWeight.Medium), textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.97f, onClick = onSecondary).padding(vertical = 12.dp),
        )
    }
}

@Composable
private fun Downloading(progress: Float, onHide: () -> Unit) {
    val shown by animateFloatAsState(progress, tween(250), label = "progress")
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(Palette.Track)) {
            Box(
                Modifier.fillMaxWidth(shown.coerceAtLeast(0.03f)).height(14.dp).clip(RoundedCornerShape(7.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFFFFB37A), Peach))),
            )
            // 豚豚's little sprout rides the tip of the bar.
            Box(
                Modifier
                    .fillMaxWidth(shown.coerceAtLeast(0.03f))
                    .height(14.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(Modifier.offset(x = (-3).dp).size(8.dp).clip(CircleShape).background(Color.White))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${(shown * 100).toInt()}%", style = Type.Label.copy(color = Peach, fontSize = 17.sp))
            Spacer(Modifier.width(8.dp))
            Text("下载中，别关网络哦", style = Type.Small)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "先去忙别的", style = Type.Label.copy(color = Palette.Muted, fontWeight = FontWeight.Medium), textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.97f, onClick = onHide).padding(vertical = 10.dp),
        )
    }
}

@Composable
private fun ReadyToInstall(canInstall: Boolean, onInstall: () -> Unit, onLater: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        if (!canInstall) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFE6F8EA)).padding(12.dp),
            ) {
                Text("1", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.size(20.dp).clip(CircleShape).background(Mint).padding(top = 1.dp))
                Spacer(Modifier.width(8.dp))
                Text("第一次更新：点下面的按钮，打开「允许安装应用」的开关，再按返回键回来。", style = Type.Small.copy(color = Color(0xFF1E7F3A)))
            }
            Spacer(Modifier.height(12.dp))
        } else {
            Text("系统会问一句「是否安装」，点「安装」就好", style = Type.Small, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
        }
        Buttons(if (canInstall) "安装" else "去允许安装", "等会儿再装", onInstall, onLater)
    }
}
