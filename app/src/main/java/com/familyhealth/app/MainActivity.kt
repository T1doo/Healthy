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
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.add.AddRequest
import com.familyhealth.app.ui.add.AddSheet
import com.familyhealth.app.ui.assistant.AssistantScreen
import com.familyhealth.app.ui.calendar.CalendarScreen
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.family.FamilyScreen
import com.familyhealth.app.ui.habits.HabitEditorScreen
import com.familyhealth.app.ui.habits.HabitListScreen
import com.familyhealth.app.ui.me.MeScreen
import com.familyhealth.app.ui.records.RecordsScreen
import com.familyhealth.app.ui.theme.HealthyTheme
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.today.TodayScreen
import com.familyhealth.app.ui.water.WaterScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

private data class Tab(val route: String, val label: String, val icon: String)

private val tabs = listOf(
    Tab("today", "今天", IconPaths.TODAY),
    Tab("calendar", "日历", IconPaths.CALENDAR),
    Tab("todo", "待办", IconPaths.TODO),
    Tab("family", "我的", IconPaths.FAMILY),
)

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** A page to open when a notification launched the app, like the daily summary. */
    private val openRoute = mutableStateOf<String?>(null)

    override fun onStart() {
        super.onStart()
        com.familyhealth.app.ui.family.ChatWatch.foreground = true
        com.familyhealth.app.ui.family.ChatWatch.clearNotification(this)
    }

    override fun onStop() {
        com.familyhealth.app.ui.family.ChatWatch.foreground = false
        super.onStop()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        openRoute.value = intent.getStringExtra(com.familyhealth.app.reminder.Briefing.EXTRA_OPEN)
    }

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
        openRoute.value = intent?.getStringExtra(com.familyhealth.app.reminder.Briefing.EXTRA_OPEN)
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(null)
            val habits by container.plan.allHabits.collectAsStateWithLifecycle(null)
            val today = LocalDate.now()
            val upcoming by remember(today) { container.plan.entries(today, today.plusDays(120)) }.collectAsStateWithLifecycle(null)
            // Any change to items, times or reminders re-plans every alarm.
            LaunchedEffect(habits, upcoming) {
                if (habits == null) return@LaunchedEffect
                delay(400)
                Reminders.rescheduleAll(applicationContext)
            }
            HealthyTheme(fontScale = settings?.fontSize?.scale ?: 1f) {
                if (settings != null) App(container, openRoute)
                else Box(Modifier.fillMaxSize().background(Palette.Bg))
            }
        }
    }
}

