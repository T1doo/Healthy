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
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.graphics.RectangleShape
import com.familyhealth.app.ui.components.Motion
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
    Tab("notes", "笔记", IconPaths.BOOK),
    Tab("family", "家庭", IconPaths.FAMILY),
)

class MainActivity : ComponentActivity() {

    /** A page to open when a notification launched the app, like the daily summary. */
    private val openRoute = mutableStateOf<String?>(null)

    override fun onStart() {
        // Before super: the chat reacts to ON_START by marking messages read, which it only does in the foreground.
        com.familyhealth.app.ui.family.ChatWatch.foreground = true
        super.onStart()
        com.familyhealth.app.ui.family.ChatWatch.clearNotification(this)
        com.familyhealth.app.ui.family.CheerWatch.clearNotification(this)
        // A foreground service may only be started while the app is visible; retry on every open.
        com.familyhealth.app.push.FamilyLink.sync(this)
    }

    override fun onStop() {
        com.familyhealth.app.ui.family.ChatWatch.foreground = false
        super.onStop()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        openRoute.value = routeOf(intent)
    }

    /** A notification's page, or a family poster's link (tuntun://share/<token>). */
    private fun routeOf(intent: android.content.Intent?): String? =
        com.familyhealth.app.share.ShareLink.tokenFrom(intent?.data)?.let { "view/$it" }
            ?: intent?.getStringExtra(com.familyhealth.app.reminder.Briefing.EXTRA_OPEN)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE),
        )
        super.onCreate(savedInstanceState)

        val container = (application as HealthyApp).container
        openRoute.value = routeOf(intent)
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

/** Shows the permission page once, unless everything reminders need is already allowed. */
private suspend fun askPermissionsOnce(container: AppContainer, context: android.content.Context, show: () -> Unit) {
    if (container.settings.permissionsAsked()) return
    if (com.familyhealth.app.reminder.Permissions.notifications(context) && Reminders.canScheduleExact(context)) container.settings.markPermissionsAsked()
    else show()
}

