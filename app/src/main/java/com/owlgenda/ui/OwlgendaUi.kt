package com.owlgenda.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.owlgenda.OwlgendaApp
import com.owlgenda.Request
import com.owlgenda.data.Library
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Home("home", "Home", Icons.Home),
    Work("assignments", "Assignments", Icons.List),
    Calendar("calendar", "Calendar", Icons.Calendar),
    Subjects("subjects", "Subjects", Icons.Book),
}

@Composable
fun OwlgendaUi(app: OwlgendaApp, request: MutableStateFlow<Request?>) {
    val library by app.store.library.collectAsStateWithLifecycle()
    val device by app.device.state.collectAsStateWithLifecycle()
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val actions = remember { Actions(app, scope, messages) }
    OwlgendaTheme(device.theme) {
        CompositionLocalProvider(LocalActions provides actions) {
            Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
                when {
                    !library.loaded -> Unit
                    !device.welcomed -> WelcomeScreen { app.device.change { it.copy(welcomed = true) } }
                    else -> Shell(library, messages, request)
                }
                UpdateDialog(app.updater, device.welcomed)
            }
        }
    }
}

/** The menu sits below on phones, and at the side on tablets and phones held sideways. */
@Composable
private fun Shell(library: Library, messages: SnackbarHostState, request: MutableStateFlow<Request?>) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val tab = Tab.entries.find { it.route == route } ?: Tab.Calendar.takeIf { route == "day/{date}" }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    var shared by remember { mutableStateOf<Request.New?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = maxWidth >= 600.dp
        // On phones the green header reaches behind the status bar.
        val header = route == Tab.Home.route && !side
        StatusBarColour(darkBehind = header)
        Row {
            if (side && tab != null) SideMenu(tab, nav)
            Scaffold(
                Modifier.weight(1f), containerColor = palette.background,
                contentWindowInsets = WindowInsets.safeDrawing.only(if (header) WindowInsetsSides.Horizontal else WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                snackbarHost = { SnackbarHost(messages) },
                bottomBar = { if (!side && tab != null) BottomMenu(tab, nav) },
                floatingActionButton = {
                    if (tab != null && tab != Tab.Subjects) ExtendedFloatingActionButton(
                        { shared = null; nav.navigate(if (tab == Tab.Calendar && day != null) "edit/new?date=$day" else "edit/new") },
                        containerColor = palette.main, contentColor = palette.onMain, shape = RoundedCornerShape(18.dp),
                    ) { Icon(Icons.Add, null); Text("Add", Modifier.padding(start = 8.dp)) }
                },
            ) { padding ->
                Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                    Screens(nav, library, shared) { day = it }
                    // Below the screens, because they must exist before anything can be opened.
                    val wanted by request.collectAsStateWithLifecycle()
                    LaunchedEffect(wanted) {
                        when (val it = wanted) {
                            null -> return@LaunchedEffect
                            is Request.Open -> nav.navigate("work/${it.assignmentId}") { launchSingleTop = true }
                            is Request.New -> { shared = it; nav.navigate("edit/new") }
                        }
                        request.value = null
                    }
                }
            }
        }
    }
}

private fun NavHostController.openTab(tab: Tab) = navigate(tab.route) {
    popUpTo(Tab.Home.route) { saveState = true }
    launchSingleTop = true
    // Home is the bottom page. Restoring it would bring back the day that was just closed on top of it.
    restoreState = tab != Tab.Home
}

/** Four names share one row, so they stop growing before they get cut off. The icons and TalkBack still tell them apart. */
@Composable
private fun TabLabel(text: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_TAB_TEXT))) {
        Text(text, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall)
    }
}

private const val MAX_TAB_TEXT = 1.15f

@Composable
private fun BottomMenu(current: Tab, nav: NavHostController) = NavigationBar(containerColor = palette.card) {
    Tab.entries.forEach { tab ->
        NavigationBarItem(
            tab == current, { nav.openTab(tab) }, { Icon(tab.icon, null) }, label = { TabLabel(tab.label) },
            colors = NavigationBarItemDefaults.colors(indicatorColor = palette.tint, selectedIconColor = palette.text, selectedTextColor = palette.text),
        )
    }
}

@Composable
private fun SideMenu(current: Tab, nav: NavHostController) = NavigationRail(containerColor = palette.card, modifier = Modifier.fillMaxHeight()) {
    androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Tab.entries.forEach { tab ->
            NavigationRailItem(
                tab == current, { nav.openTab(tab) }, { Icon(tab.icon, null) }, Modifier.padding(vertical = 4.dp), label = { TabLabel(tab.label) },
                colors = NavigationRailItemDefaults.colors(indicatorColor = palette.tint, selectedIconColor = palette.text, selectedTextColor = palette.text),
            )
        }
    }
}

@Composable
fun StatusBarColour(darkBehind: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    val dark = palette.isDark
    LaunchedEffect(darkBehind, dark) {
        fun style(darkBar: Boolean) = if (darkBar) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        activity.enableEdgeToEdge(style(darkBehind || dark), style(dark))
    }
}

@Composable
private fun Screens(nav: NavHostController, library: Library, shared: Request.New?, onDay: (String) -> Unit) {
    val back: () -> Unit = { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    val go: (String) -> Unit = { target ->
        val tab = Tab.entries.find { it.route == target }
        if (tab != null) nav.openTab(tab) else nav.navigate(target) { launchSingleTop = true }
    }
    NavHost(nav, Tab.Home.route) {
        composable(Tab.Home.route) { HomeScreen(library, go) }
        composable(Tab.Work.route) { AssignmentsScreen(library, go) }
        composable(Tab.Calendar.route) { CalendarScreen(library, null, { onDay(it.toString()) }, go) }
        composable("day/{date}") { entry ->
            val date = LocalDate.parse(entry.arguments!!.getString("date")!!)
            CalendarScreen(library, date, { onDay(it.toString()) }, go)
        }
        composable(Tab.Subjects.route) { SubjectsScreen(library, go) }
        composable("work/{id}") { WorkScreen(it.arguments!!.getString("id")!!, library, back, go) }
        composable("edit/{id}?date={date}", listOf(androidx.navigation.navArgument("date") { nullable = true })) {
            EditScreen(library.assignment(it.arguments!!.getString("id")), shared, it.arguments!!.getString("date"), library, back)
        }
        composable("subject/{id}") { SubjectScreen(it.arguments!!.getString("id")!!, library, back, go) }
        composable("subject-edit/{id}") {
            SubjectEditScreen(it.arguments!!.getString("id")!!, library, back) { nav.popBackStack(Tab.Subjects.route, false) }
        }
        composable("stats") { StatsScreen(library, back) }
        composable("settings") { SettingsScreen(library, back, go) }
        composable("scale") { ScaleScreen(library, back) }
        composable("import") { ImportScreen(library, back) }
    }
}
