package com.robert4lyf.hypershop.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.robert4lyf.hypershop.BuildConfig
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.di.ShareOutcome
import com.robert4lyf.hypershop.di.Startup
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.freezer.FreezerRoute
import com.robert4lyf.hypershop.ui.library.LibraryRoute
import com.robert4lyf.hypershop.ui.list.ListRoute
import com.robert4lyf.hypershop.ui.list.show
import com.robert4lyf.hypershop.ui.recipes.RecipesRoute
import com.robert4lyf.hypershop.ui.recipes.UsualRoute
import com.robert4lyf.hypershop.ui.review.ReviewRoute
import com.robert4lyf.hypershop.ui.settings.AislesRoute
import com.robert4lyf.hypershop.ui.settings.SettingsRoute
import com.robert4lyf.hypershop.ui.util.collectAlwaysOnMain
import com.robert4lyf.hypershop.ui.util.onMain
import com.robert4lyf.hypershop.ui.util.rememberMainScope
import com.robert4lyf.hypershop.ui.voicetest.VoiceTestRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Routes {
    const val LIST = "list"
    const val RECIPES = "recipes"
    const val SETTINGS = "settings"
    const val REVIEW = "review/{job}"
    const val DEBUG = "debug"
    const val LIBRARY = "library"
    const val AISLES = "aisles"

    /** Settings › Ingredients › Your usual foods: what is remembered for recipe nutrition. */
    const val USUAL = "usual"

    /** Settings › Health Connect: sharing logged meals (Stage 4C). */
    const val HEALTH = "health"
    const val FREEZER = "freezer"

    /** The meal log (Stage 4B): what was logged as eaten, a day at a time. */
    const val MEALS = "meals"
    const val VOICE_TEST = "voice-test"

    fun review(job: Long) = "review/$job"
}

/**
 * Step Z: the two main destinations (Step Q had three; Meals went). Settings is reached from the gear at the top of
 * each. A remembered destination that is not one of these (a "meals" from before) opens the list.
 */
internal val TABS = setOf(Routes.LIST, Routes.RECIPES)

internal data class Tab(
    val route: String,
    val label: String,
    val on: androidx.compose.ui.graphics.vector.ImageVector,
    val off: androidx.compose.ui.graphics.vector.ImageVector,
)

/**
 * The app's navigation: two tabs (the shopping list and the recipes behind it), Settings from a gear on each, and
 * the review screen opened by an import.
 */
@Composable
fun HyperShopApp(
    container: AppContainer,
    nav: NavHostController = rememberNavController(),
    debugScreen: (@Composable (AppContainer) -> Unit)? = null,
) {
    // Nothing that can read or write the list is composed until start-up has finished.
    val startup by container.startup.collectAlwaysOnMain()
    if (startup != Startup.Ready) {
        StartupScreen(
            startup,
            onRetry = { container.retryStartUp() },
            onKeep = { container.abandonStuckRestore() },
        )
        return
    }
    // Step Q: where to open, read before anything is drawn, so the app starts there rather than showing the list and
    // then moving: the main destination last left, the list on a first run, and the list when a widget or shortcut
    // request is waiting (it says where to go itself). Kept across a turn and a restart: read again there, it was the tab
    // last shown, not the one the restored back stack starts on, and the first tap on the other tab did nothing.
    var start by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        onMain {
            if (start in TABS) return@onMain
            val last = container.settings.lastTab.first()?.takeIf { it in TABS }
            start = if (container.entryRequests.replayCache.isNotEmpty()) Routes.LIST else last ?: Routes.LIST
        }
    }
    // A frame or two while the setting is read.
    val first = start?.takeIf { it in TABS } ?: return
    AppShell(container, nav, startRoute = first, debugScreen = debugScreen)
}