@Composable
private fun App(container: AppContainer, openRoute: androidx.compose.runtime.MutableState<String?>) {
    val nav = rememberNavController()
    val context = LocalContext.current
    // First launch: the welcome letter, then the one-time permission page.
    LaunchedEffect(Unit) {
        com.familyhealth.app.data.Upgrades.run(container)
        if (!com.familyhealth.app.ui.guide.Guide.seen(context)) {
            nav.navigate("guide")
            com.familyhealth.app.ui.guide.Guide.markSeen(context)
        } else askPermissionsOnce(container, context) { nav.navigate("perms") }
    }
    // My own avatar is known before the family list loads.
    val session by container.cloud.session.collectAsStateWithLifecycle()
    val mySettings by container.settings.settings.collectAsStateWithLifecycle(null)
    LaunchedEffect(session?.userId, mySettings?.avatar) {
        val uid = session?.userId ?: return@LaunchedEffect
        val spec = mySettings?.avatar ?: return@LaunchedEffect
        if (spec.isNotEmpty()) com.familyhealth.app.ui.components.Avatars.put(uid, spec)
    }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "today"
    val showBar = route in tabs.map { it.route }
    val barHeight = 58.dp
    val density = LocalDensity.current
    val navInset = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val scope = rememberCoroutineScope()
    var add by remember { mutableStateOf<AddRequest?>(null) }
    var menu by remember { mutableStateOf(false) }
    var hello by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        delay(1400)
        hello = com.familyhealth.app.ui.components.tuntunHello()
        delay(4200)
        hello = null
    }

    fun openAdd(kind: String?, date: LocalDate) { add = AddRequest(date, kind) }
    fun openTuntun(quick: String? = null) {
        hello = null
        nav.navigate(if (quick == null) "assistant" else "assistant?quick=$quick") { launchSingleTop = true }
    }

    LaunchedEffect(openRoute.value) {
        val r = openRoute.value ?: return@LaunchedEffect
        openRoute.value = null
        when (r) {
            // Shortcuts used by the screenshot run in CI.
            "menu" -> menu = true
            "family", "calendar", "notes", "today" -> nav.navigateTab(r)
            "todo" -> nav.navigateTab("notes")
            "me" -> nav.navigate("settings")
            else -> nav.navigate(r) { launchSingleTop = true }
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        com.familyhealth.app.ui.settings.LocalOpenSettings provides { nav.navigate("settings") { launchSingleTop = true } },
    ) {
    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
        val padding = PaddingValues(bottom = barHeight + navInset)
        NavHost(
            navController = nav,
            startDestination = "today",
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            // Tabs slide toward the side of the tab you picked. Opening a page drifts the one
            // below a little to the left (parallax); 豚豚's chat grows out of its own button instead.
            enterTransition = { tabStep()?.let { slideInHorizontally(tween(320, easing = Motion.Emphasized)) { w -> it * w / 7 } + fadeIn(tween(220, 40)) } ?: fadeIn(tween(220)) },
            exitTransition = {
                tabStep()?.let { slideOutHorizontally(tween(320, easing = Motion.Emphasized)) { w -> -it * w / 7 } + fadeOut(tween(150)) }
                    ?: if (targetState.isAssistant()) fadeOut(tween(200)) else underExit()
            },
            // Going back to 今天 from another tab counts as a "pop" for the navigator, so tabs are checked here too.
            popEnterTransition = {
                tabStep()?.let { slideInHorizontally(tween(320, easing = Motion.Emphasized)) { w -> it * w / 7 } + fadeIn(tween(220, 40)) }
                    ?: if (initialState.isAssistant()) fadeIn(tween(200)) else underPopEnter()
            },
            popExitTransition = {
                tabStep()?.let { slideOutHorizontally(tween(320, easing = Motion.Emphasized)) { w -> -it * w / 7 } + fadeOut(tween(150)) }
                    ?: fadeOut(tween(150))
            },
        ) {
            composable("today") {
                TodayScreen(
                    container, padding,
                    onOpenWater = { nav.navigate("water") },
                    onOpenMe = { nav.navigate("settings") },
                    onOpenAssistant = { openTuntun() },
                    onShare = { nav.navigate("share/$it") { launchSingleTop = true } },
                    onOpenHabits = { nav.navigate("habits") },
                    onAdd = ::openAdd,
                    onEditEntry = { add = AddRequest(it.localDate ?: LocalDate.now(), it.kind, it) },
                    onOpenFamily = { nav.navigateTab("family") },
                    onOpenTodos = { nav.navigateTab("notes") },
                    onOpenTuntun = { openTuntun(it) },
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
                FamilyScreen(container, padding, onLogin = { nav.navigate("login") })
            }
            composable("notes") {
                com.familyhealth.app.ui.notes.NotebookScreen(
                    container, padding,
                    onEdit = { add = AddRequest(it.localDate ?: LocalDate.now(), it.kind, it) },
                    onAdd = { kind, date -> openAdd(kind, date) },
                    onTuntun = { openTuntun(it) },
                )
            }
            if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                // Debug builds only: sample chats for the screenshot run.
                composable("cheerdemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.family.CheerPreview() } }
                composable("cheersheetdemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.family.CheerSheetPreview() } }
                composable("chatdemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.family.ChatPreview(container) } }
                composable("summarydemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.family.SummaryPreview() } }
                composable("tuntundemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.assistant.TuntunDemo(container, memory = false) {} } }
                composable("saydemo") {
                    val demo = com.familyhealth.app.data.AssistantMessage(
                        role = "assistant", content = "记下啦！米饭配青菜很清爽，要是再加点鸡蛋或豆腐，蛋白质就更够了 👍",
                        actions = org.json.JSONArray().put(
                            org.json.JSONObject().put("type", "checkin").put("habit_id", "lunch").put("name", "午饭").put("category", "meal")
                                .put("foods", org.json.JSONArray().put("米饭").put("青菜")).put("state", "done").put("auto", true)
                                .put("undo", org.json.JSONObject().put("kind", "none")),
                        ).put(
                            org.json.JSONObject().put("type", "water").put("ml", 250).put("state", "done").put("auto", true)
                                .put("undo", org.json.JSONObject().put("kind", "none")),
                        ).toString(),
                    )
                    androidx.compose.runtime.CompositionLocalProvider(com.familyhealth.app.ui.today.LocalSayPreview provides demo) {
                        TodayScreen(container, padding, onOpenWater = {}, onOpenMe = {}, onOpenAssistant = {}, onOpenHabits = {}, onAdd = { _, _ -> }, onEditEntry = {})
                    }
                }
                composable("caredemo") {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    LaunchedEffect(Unit) {
                        com.familyhealth.app.reminder.Care.notify(ctx, com.familyhealth.app.reminder.Care.Slot.Water, "今天喝水有点少", "到下午三点半才喝了 400 ml，离 1500 ml 还差不少。先倒一杯温水放手边吧 💧")
                    }
                    Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.assistant.AssistantScreen(container, onBack = {}) }
                }
                composable("pushdemo") {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    LaunchedEffect(Unit) {
                        // Also start the real background service and watchdog, so CI can check they run and survive deep sleep.
                        runCatching { androidx.core.content.ContextCompat.startForegroundService(ctx, android.content.Intent(ctx, com.familyhealth.app.push.FamilyLinkService::class.java)) }
                        com.familyhealth.app.push.FamilyLink.scheduleWatchdog(ctx)
                        com.familyhealth.app.ui.family.ChatWatch.demoNotify(ctx)
                    }
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        com.familyhealth.app.ui.settings.PushIntroBanner({}, {}, Modifier.padding(16.dp))
                        Box(Modifier.weight(1f)) { com.familyhealth.app.ui.family.ChatPreview(container) }
                    }
                }
                composable("mentiondemo/{step}") { back ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        com.familyhealth.app.ui.family.ChatPreview(container, mention = back.arguments?.getString("step")?.toIntOrNull() ?: 1)
                    }
                }
                composable("pushsheetdemo") {
                    Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.family.ChatPreview(container) }
                    com.familyhealth.app.ui.settings.PushSetupSheet {}
                }
                composable("pushcarddemo") {
                    Column(Modifier.fillMaxSize().background(com.familyhealth.app.ui.theme.Palette.Bg).padding(padding).padding(16.dp)) {
                        com.familyhealth.app.ui.settings.FamilyPushCard()
                    }
                }
                composable("memorydemo") { Box(Modifier.fillMaxSize().padding(padding)) { com.familyhealth.app.ui.assistant.TuntunDemo(container, memory = true) {} } }
                composable("posterfull/{kind}") { back -> com.familyhealth.app.share.PosterFull(container, back.arguments?.getString("kind") ?: "day") }
                pushed("posterdemo/{kind}") { back -> com.familyhealth.app.share.ShareScreen(container, back.arguments?.getString("kind") ?: "day", onBack = { nav.popBackStack() }, demo = true) }
                pushed("viewdemo/{kind}") { back -> com.familyhealth.app.share.ShareViewScreen(container, "demo", { nav.popBackStack() }, {}, {}, demo = back.arguments?.getString("kind")) }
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
            // 豚豚 grows out of the button in the middle of the bar.
            composable(
                "assistant?quick={quick}",
                arguments = listOf(androidx.navigation.navArgument("quick") { nullable = true; defaultValue = null }),
                enterTransition = {
                    scaleIn(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.2f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)) +
                        fadeIn(tween(180))
                },
                exitTransition = { fadeOut(tween(160)) },
                popEnterTransition = { fadeIn(tween(200)) },
                popExitTransition = {
                    scaleOut(tween(220), targetScale = 0.2f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)) + fadeOut(tween(200))
                },
            ) { back ->
                AssistantScreen(container, onBack = { nav.popBackStack() }, quick = back.arguments?.getString("quick"))
            }
            pushed("settings") {
                com.familyhealth.app.ui.settings.SettingsScreen(
                    container,
                    onBack = { nav.popBackStack() },
                    onOpen = { nav.navigate(it) { launchSingleTop = true } },
                    onLogin = { nav.navigate("login") },
                )
            }
            pushed("settings/{page}") { back ->
                val page = back.arguments?.getString("page") ?: "display"
                if (page == "reminders") com.familyhealth.app.ui.settings.RemindersScreen(
                    container, onBack = { nav.popBackStack() },
                    onOpenPermissions = { nav.navigate("settings/permissions") },
                )
                else com.familyhealth.app.ui.settings.SettingsPage(container, page, onBack = { nav.popBackStack() })
            }
            pushed("share/{kind}") { back ->
                com.familyhealth.app.share.ShareScreen(container, back.arguments?.getString("kind") ?: "day", onBack = { nav.popBackStack() })
            }
            pushed("view/{token}") { back ->
                com.familyhealth.app.share.ShareViewScreen(
                    container, back.arguments?.getString("token").orEmpty(),
                    onBack = { if (!nav.popBackStack()) nav.navigateTab("today") },
                    onLogin = { nav.navigate("login") },
                    onOpenFamily = { nav.navigateTab("family") },
                )
            }
            pushed("guide") {
                com.familyhealth.app.ui.guide.GuideScreen(onDone = {
                    com.familyhealth.app.ui.guide.Guide.markSeen(context)
                    nav.popBackStack()
                    scope.launch { askPermissionsOnce(container, context) { nav.navigate("perms") } }
                })
            }
            pushed("perms") {
                com.familyhealth.app.ui.settings.PermissionWelcome(onDone = {
                    scope.launch {
                        container.settings.markPermissionsAsked()
                        Reminders.rescheduleAll(context.applicationContext)
                    }
                    nav.popBackStack()
                })
            }
        }

        val barOffset by animateDpAsState(
            if (showBar) 0.dp else barHeight + navInset + 60.dp,
            spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
            label = "bar",
        )
        BottomBar(
            route = route,
            onSelect = { nav.navigateTab(it) },
            onTuntun = { openTuntun() },
            onMenu = { menu = true },
            bubble = hello,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { translationY = barOffset.toPx() },
            height = barHeight,
        )
        com.familyhealth.app.ui.components.TuntunMenu(
            visible = menu && showBar,
            bottomOffset = barHeight + navInset + 14.dp,
            onPick = { s ->
                menu = false
                when (s.id) {
                    "photo" -> openTuntun("photo")
                    "diary" -> openTuntun("diary")
                    "todo" -> openAdd(com.familyhealth.app.data.Entry.TODO, LocalDate.now())
                    else -> nav.navigate("habit/new")
                }
            },
            onDismiss = { menu = false },
        )
    }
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
                openTuntun()
            },
        )
    }
}

