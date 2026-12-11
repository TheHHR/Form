@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.thehhr.form.ui

import kotlinx.coroutines.launch
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.Status

sealed interface Pick {
    data class ToRoutine(val routineId: String) : Pick
    data object Extra : Pick
    data class Replace(val fromId: String) : Pick
}

sealed interface Route {
    // Holds its own filter state so search survives opening an exercise and coming back.
    data class Library(val pick: Pick? = null, val filters: LibraryFilters = LibraryFilters()) : Route
    data class Detail(val id: String) : Route
    data class RoutineEdit(val id: String) : Route
    data object Settings : Route
    /** Health for one day (Home's Activity card opens it on the day Home shows). */
    data class Health(val date: String) : Route
}

enum class Tab(val label: String, val icon: ImageVector) {
    Plans("Plans", Icons.Rounded.CalendarMonth),
    Home("Home", Icons.Rounded.Home),
    Progress("Progress", Icons.Rounded.Insights),
}

/** Simple back stack of full-screen routes above the tabs. */
class Nav {
    val stack = mutableStateListOf<Route>()
    fun push(r: Route) { stack.add(r) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    /** Switches the bottom-nav tab (set by the main screen). */
    var selectTab: (Tab) -> Unit = {}
}

@Composable
fun FormApp(vm: FormStore) {
    val dark = when (vm.themeMode) { "light" -> false; "dark" -> true; else -> androidx.compose.foundation.isSystemInDarkTheme() }
    // Status/nav bar icons follow the in-app theme, which may differ from the system one.
    val activity = androidx.activity.compose.LocalActivity.current as? androidx.activity.ComponentActivity
    LaunchedEffect(dark) {
        val t = android.graphics.Color.TRANSPARENT
        activity?.enableEdgeToEdge(
            if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t),
            if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t),
        )
    }
    // Until the vault loads, use the accent remembered on this device (not the lime default).
    FormTheme(accent = if (vm.status == Status.Ready) vm.data.prefs.accent else vm.device.lastAccent, dark = dark, dynamic = vm.dynamicColor) {
        // Surface so the background colour animates with the theme too.
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // One welcome flow covers intro, folder and setup, so it stays put while the vault loads under it; the tabs
            // only appear once onboarding is done. Each slot renders its own state (never a second MainScreen).
            val screen = when {
                vm.onboarded && vm.status == Status.Ready -> "main"
                vm.onboarded && vm.status == Status.Loading -> "loading"
                else -> "welcome"
            }
            Crossfade(screen, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "status") { sc ->
                when (sc) {
                    "main" -> MainScreen(vm)
                    "loading" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(64.dp)) }
                    else -> WelcomeScreen(vm)
                }
            }
        }
    }
}

@Composable
fun FolderPicker(vm: FormStore, content: @Composable (launch: () -> Unit) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::onFolderPicked) }
    content { launcher.launch(null) }
}