@Composable
private fun AppShell(
    container: AppContainer,
    nav: NavHostController,
    startRoute: String = Routes.LIST,
    debugScreen: (@Composable (AppContainer) -> Unit)?,
) {
    val snackbar = remember { SnackbarHostState() }
    val lift = remember { com.robert4lyf.hypershop.ui.common.SnackbarLift() }
    // The tab bar's height, for the snackbar's place over the keyboard.
    var tabsPx by remember { mutableIntStateOf(0) }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tabsShown = route == null || route in TABS
    val share by container.shares.collectAlwaysOnMain()
    LaunchedEffect(share) {
        onMain {
            val s = share ?: return@onMain
            when (s) {
                is ShareOutcome.Review -> container.queueReview(s.jobId)
                is ShareOutcome.NoLink -> show(container, snackbar, UiMessage("There was no link or ingredient list in what you shared"))
            }
            container.shareHandled(s)
        }
    }
    val storeChoices by container.shopStart.choices.collectAlwaysOnMain()
    val shopScope = rememberMainScope()
    if (storeChoices.isNotEmpty()) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { container.shopStart.choices.value = emptyList() },
            title = { Text("Which store are you shopping in?") },
            text = {
                androidx.compose.foundation.layout.Column {
                    storeChoices.forEach { store ->
                        androidx.compose.material3.TextButton(
                            onClick = { shopScope.launch { container.shopStart.start(store.id) } },
                        ) { Text(store.name) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { container.shopStart.choices.value = emptyList() },
                ) { Text("Cancel") }
            },
        )
    }
    val notice by container.notice.collectAlwaysOnMain()
    LaunchedEffect(notice) {
        onMain {
            val n = notice ?: return@onMain
            container.notice.value = null
            show(container, snackbar, UiMessage(n))
        }
    }
    // One review at a time: the next share opens once this review closes (its job waits on the ready card meanwhile).
    // The queue lives in the container, so a rotation loses nothing; an id leaves it only once its review is opened.
    val pending by container.pendingReviews.collectAlwaysOnMain()
    LaunchedEffect(route, pending) {
        onMain {
            val next = pending.firstOrNull() ?: return@onMain
            // As for a widget's request below: not before NavHost has set its graph.
            nav.currentBackStackEntryFlow.first()
            if (nav.currentBackStackEntry?.destination?.route == Routes.REVIEW) return@onMain
            nav.navigate(Routes.review(next)) { launchSingleTop = true }
            container.reviewOpened(next)
        }
    }
    // The review pins its main action to the bottom edge (BottomActionBar pads for the navigation bar itself).
    val reviewing = route == Routes.REVIEW
    // Each tab keeps its state (and its view model) while you are on another, so coming back doesn't rebuild it.
    val selectTab: (String) -> Unit = { r ->
        nav.navigate(r) {
            // The graph's start (the destination the app opened on), so the back stack stays one tab deep.
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    // The widget and the launcher shortcut (missing 7 of the review): Shopping, and for Add the Add field focused.
    // A focus request waits (above zero) until the field takes it, then is gone: it never comes back later.
    var addFocus by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        onMain {
            container.entryRequests.collect { request ->
                // Navigation's state belongs to the main thread, wherever the setting was written. A request waiting
                // from a cold start arrives before NavHost has set its graph, and navigating then throws: wait for it.
                withContext(Dispatchers.Main) {
                    nav.currentBackStackEntryFlow.first()
                    if (request == com.robert4lyf.hypershop.EntryRequest.HEALTH) {
                        // Health Connect's "how this app uses your data": the page that says it, over wherever the app was.
                        nav.navigate(Routes.HEALTH) { launchSingleTop = true }
                    } else {
                        selectTab(Routes.LIST)
                        // Add focuses the field once; the list on its own drops any focus still waiting, so it never comes later.
                        addFocus = if (request == com.robert4lyf.hypershop.EntryRequest.ADD) addFocus + 1 else 0
                    }
                }
                container.entryRequestHandled()
            }
        }
    }
    // On the screen or not: what was marked for Health Connect is sent when the app comes back, and never while it is away.
    androidx.lifecycle.compose.LifecycleStartEffect(container) {
        container.foreground.value = true
        onStopOrDispose { container.foreground.value = false }
    }
    // Where to open next time: the main destination last shown.
    LaunchedEffect(route) { onMain { route?.takeIf { it in TABS }?.let { container.settings.setLastTab(it) } } }
    val openSettings: () -> Unit = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } }
    CompositionLocalProvider(com.robert4lyf.hypershop.ui.common.LocalSnackbarLift provides lift) {
        Scaffold(
            contentWindowInsets =
                if (reviewing) {
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                } else {
                    ScaffoldDefaults.contentWindowInsets
                },
            snackbarHost = {
                // Above a screen's own bottom action (the review's Add, the list's Finish shopping), never over it: an Undo
                // up for its few seconds must not stand between a shopper and the next step. Step AA: by the bar's own
                // measured height (SnackbarLift), not a guess at it, so a large font cannot slide the bar under it.
                // Step AB: and above the keyboard while it is up (the Add field in use): the Scaffold places the host on
                // the tab bar, which the keyboard covers, so only what reaches above the tab bar counts.
                val density = androidx.compose.ui.platform.LocalDensity.current
                val tabs = if (tabsShown) with(density) { tabsPx.toDp() } else 0.dp
                val ime = with(density) { androidx.compose.foundation.layout.WindowInsets.ime.getBottom(this).toDp() }
                val above = maxOf(lift.height - tabs, ime - tabs, 0.dp)
                SnackbarHost(snackbar, Modifier.padding(bottom = above).testTag("snackbar"))
            },
            bottomBar = {
                // The two main destinations only: Settings and its screens, and the review, have their own way back.
                if (route == null || route in TABS) {
                    val tabs =
                        listOf(
                            Tab(Routes.LIST, "Shopping list", Icons.Rounded.ShoppingCart, Icons.Outlined.ShoppingCart),
                            Tab(Routes.RECIPES, "Recipes", Icons.AutoMirrored.Rounded.MenuBook, Icons.AutoMirrored.Outlined.MenuBook),
                        )
                    androidx.compose.foundation.layout.Box(Modifier.onSizeChanged { tabsPx = it.height }) {
                        CompactNavBar(tabs, route, selectTab)
                    }
                }
            },
        ) { padding ->
            // Only by the screen on top: a second tap on its arrow, while it goes, took the one below it too.
            val back = { e: NavBackStackEntry -> if (nav.currentBackStackEntry?.id == e.id) nav.popBackStack() }
            val openReview: (Long) -> Unit = { nav.navigate(Routes.review(it)) { launchSingleTop = true } }
            // A quick fade, not Navigation's default 700 ms cross-fade, which made tab switches feel slow.
            CompositionLocalProvider(com.robert4lyf.hypershop.ui.common.LocalOpenSettings provides openSettings) {
                NavHost(
                    nav,
                    startDestination = startRoute,
                    modifier = Modifier.padding(padding),
                    enterTransition = { fadeIn(tween(150)) },
                    exitTransition = { fadeOut(tween(100)) },
                    popEnterTransition = { fadeIn(tween(150)) },
                    popExitTransition = { fadeOut(tween(100)) },
                ) {
                    composable(Routes.LIST) {
                        ListRoute(
                            container,
                            snackbar,
                            onReview = openReview,
                            focusAdd = addFocus,
                            onAddFocused = { addFocus = 0 },
                            onRecipes = { selectTab(Routes.RECIPES) },
                        )
                    }
                    composable(Routes.RECIPES) {
                        RecipesRoute(
                            container,
                            snackbar,
                            onReview = openReview,
                            onFreezer = { nav.navigate(Routes.FREEZER) { launchSingleTop = true } },
                            onMeals = { nav.navigate(Routes.MEALS) { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.FREEZER) { e -> FreezerRoute(container, snackbar, onBack = { back(e) }) }
                    composable(Routes.MEALS) { e ->
                        com.robert4lyf.hypershop.ui.meals.MealLogRoute(container, snackbar, onBack = { back(e) })
                    }
                    composable(Routes.SETTINGS) { e ->
                        SettingsRoute(
                            container,
                            onDebug = debugScreen?.let { { nav.navigate(Routes.DEBUG) } },
                            onLibrary = { nav.navigate(Routes.LIBRARY) { launchSingleTop = true } },
                            onAisles = { nav.navigate(Routes.AISLES) { launchSingleTop = true } },
                            onUsual = { nav.navigate(Routes.USUAL) { launchSingleTop = true } },
                            onHealth = { nav.navigate(Routes.HEALTH) { launchSingleTop = true } },
                            // A developer harness with a microphone service: not in a release until voice mode exists.
                            onVoiceTest = if (BuildConfig.DEBUG) ({ nav.navigate(Routes.VOICE_TEST) { launchSingleTop = true } }) else null,
                            snackbar = snackbar,
                            onBack = { back(e) },
                        )
                    }
                    composable(Routes.VOICE_TEST) { e -> VoiceTestRoute(onBack = { back(e) }) }
                    composable(Routes.LIBRARY) { e -> LibraryRoute(container, snackbar, onBack = { back(e) }) }
                    composable(Routes.AISLES) { e -> AislesRoute(container, onBack = { back(e) }) }
                    composable(Routes.USUAL) { e -> UsualRoute(container, onBack = { back(e) }, snackbar = snackbar) }
                    composable(Routes.HEALTH) { e ->
                        com.robert4lyf.hypershop.ui.settings.HealthRoute(container, onBack = { back(e) }, snackbar = snackbar)
                    }
                    composable(Routes.REVIEW, arguments = listOf(navArgument("job") { type = NavType.LongType })) { e ->
                        ReviewRoute(
                            container,
                            e.arguments!!.getLong("job"),
                            snackbar,
                            onDone = done@{
                                if (nav.currentBackStackEntry?.id != e.id) return@done
                                // Back to the tab the review was opened from, or to Settings › Library (not past it to the
                                // list, review B.18); the list when it was opened by a share.
                                val prev = nav.previousBackStackEntry?.destination?.route
                                if (prev in TABS || prev == Routes.LIBRARY) {
                                    nav.popBackStack()
                                } else if (!nav.popBackStack(Routes.LIST, inclusive = false)) {
                                    // Opened over another first destination: the list is not on the stack to go back to.
                                    selectTab(Routes.LIST)
                                }
                            },
                            // "Try again" opens the new job only while the review is still on screen; left already, the job
                            // waits on the Shopping tab's card (review B.20).
                            onSettings = openSettings,
                            onReopen = { id ->
                                if (nav.currentBackStackEntry?.destination?.route == Routes.REVIEW) {
                                    nav.navigate(Routes.review(id)) {
                                        popUpTo(Routes.REVIEW) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            // Undo after Cancel, up to 10 s later: a review opened meanwhile is left alone (the job is back on the card).
                            onUndo = { id ->
                                if (nav.currentBackStackEntry?.destination?.route != Routes.REVIEW) {
                                    nav.navigate(Routes.review(id)) { launchSingleTop = true }
                                }
                            },
                        )
                    }
                    if (debugScreen != null) composable(Routes.DEBUG) { debugScreen(container) }
                }
            }
        }
    }
}

/**
 * The tab bar: 60 dp instead of Material's 80, with a small pill behind the
 * selected icon. Each tab is one TalkBack node (a selected tab and its label).
 */
@Composable
internal fun CompactNavBar(
    tabs: List<Tab>,
    route: String?,
    onSelect: (String) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                // As tall as its tallest tab on one line and at least 60 dp: at 200 % font scale the label needs
                // the room. Intrinsic, not a bare minimum: Scaffold offers the bar the whole screen as its maximum
                // and the tabs fill the bar's height, so a bare minimum made the bar fill the screen on a device.
                // (The max intrinsic, not the min: the min lets a label wrap letter by letter.)
                .heightIn(min = 60.dp)
                .height(IntrinsicSize.Max)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((r, label, on, off) in tabs) {
                // The ingredient library and the voice test are part of Settings, so its tab stays lit there.
                val selected = route == r
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(r) })
                        .testTag("tab-$r"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .padding(horizontal = 18.dp, vertical = 3.dp),
                    ) {
                        Icon(
                            if (selected) on else off,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else muted,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}
