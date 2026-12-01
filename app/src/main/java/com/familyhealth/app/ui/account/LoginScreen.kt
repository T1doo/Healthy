package com.familyhealth.app.ui.account

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.family.FamilyOrbit
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch

/** Phone number + password sign-in and sign-up, no SMS code needed. */
@Composable
fun LoginScreen(container: AppContainer, onBack: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(0) } // 0 sign in, 1 sign up
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var busy by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    val digits = phone.filter(Char::isDigit)
    val phoneOk = digits.length == 11 && digits.startsWith("1")
    val ready = phoneOk && password.length >= 6 && (mode == 0 || name.isNotBlank())

    fun submit() {
        if (!ready || busy) return
        busy = true; error = null
        scope.launch {
            try {
                if (mode == 1) {
                    container.cloud.signUp(digits, password, name)
                    container.settings.setName(name)
                } else {
                    container.cloud.signIn(digits, password)
                    container.cloud.myName()?.takeIf { it.isNotBlank() }?.let { container.settings.setName(it) }
                }
                onDone()
            } catch (e: CloudException) {
                error = e.message
            } catch (e: Exception) {
                error = "出了点问题，稍后再试"
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Category.Water.tint, Palette.Bg, Palette.Bg))),
    ) {
        TopBar("", onBack)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp),
        ) {
            Box(Modifier.appear(0)) { com.familyhealth.app.ui.components.Tuntun(com.familyhealth.app.ui.components.Pose.Hello, 140.dp) }
            Spacer(Modifier.height(18.dp))
            Text("一家人的健康打卡", style = Type.Title, modifier = Modifier.appear(1))
            Spacer(Modifier.height(6.dp))
            Text(
                "登录后可以建家庭群，家人在自己手机上\n就能看到彼此的打卡、聊天、发照片",
                style = Type.Small, textAlign = TextAlign.Center, modifier = Modifier.appear(2),
            )
            Spacer(Modifier.height(26.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .appear(3)
                    .background(Color.White, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .padding(14.dp),
            ) {
                Segmented(listOf("登录", "注册"), mode, { mode = it; error = null }, height = 38.dp)
                AnimatedVisibility(mode == 1, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    InputBox(
                        name, { name = it }, "怎么称呼你（如：妈妈、小明）", maxLength = 20,
                        leading = { SvgIcon(IconPaths.ME, Palette.Faint, size = 18.dp) },
                    )
                }
                InputBox(
                    phone, { v -> phone = v.filter { it.isDigit() || it == ' ' }.take(13) }, "手机号",
                    keyboardType = KeyboardType.Phone, fontSize = 16,
                    leading = { SvgIcon(PHONE, Palette.Faint, size = 18.dp) },
                )
                InputBox(
                    password, { password = it }, if (mode == 1) "设置密码（至少 6 位）" else "密码",
                    keyboardType = KeyboardType.Password, password = !showPassword, maxLength = 64, fontSize = 16,
                    leading = { SvgIcon(LOCK, Palette.Faint, size = 18.dp) },
                    trailing = {
                        Box(Modifier.pressable { showPassword = !showPassword }.padding(2.dp)) {
                            SvgIcon(if (showPassword) EYE else EYE_OFF, Palette.Faint, size = 18.dp)
                        }
                    },
                )
                AnimatedVisibility(error != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Text(error.orEmpty(), color = Palette.Danger, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
                }
                PrimaryButton(
                    when {
                        busy -> "请稍候…"
                        mode == 1 -> "注册并登录"
                        else -> "登录"
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = ready && !busy,
                ) { submit() }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                if (mode == 1) "只需手机号和密码，不用验证码。\n密码请记好，家人之间也不要共用账号。"
                else "还没有账号？点上面的「注册」",
                style = Type.Tiny, textAlign = TextAlign.Center, color = Palette.Faint,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

private const val PHONE = "M8 2.5h8a1.5 1.5 0 0 1 1.5 1.5v16a1.5 1.5 0 0 1 -1.5 1.5H8A1.5 1.5 0 0 1 6.5 20V4A1.5 1.5 0 0 1 8 2.5zM11 18.5h2"
private const val LOCK = "M6.5 10.5h11a1.5 1.5 0 0 1 1.5 1.5v7a1.5 1.5 0 0 1 -1.5 1.5h-11A1.5 1.5 0 0 1 5 19v-7a1.5 1.5 0 0 1 1.5 -1.5zM8.5 10.5V7.5a3.5 3.5 0 0 1 7 0v3M12 14.5v2"
private const val EYE = "M2.5 12s3.5 -6.5 9.5 -6.5s9.5 6.5 9.5 6.5s-3.5 6.5 -9.5 6.5S2.5 12 2.5 12zM12 9a3 3 0 1 0 0 6a3 3 0 1 0 0 -6z"
private const val EYE_OFF = "M3 3l18 18M10.6 5.6c0.5 -0.1 0.9 -0.1 1.4 -0.1c6 0 9.5 6.5 9.5 6.5c-0.6 1.1 -1.4 2.2 -2.4 3.1M6.6 6.6C4.1 8.2 2.5 12 2.5 12s3.5 6.5 9.5 6.5c1.6 0 3 -0.4 4.3 -1.1M9.9 9.9a3 3 0 0 0 4.2 4.2"