@Composable
private fun MainScreen(vm: FormStore) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val nav = vm.nav // process-level, so rotation or activity recreation keeps the open screen (and library search)
    nav.selectTab = { tab = it }
    vm.workout?.let { RestCue(vm, it) } // rest-over cue on every screen, not only while the workout view shows
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        val m = vm.message ?: return@LaunchedEffect
        val undo = vm.undo?.takeIf { it.first == m }?.second
        val result = snackbar.showSnackbar(m, actionLabel = if (undo != null) "Undo" else null,
            duration = if (undo != null) androidx.compose.material3.SnackbarDuration.Long else androidx.compose.material3.SnackbarDuration.Short)
        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) { vm.undo = null; undo?.invoke() }
        vm.message = null
    }
    // Notification, shortcut, tile and widget entry points land on their tab, above any pushed screen.
    LaunchedEffect(vm.pendingDestination) {
        val dest = vm.pendingDestination ?: return@LaunchedEffect
        // The Health page isn't a tab: it opens on today, over Home.
        if (dest == "Health") { nav.stack.clear(); tab = Tab.Home; nav.push(Route.Health(vm.todayKey)); vm.pendingDestination = null; return@LaunchedEffect }
        Tab.entries.firstOrNull { it.name == dest.substringBefore(':') }?.let { nav.stack.clear(); tab = it }
        if (!dest.contains(':')) vm.pendingDestination = null // "Home:log" is consumed by the Home tab
    }
    // Predictive back: the back gesture scrubs the pop transition (the screen below peeks in); release commits it.
    val current = nav.stack.lastOrNull()
    val seek = remember { androidx.compose.animation.core.SeekableTransitionState(current) }
    LaunchedEffect(current) { seek.animateTo(current) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var gesturing by remember { mutableStateOf(false) }
    androidx.activity.compose.PredictiveBackHandler(enabled = nav.stack.isNotEmpty()) { events ->
        val below = nav.stack.getOrNull(nav.stack.size - 2)
        gesturing = true
        try {
            events.collect { seek.seekTo(it.progress, targetState = below) }
            nav.pop()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            scope.launch { seek.animateTo(seek.currentState) } // gesture cancelled: settle back on the open screen
            throw e
        } finally { gesturing = false }
    }

    // Pushed screens slide over the tabs with the theme's expressive spring.
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    androidx.compose.animation.core.rememberTransition(seek, label = "route").AnimatedContent(
        transitionSpec = {
            // Forward = going deeper in the stack (or out of the tabs); a pop, or a back gesture in progress, goes the other way.
            val forward = targetState != null && (initialState == null ||
                initialState in nav.stack && nav.stack.indexOf(targetState) > nav.stack.indexOf(initialState))
            val dir = if (forward) 1 else -1
            if (gesturing) {
                // Scrubbed by the finger: linear specs so the peek tracks the gesture (a spring jumps to its end), and
                // the closing screen shrinks a little like the system's own back preview.
                val lin = androidx.compose.animation.core.tween<IntOffset>(300, easing = androidx.compose.animation.core.LinearEasing)
                val linF = androidx.compose.animation.core.tween<Float>(300, easing = androidx.compose.animation.core.LinearEasing)
                // The screen below stays solid underneath; the closing one rides on top and follows the finger off screen.
                return@AnimatedContent (slideInHorizontally(lin) { -it / 4 } togetherWith
                    (slideOutHorizontally(lin) { it } + androidx.compose.animation.scaleOut(linF, targetScale = 0.9f))).apply { targetContentZIndex = -1f }
            }
            (slideInHorizontally(spatial) { it / 4 * dir } + fadeIn(effects)) togetherWith (slideOutHorizontally(spatial) { -it / 4 * dir } + fadeOut(effects))
        },
    ) { top ->
        if (top != null) {
            Box(Modifier.fillMaxSize()) {
                when (top) {
                    is Route.Library -> LibraryScreen(vm, nav, top.pick, top.filters)
                    is Route.Detail -> ExerciseDetailScreen(vm, nav, top.id)
                    is Route.RoutineEdit -> RoutineEditorScreen(vm, nav, top.id)
                    Route.Settings -> SettingsScreen(vm, nav)
                    is Route.Health -> HealthScreen(vm, nav, top.date)
                }
                SwipeSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
            }
        } else Tabs(vm, nav, tab, { tab = it }, snackbar)
    }
}

/** Bottom room the tab lists leave for the FABs (and the floating nav pill), so their last row is never covered. */
val LocalNavInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