@Composable
private fun App(container: AppContainer, openRoute: androidx.compose.runtime.MutableState<String?>) {
    val nav = rememberNavController()
    val context = LocalContext.current
    /** Which half of the 我的 tab is showing: 0 family, 1 me. */
    val mineSection = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    // First launch: open the welcome letter once.
    LaunchedEffect(Unit) {
        if (!com.familyhealth.app.ui.guide.Guide.seen(context)) {
            nav.navigate("guide")
            com.familyhealth.app.ui.guide.Guide.markSeen(context)
        }
    }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "today"
    val showBar = route in tabs.map { it.route }
    val barHeight = 58.dp
    val density = LocalDensity.current
    val navInset = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val scope = rememberCoroutineScope()
    var add by remember { mutableStateOf<AddRequest?>(null) }

    fun openAdd(kind: String?, date: LocalDate) { add = AddRequest(date, kind) }

    LaunchedEffect(openRoute.value) {
        val r = openRoute.value ?: return@LaunchedEffect
        openRoute.value = null
        when (r) {
            // Shortcuts used by the screenshot run in CI.
            "add" -> openAdd(null, LocalDate.now())
            "me" -> { mineSection.intValue = 1; nav.navigateTab("family") }
            "family", "calendar", "todo" -> { mineSection.intValue = 0; nav.navigateTab(r) }
            else -> nav.navigate(r) { launchSingleTop = true }
        }
    }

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
                    onOpenMe = { mineSection.intValue = 1; nav.navigateTab("family") },
                    onOpenAssistant = { nav.navigate("assistant") },
                    onOpenHabits = { nav.navigate("habits") },
                    onAdd = ::openAdd,
                    onEditEntry = { add = AddRequest(it.localDate ?: LocalDate.now(), it.kind, it) },
                    onOpenFamily = { nav.navigateTab("family") },
                    onOpenTodos = { nav.navigateTab("todo") },
                )
            }
            composable("calendar") {
                CalendarScreen(
                    container, padding,
                    onOpenStats = { nav.navigate("stats") },
                    onAdd = ::openAdd,
                    onEditEntry = { add = AddRequest(it.localDate ?: LocalDate.now(), it.kind, it) },
                )
            }
            composable("family") {
                // One tab for the family and for me: switch between them at the top.
                Column(Modifier.fillMaxSize()) {
                    com.familyhealth.app.ui.components.Segmented(
                        listOf("家庭", "我"), mineSection.intValue, { mineSection.intValue = it },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).fillMaxWidth(),
                        height = 38.dp,
                    )
                    androidx.compose.animation.AnimatedContent(
                        mineSection.intValue,
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(tween(260)) { it / 6 * dir } + fadeIn(tween(220))) togetherWith fadeOut(tween(140))
                        },
                        label = "mine",
                        modifier = Modifier.weight(1f),
                    ) { sec ->
                        if (sec == 0) FamilyScreen(container, padding, onLogin = { nav.navigate("login") })
                        else MeScreen(
                            container, padding,
                            onOpenHabits = { nav.navigate("habits") },
                            onOpenStats = { nav.navigate("stats") },
                            onOpenAssistant = { nav.navigate("assistant") },
                            onLogin = { nav.navigate("login") },
                            onOpenGuide = { nav.navigate("guide") },
                            onOpenPage = { nav.navigate("me/$it") },
                            showTitle = false,
                        )
                    }
                }
            }
            composable("todo") {
                com.familyhealth.app.ui.todo.TodoScreen(
                    container, padding,
                    onEdit = { add = AddRequest(it.localDate ?: LocalDate.now(), it.kind, it) },
                    onAdd = { openAdd(com.familyhealth.app.data.Entry.TODO, LocalDate.now()) },
                )
            }
            if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                // Debug builds only: a sample chat for the screenshot run.
                composable("chatdemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.family.ChatPreview(container) } }
                composable("tuntundemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.assistant.TuntunDemo(container, memory = false) {} } }
                composable("memorydemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.assistant.TuntunDemo(container, memory = true) {} } }
            }
            pushed("login") {
                com.familyhealth.app.ui.account.LoginScreen(
                    container,
                    onBack = { nav.popBackStack() },
                    onDone = { nav.popBackStack(); nav.navigateTab("family") },
                )
            }
            pushed("water") { WaterScreen(container, onBack = { nav.popBackStack() }) }
            pushed("stats") {
                Column(Modifier.fillMaxSize().background(Palette.Bg)) {
                    com.familyhealth.app.ui.components.TopBar("统计", onBack = { nav.popBackStack() })
                    RecordsScreen(container, PaddingValues(0.dp), showTitle = false)
                }
            }
            pushed("habits") {
                HabitListScreen(
                    container,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("habit/$it") },
                    onOpenWater = { nav.navigate("water") },
                )
            }
            pushed("habit/{id}") { back ->
                HabitEditorScreen(container, back.arguments?.getString("id") ?: "new", onBack = { nav.popBackStack() })
            }
            pushed("assistant") { AssistantScreen(container, onBack = { nav.popBackStack() }) }
            pushed("me/{page}") { back ->
                com.familyhealth.app.ui.me.MeScreen(
                    container, PaddingValues(0.dp),
                    onOpenHabits = { nav.navigate("habits") },
                    onOpenStats = { nav.navigate("stats") },
                    onOpenAssistant = { nav.navigate("assistant") },
                    onLogin = { nav.navigate("login") },
                    page = back.arguments?.getString("page") ?: "display",
                    onBack = { nav.popBackStack() },
                )
            }
            pushed("guide") {
                com.familyhealth.app.ui.guide.GuideScreen(onDone = {
                    com.familyhealth.app.ui.guide.Guide.markSeen(context)
                    nav.popBackStack()
                })
            }
        }

        val barOffset by animateDpAsState(
            if (showBar) 0.dp else barHeight + navInset + 40.dp,
            spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
            label = "bar",
        )
        BottomBar(
            route = route,
            onSelect = { nav.navigateTab(it) },
            onAdd = { openAdd(null, LocalDate.now()) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { translationY = barOffset.toPx() },
            height = barHeight,
        )
    }

    add?.let { req ->
        AddSheet(
            request = req,
            onDismiss = { add = null },
            onSave = { e ->
                scope.launch { container.plan.saveEntry(e) }
                add = null
            },
            onDelete = { e ->
                scope.launch { container.plan.deleteEntry(e.id); Reminders.dismiss(context, "e:${e.id}") }
                add = null
            },
            onNewHabit = {
                add = null
                nav.navigate("habit/new")
            },
            onAssistant = {
                add = null
                nav.navigate("assistant")
            },
        )
    }
}