/**
 * A page that slides in from the right over the tabs, the page below drifting left behind it.
 * Going back runs the same motion in reverse; with gesture navigation on Android 14+ it
 * follows the finger (predictive back), so you can peek at the page below and let go.
 */
private fun androidx.navigation.NavGraphBuilder.pushed(
    route: String,
    content: @Composable (androidx.navigation.NavBackStackEntry) -> Unit,
) = composable(
    route,
    enterTransition = { slideInHorizontally(tween(360, easing = Motion.Emphasized)) { it } },
    exitTransition = { if (targetState.isAssistant()) fadeOut(tween(200)) else underExit() },
    popEnterTransition = { if (initialState.isAssistant()) fadeIn(tween(200)) else underPopEnter() },
    popExitTransition = { slideOutHorizontally(tween(320, easing = Motion.Follow)) { it } },
) { back ->
    // An opaque page with a soft left edge, so it reads as a sheet of paper sliding over the one below.
    Box(Modifier.fillMaxSize().shadow(18.dp, RectangleShape, clip = false).background(Palette.Bg)) { content(back) }
}

private val tabRoutes = tabs.map { it.route }

private fun androidx.navigation.NavBackStackEntry.isAssistant() = destination.route?.startsWith("assistant") == true

/** The page underneath when another slides in over it: it drifts a quarter to the left. */
private fun underExit() = slideOutHorizontally(tween(360, easing = Motion.Emphasized)) { -it / 4 }