@Composable
private fun Tabs(vm: FormStore, nav: Nav, tab: Tab, onTab: (Tab) -> Unit, snackbar: SnackbarHostState) {
    val w = vm.workout
    val floating = vm.floatingNav
    // A running workout covers the whole screen (tabs, bar and FABs included); pausing it, or back, closes it into the
    // workout button (back leaves the clock running).
    val workoutOpen = w != null && !w.paused && !vm.workoutHidden
    val tucked = w != null && (w.paused || vm.workoutHidden)
    // Something floats over the tab's bottom edge (the pill, resume or AI button): lists, snackbars and the share bar clear it.
    val floats = floating || tucked || vm.aiReady
    // The workout screen keeps drawing its last state while it fades out after Finish (the workout is already null then).
    val lastWorkout = remember { arrayOfNulls<com.thehhr.form.data.ActiveWorkout>(1) }
    if (w != null) lastWorkout[0] = w
    var aiOpen by remember { mutableStateOf(false) }
    val navBars = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Motion specs are read here (composable context) and used by the transition below.
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fx = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    Box(Modifier.fillMaxSize()) {
        // The running workout replaces the tab layer in place (crossfade + expand), so it is the Home tab turning into the
        // workout, not a second layer. Keyed on the boolean only, so set-by-set updates don't replay the transition.
        AnimatedContent(workoutOpen, Modifier.fillMaxSize(), label = "workout",
            transitionSpec = {
                (fadeIn(fx) + androidx.compose.animation.scaleIn(spatial, initialScale = 0.92f)) togetherWith
                    (fadeOut(fx) + androidx.compose.animation.scaleOut(spatial, targetScale = 0.92f))
            },
        ) { open ->
        if (open) {
            (w ?: lastWorkout[0])?.let { ActiveWorkoutScreen(vm, nav, it, snackbar) }
        } else {
        Scaffold(
            bottomBar = {
                if (!floating) ShortNavigationBar {
                    Tab.entries.forEach { t ->
                        ShortNavigationBarItem(selected = tab == t, onClick = { onTab(t) }, icon = { Icon(t.icon, null) }, label = { Text(t.label) })
                    }
                }
            },
            snackbarHost = { SwipeSnackbarHost(snackbar, Modifier.padding(bottom = if (floats) 80.dp else 0.dp)) },
        ) { pad ->
            val bottom = pad.calculateBottomPadding()
            // Same slide as the Plans sections: the new tab comes in from the side of the tapped item. Each page carries its
            // own top bar, so the bar and its list move together and a collapsed bar never sits over a list back at the top.
            val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
            val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            androidx.compose.runtime.CompositionLocalProvider(LocalNavInset provides if (floats) 96.dp else 0.dp) {
                AnimatedContent(
                    tab, Modifier.padding(bottom = bottom).fillMaxSize(), label = "tab",
                    transitionSpec = {
                        val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (slideInHorizontally(slide) { it / 4 * dir } + fadeIn(fade)) togetherWith (slideOutHorizontally(slide) { -it / 4 * dir } + fadeOut(fade))
                    },
                ) { t ->
                    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                    Scaffold(
                        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
                        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets.statusBars,
                        topBar = {
                            FormTopBar(title = t.label, scroll = scroll, actions = {
                                IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = { nav.push(Route.Library()) }) { Icon(Icons.Rounded.Search, "Search exercises") }
                                IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = { nav.push(Route.Settings) }) { Icon(Icons.Rounded.Settings, "Settings") }
                            })
                        },
                    ) { inner ->
                        Box(Modifier.padding(top = inner.calculateTopPadding()).fillMaxSize()) {
                            when (t) {
                                Tab.Home -> FuelTab(vm, nav)
                                Tab.Plans -> PlansTab(vm, nav)
                                Tab.Progress -> ProgressTab(vm, nav)
                            }
                        }
                    }
                }
            }
            // FABs share one row, centred on the floating nav pill (when on) between them: resume left, AI right.
            Box(Modifier.fillMaxSize().padding(bottom = if (floating) navBars else bottom).padding(16.dp), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().height(androidx.compose.material3.FloatingToolbarDefaults.ContainerSize)) {
                if (floating) FloatingNav(tab, onTab, Modifier.align(Alignment.Center))
                androidx.compose.animation.AnimatedVisibility(tucked, Modifier.align(Alignment.CenterStart), enter = popIn(), exit = popOut()) {
                    // Paused: play resumes it. Tucked away while running: the timer icon says the clock is still going.
                    val paused = w?.paused == true
                    androidx.compose.material3.FloatingActionButton(onClick = { if (paused) vm.togglePause(); vm.workoutHidden = false },
                        containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.semantics { contentDescription = (if (paused) "Resume " else "Back to ") + (w?.routineName ?: "workout") }) {
                        Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Timer, null)
                    }
                }
                androidx.compose.animation.AnimatedVisibility(vm.aiReady, Modifier.align(Alignment.CenterEnd), enter = popIn(), exit = popOut()) {
                    androidx.compose.material3.FloatingActionButton(onClick = { aiOpen = true }) { Icon(Icons.Rounded.AutoAwesome, "AI coach") }
                }
            }
            }
        }
        }
        }
        vm.finished?.let { WorkoutSummarySheet(vm, it) }
        if (aiOpen) AiSheet(vm, tab) { aiOpen = false }
    }
}

/**
 * Floating navigation (Settings > Floating navigation bar): the bar's own items, icon-only, on a floating-toolbar pill,
 * so selection keeps the M3 nav indicator and its motion.
 */
@Composable
private fun FloatingNav(tab: Tab, onTab: (Tab) -> Unit, modifier: Modifier) {
    androidx.compose.material3.Surface(modifier, shape = androidx.compose.foundation.shape.CircleShape,
        color = androidx.compose.material3.FloatingToolbarDefaults.standardFloatingToolbarColors().toolbarContainerColor, shadowElevation = 3.dp) {
        Row(Modifier.height(androidx.compose.material3.FloatingToolbarDefaults.ContainerSize).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                ShortNavigationBarItem(selected = tab == t, onClick = { onTab(t) }, icon = { Icon(t.icon, t.label) }, label = null, modifier = Modifier.width(72.dp))
            }
        }
    }
}

/** Exercise library search + filters, kept per library route (not per composition). */
class LibraryFilters {
    var query by mutableStateOf("")
    var category by mutableStateOf("")
    var target by mutableStateOf("")
    var equipment by mutableStateOf("")
    var likedOnly by mutableStateOf(false)
    var loggedOnly by mutableStateOf(false)
    var tag by mutableStateOf("")
}

/** Snackbar host whose snackbars can be swiped away sideways. */
@Composable
fun SwipeSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier) { data ->
        androidx.compose.runtime.key(data) {
            androidx.compose.material3.SwipeToDismissBox(
                androidx.compose.material3.rememberSwipeToDismissBoxState(), backgroundContent = {},
                onDismiss = { data.dismiss() },
            ) { androidx.compose.material3.Snackbar(data) }
        }
    }
}