/** A page that slides in from the right over the tabs. */
private fun androidx.navigation.NavGraphBuilder.pushed(
    route: String,
    content: @Composable (androidx.navigation.NavBackStackEntry) -> Unit,
) = composable(
    route,
    enterTransition = { slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn() },
    exitTransition = { slideOutHorizontally(tween(260)) { -it / 4 } + fadeOut(tween(200)) },
    popEnterTransition = { slideInHorizontally(tween(260)) { -it / 4 } + fadeIn(tween(200)) },
    popExitTransition = { slideOutHorizontally(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)) { it } + fadeOut() },
) { back -> content(back) }

private fun NavController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(route: String, onSelect: (String) -> Unit, onAdd: () -> Unit, modifier: Modifier, height: Dp) {
    val unread by com.familyhealth.app.ui.family.ChatWatch.unread.collectAsStateWithLifecycle()
    Column(modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.97f))) {
        HorizontalDivider(color = Palette.Hairline, thickness = 0.5.dp)
        Row(
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(height),
        ) {
            tabs.take(2).forEach { TabItem(it, it.route == route, onSelect) }
            AddButton(onAdd)
            tabs.drop(2).forEach { TabItem(it, it.route == route, onSelect, badge = if (it.route == "family") unread else 0) }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(tab: Tab, selected: Boolean, onSelect: (String) -> Unit, badge: Int = 0) {
    val color by animateColorAsState(if (selected) Palette.Ink else Palette.Faint, label = "tab")
    val lift by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium), label = "lift")
    val pill by animateDpAsState(if (selected) 18.dp else 0.dp, spring(dampingRatio = 0.6f), label = "pill")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.weight(1f).pressable(pressedScale = 0.88f) { onSelect(tab.route) }.padding(vertical = 6.dp),
    ) {
        Box(
            Modifier.graphicsLayer {
                val s = 1f + 0.08f * lift
                scaleX = s; scaleY = s
                translationY = -2.dp.toPx() * lift
            },
        ) {
            SvgIcon(tab.icon, color, size = 22.dp, stroke = if (selected) 2.3f else 1.9f)
            // Unread family messages, like WeChat's red dot.
            if (badge > 0) Text(
                if (badge > 99) "99+" else badge.toString(),
                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 12.dp, y = (-6).dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Palette.Danger)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(tab.label, color = color, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        Spacer(Modifier.height(2.dp))
        Box(Modifier.width(pill).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Palette.Ink))
    }
}

/** The raised black "+" in the middle of the bar. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.AddButton(onAdd: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .pressable(pressedScale = 0.86f, onClick = onAdd)
                .shadow(8.dp, CircleShape, ambientColor = Palette.Ink, spotColor = Palette.Ink)
                .clip(CircleShape)
                .background(Palette.Ink),
        ) { SvgIcon(IconPaths.PLUS, Color.White, size = 24.dp, stroke = 2.6f) }
    }
}