/** ...and drifts back when the page on top is closed, at the same pace as the one leaving. */
private fun underPopEnter() = slideInHorizontally(tween(320, easing = Motion.Follow)) { -it / 4 }

/** +1 when moving to a tab further right, -1 further left, null when this is not a tab switch. */
private fun androidx.compose.animation.AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.tabStep(): Int? {
    val from = tabRoutes.indexOf(initialState.destination.route)
    val to = tabRoutes.indexOf(targetState.destination.route)
    return if (from >= 0 && to >= 0 && from != to) (if (to > from) 1 else -1) else null
}

private fun NavController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(
    route: String,
    onSelect: (String) -> Unit,
    onTuntun: () -> Unit,
    onMenu: () -> Unit,
    bubble: String?,
    modifier: Modifier,
    height: Dp,
) {
    val unread by com.familyhealth.app.ui.family.ChatWatch.unread.collectAsStateWithLifecycle()
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color.White.copy(alpha = 0.97f))) {
            HorizontalDivider(color = Palette.Hairline, thickness = 0.5.dp)
            Box(Modifier.fillMaxWidth().height(height)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    tabs.take(2).forEach { TabItem(it, it.route == route, onSelect) }
                    Spacer(Modifier.weight(1f))
                    tabs.drop(2).forEach { TabItem(it, it.route == route, onSelect, badge = if (it.route == "family") unread else 0) }
                }
                TabIndicator(tabRoutes.indexOf(route), Modifier.align(Alignment.BottomStart).padding(bottom = 4.dp))
            }
            Spacer(Modifier.navigationBarsPadding())
        }
        // 豚豚 sits on top of the bar, half above it.
        com.familyhealth.app.ui.components.TuntunButton(
            onOpen = onTuntun,
            onLongPress = onMenu,
            bubble = bubble,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = (-22).dp),
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(tab: Tab, selected: Boolean, onSelect: (String) -> Unit, badge: Int = 0) {
    val color by animateColorAsState(if (selected) Palette.Ink else Palette.Faint, label = "tab")
    val lift by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium), label = "lift")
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
        Spacer(Modifier.height(5.dp))
    }
}

