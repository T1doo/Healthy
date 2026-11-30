package com.familyhealth.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Settings
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.family.FamilyScreen
import com.familyhealth.app.ui.me.MeScreen
import com.familyhealth.app.ui.records.RecordsScreen
import com.familyhealth.app.ui.theme.HealthyTheme
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.today.TodayScreen
import com.familyhealth.app.ui.water.WaterScreen

private data class Tab(val route: String, val label: String, val icon: String)

private val tabs = listOf(
    Tab("today", "今天", IconPaths.TODAY),
    Tab("family", "家庭", IconPaths.FAMILY),
    Tab("records", "记录", IconPaths.CHART),
    Tab("me", "我的", IconPaths.ME),
)

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)

        val container = (application as HealthyApp).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(null)
            // Any change to switches or times re-plans every alarm.
            LaunchedEffect(settings?.enabledGroups, settings?.times) {
                if (settings != null) Reminders.rescheduleAll(applicationContext)
            }
            HealthyTheme(fontScale = (settings ?: Settings()).fontSize.scale) {
                if (settings != null) App(container)
                else Box(Modifier.fillMaxSize().background(Palette.Bg))
            }
        }
    }
}

@Composable
private fun App(container: AppContainer) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "today"
    val showBar = route in tabs.map { it.route }
    val barHeight = 56.dp
    val density = LocalDensity.current
    val navInset = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }

    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
        val padding = PaddingValues(bottom = barHeight + navInset)
        NavHost(
            navController = nav,
            startDestination = "today",
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            enterTransition = { fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.985f) },
            exitTransition = { fadeOut(tween(140)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(140)) },
        ) {
            composable("today") {
                TodayScreen(
                    container, padding,
                    onOpenWater = { nav.navigate("water") },
                    onOpenMe = { nav.navigateTab("me") },
                )
            }
            composable("family") { FamilyScreen(padding) }
            composable("records") { RecordsScreen(container, padding) }
            composable("me") { MeScreen(container, padding) }
            composable(
                "water",
                enterTransition = { slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn() },
                exitTransition = { fadeOut(tween(140)) },
                popEnterTransition = { fadeIn(tween(200)) },
                popExitTransition = { slideOutHorizontally(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)) { it } + fadeOut() },
            ) {
                WaterScreen(container, onBack = { nav.popBackStack() })
            }
        }

        val barOffset by animateDpAsState(
            if (showBar) 0.dp else barHeight + navInset + 8.dp,
            spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
            label = "bar",
        )
        BottomBar(
            route = route,
            onSelect = { nav.navigateTab(it) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { translationY = barOffset.toPx() },
            height = barHeight,
        )
    }
}

private fun androidx.navigation.NavController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(route: String, onSelect: (String) -> Unit, modifier: Modifier, height: androidx.compose.ui.unit.Dp) {
    Column(modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.97f))) {
        HorizontalDivider(color = Palette.Hairline, thickness = 0.5.dp)
        Row(
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(height),
        ) {
            tabs.forEach { tab ->
                val selected = tab.route == route
                val color by animateColorAsState(if (selected) Palette.Ink else Palette.Faint, label = "tab")
                val lift by animateFloatAsState(
                    if (selected) 1f else 0f,
                    spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
                    label = "lift",
                )
                val pill by animateDpAsState(if (selected) 18.dp else 0.dp, spring(dampingRatio = 0.6f), label = "pill")
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .pressable(pressedScale = 0.88f) { onSelect(tab.route) }
                        .padding(vertical = 6.dp),
                ) {
                    Box(
                        Modifier.graphicsLayer {
                            val s = 1f + 0.08f * lift
                            scaleX = s; scaleY = s
                            translationY = -2.dp.toPx() * lift
                        },
                    ) { SvgIcon(tab.icon, color, size = 22.dp, stroke = if (selected) 2.3f else 1.9f) }
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, color = color, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                    Spacer(Modifier.height(2.dp))
                    Box(Modifier.width(pill).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Palette.Ink))
                }
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}
