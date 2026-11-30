package com.familyhealth.app.reminder

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.container
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.HealthyTheme
import kotlinx.coroutines.launch
import java.time.LocalTime

/** The full-screen "ringing" page for ring-mode reminders, shown over the lock screen. */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        val key = intent.getStringExtra(Reminders.EXTRA_KEY).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        val color = Color(intent.getIntExtra(EXTRA_COLOR, 0xFF111111.toInt()))
        val doneLabel = intent.getStringExtra(EXTRA_DONE)

        fun act(action: String) {
            container.scope.launch { Reminders.handle(applicationContext, key, action) }
            finish()
        }

        setContent {
            HealthyTheme {
                Ringing(
                    title, text, color, doneLabel,
                    onDone = { act(Reminders.ACTION_DONE) },
                    onSnooze = { act(Reminders.ACTION_SNOOZE) },
                    onStop = { act(Reminders.ACTION_STOP) },
                )
            }
        }
    }

    companion object {
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_COLOR = "color"
        private const val EXTRA_DONE = "done"

        fun intent(context: Context, a: Alert): Intent =
            Intent(context, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(Reminders.EXTRA_KEY, a.key)
                .putExtra(EXTRA_TITLE, a.title)
                .putExtra(EXTRA_TEXT, a.text)
                .putExtra(EXTRA_COLOR, a.color)
                .putExtra(EXTRA_DONE, a.doneLabel)
    }
}

@Composable
private fun Ringing(
    title: String,
    text: String,
    color: Color,
    doneLabel: String?,
    onDone: () -> Unit,
    onSnooze: () -> Unit,
    onStop: () -> Unit,
) {
    val t = rememberInfiniteTransition(label = "ring")
    val wave by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "wave")
    val shake by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(90, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "shake")
    val burst by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "burst")
    val now = LocalTime.now()

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.18f), Color.White, Color.White))),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        ) {
            Spacer(Modifier.height(48.dp))
            Text("%d:%02d".format(now.hour, now.minute), fontSize = 56.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111111))
            Spacer(Modifier.weight(1f))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(220.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    for (i in 0..2) {
                        val p = (wave + i / 3f) % 1f
                        drawCircle(color.copy(alpha = 0.35f * (1f - p)), radius = size.minDimension / 2 * (0.4f + 0.6f * p), style = Stroke(3.dp.toPx()))
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(104.dp)
                        .graphicsLayer {
                            // Shakes in short bursts, like a ringing bell.
                            rotationZ = if (burst < 0.35f) shake * 14f else 0f
                        }
                        .clip(CircleShape)
                        .background(color),
                ) { SvgIcon(IconPaths.BELL, Color.White, size = 48.dp, stroke = 2.2f) }
            }
            Spacer(Modifier.height(28.dp))
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111111), textAlign = TextAlign.Center)
            if (text.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(text, fontSize = 15.sp, color = Color(0xFF6B6B70), textAlign = TextAlign.Center)
            }
            Spacer(Modifier.weight(1f))
            if (doneLabel != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .pressable(pressedScale = 0.96f, onClick = onDone)
                        .clip(RoundedCornerShape(30.dp))
                        .background(color),
                ) { Text(doneLabel, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(12.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("稍后 10 分钟" to onSnooze, "关闭" to onStop).forEach { (label, click) ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .pressable(pressedScale = 0.96f, onClick = click)
                            .clip(RoundedCornerShape(27.dp))
                            .background(Color(0xFFF1F1F3)),
                    ) { Text(label, color = Color(0xFF111111), fontSize = 16.sp, fontWeight = FontWeight.Medium) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