/**
 * One small bar under the selected tab that travels to the next one. Its front edge leads and
 * its back edge catches up, so it stretches like a drop of ink on the way and settles round.
 */
@Composable
private fun TabIndicator(index: Int, modifier: Modifier) {
    // Five equal slots: two tabs, 豚豚 in the middle, two tabs.
    val slot = if (index < 0) -1 else if (index < 2) index else index + 1
    val front = remember { androidx.compose.animation.core.Animatable(slot.coerceAtLeast(0).toFloat()) }
    val back = remember { androidx.compose.animation.core.Animatable(slot.coerceAtLeast(0).toFloat()) }
    val shown by animateFloatAsState(if (slot >= 0) 1f else 0f, tween(180), label = "indicatorAlpha")
    LaunchedEffect(slot) {
        if (slot < 0) return@LaunchedEffect
        val to = slot.toFloat()
        launch { front.animateTo(to, spring(dampingRatio = 0.72f, stiffness = 900f)) }
        launch { back.animateTo(to, spring(dampingRatio = 0.85f, stiffness = 260f)) }
    }
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(3.dp)) {
        val slotW = size.width / 5f
        val half = 9.dp.toPx()
        val a = slotW * (minOf(front.value, back.value) + 0.5f) - half
        val b = slotW * (maxOf(front.value, back.value) + 0.5f) + half
        drawRoundRect(
            Palette.Ink.copy(alpha = shown),
            topLeft = androidx.compose.ui.geometry.Offset(a, 0f),
            size = androidx.compose.ui.geometry.Size(b - a, size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
        )
    }
}
