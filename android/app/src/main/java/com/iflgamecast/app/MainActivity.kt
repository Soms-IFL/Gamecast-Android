package com.iflgamecast.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SportsFootball
import androidx.compose.material.icons.outlined.TableRows
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.delay

/** App-wide chrome state the screens can drive: the title of detail screens and viewer fullscreen. */
class Chrome {
    var detailTitle by mutableStateOf("")
    var fullscreen by mutableStateOf(false)
}

val LocalChrome = staticCompositionLocalOf<Chrome> { error("Chrome not provided") }

@Composable
fun SetTitle(title: String) {
    val chrome = LocalChrome.current
    LaunchedEffect(title) { chrome.detailTitle = title }
}

/** Navigation actions the screens can invoke. */
class Nav(
    val game: (String) -> Unit,
    val team: (String) -> Unit,
    val watch: (String) -> Unit,
    /** A game of a specific season (records link to games of any season): game id, season. */
    val gameIn: (String, Int) -> Unit,
    /** Replay of a game of a specific season starting just before play [play]: game id, season, play number. */
    val watchAt: (String, Int, Int) -> Unit,
    val player: (String) -> Unit,
    val settings: () -> Unit,
    val seasons: () -> Unit,
    val timeline: () -> Unit,
    val toGames: () -> Unit,
    val toStandings: () -> Unit,
    val toClubs: () -> Unit,
)

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav not provided") }

class MainActivity : ComponentActivity() {
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // only on a fresh start: when the activity is recreated, the notification that opened it has already been handled
        if (savedInstanceState == null) pendingRoute.value = routeFromIntent(intent)
        val settings = AppSettings.from(this)
        setContent { IflRoot(settings, pendingRoute.value) { pendingRoute.value = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingRoute.value = routeFromIntent(intent)
    }

    override fun onStart() { super.onStart(); GameAlarms.appVisible = true }
    override fun onStop() { GameAlarms.appVisible = false; super.onStop() }

    /** A tap on a game notification carries "#/game/<id>" (the game page) or "#/watch/<id>" (the viewer); both are about the current season. */
    private fun routeFromIntent(i: Intent?): String? {
        val m = Regex("#/(game|watch)/([A-Za-z0-9_-]+)").matchEntire(i?.getStringExtra("route") ?: return null) ?: return null
        val (kind, id) = m.destructured
        return if (kind == "watch") watchRoute(id, 0, -1) else gameRoute(id, 0)
    }
}

// Routes carry optional overrides: season (-1 = whatever the app is browsing, 0 = the current season, N = season N) and, for the viewer, a play to start at (-1 = kickoff).
const val GAME_ROUTE = "game/{id}?season={season}"
const val WATCH_ROUTE = "watch/{id}?season={season}&play={play}"
fun gameRoute(id: String, season: Int = -1) = "game/$id?season=$season"
fun watchRoute(id: String, season: Int = -1, play: Int = -1) = "watch/$id?season=$season&play=$play"

/** The season a screen should load: the route's override, else the one being browsed. */
fun effectiveSeason(arg: Int, browsing: Int?): Int? = when { arg < 0 -> browsing; arg == 0 -> null; else -> arg }

private class Dest(val route: String, val label: String, val icon: ImageVector, val iconOff: ImageVector)

private val DESTS = listOf(
    Dest("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Dest("scores", "Scores", Icons.Filled.SportsFootball, Icons.Outlined.SportsFootball),
    Dest("league", "League", Icons.Filled.TableRows, Icons.Outlined.TableRows),
    Dest("stats", "Stats", Icons.Filled.Leaderboard, Icons.Outlined.Leaderboard),
    Dest("clubs", "Clubs", Icons.Filled.Shield, Icons.Outlined.Shield),
)

/** Which tab a detail screen belongs under (so the bar keeps showing where you came from). */
private fun tabOf(route: String?): String? = when (route) {
    GAME_ROUTE, WATCH_ROUTE -> "scores"
    "team/{id}" -> "clubs"
    "timeline" -> "home"
    else -> route
}

/** One-line nav label that ignores big system font sizes. */
@Composable
private fun NavLabel(text: String) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1f))) {
        Text(
            text.uppercase(), Modifier.wrapContentWidth(unbounded = true), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.3.sp), fontSize = 10.5.sp,
        )
    }
}

private fun NavHostController.inStack(route: String): Boolean =
    try { getBackStackEntry(route); true } catch (e: IllegalArgumentException) { false }

/**
 * Switches to a tab, always landing on the tab's own page. Game, club and other detail pages open on top of whichever tab you were on, so
 * they are closed first: if they were saved with the tab, tapping it would bring the detail page back instead of the tab. The tab page
 * itself keeps its state (scroll position, filters) while you're elsewhere, unless [fresh] (used after switching season).
 */
private fun NavHostController.goTop(route: String, fresh: Boolean = false) {
    // the stack is home, then at most one other tab, then detail pages
    val home = DESTS.first().route
    val current = DESTS.map { it.route }.lastOrNull { inStack(it) } ?: home
    popBackStack(current, inclusive = false, saveState = false)
    if (route == home) {
        // home is always at the bottom of the stack: uncover it, never "restore" it (that would bring back whatever was on top of it)
        popBackStack(home, inclusive = false, saveState = !fresh)
        return
    }
    if (route == current && !fresh) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = !fresh }
        launchSingleTop = true
        restoreState = !fresh
    }
}

/** Height of the header bar below the status bar (the part that slides away while scrolling down). */
private val HeaderBarHeight = 60.dp

/**
 * The navy header: the status-bar strip (always shown) and below it the bar with the IFL crest and wordmark (or back + title on detail
 * screens), the season chip and settings. [shown] is how much of the bar is visible, 0..1: it slides up as you scroll down and back
 * as you scroll up. Its text ignores very large system font sizes so the wordmark and chip always fit.
 */
@Composable
private fun Header(top: Boolean, title: String, shown: Float, onBack: () -> Unit, onSeasons: () -> Unit, onSettings: () -> Unit) {
    val s = LocalSettings.current
    val c = MaterialTheme.colorScheme
    val d = LocalDensity.current
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(TopBarColor, Color(0xFF0B1730)))).windowInsetsPadding(WindowInsets.statusBars)) {
        Box(Modifier.fillMaxWidth().height(HeaderBarHeight * shown).clipToBounds()) {
            CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1f))) {
                Column(Modifier.fillMaxWidth().requiredHeight(HeaderBarHeight).align(Alignment.BottomStart)) {
                    Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (top) {
                            Image(painterResource(R.drawable.ifl_logo), "IFL", Modifier.padding(start = 8.dp, end = 10.dp).height(38.dp))
                            Column(Modifier.weight(1f)) {
                                Text("IFL GAMECAST", style = MaterialTheme.typography.titleLarge, fontSize = 20.sp, color = Color.White, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                Text("INTERNATIONAL FOOTBALL LEAGUE", style = MaterialTheme.typography.labelSmall, fontSize = 8.5.sp, letterSpacing = 0.2.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                            Text(title.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        // season chip: a trophy for the current season, "S3" (highlighted) while browsing an archived one
                        val archived = s.season != null
                        Row(
                            Modifier.clip(PillShape).background(if (archived) c.primary else Color.White.copy(alpha = 0.1f))
                                .border(1.dp, Color.White.copy(alpha = if (archived) 0f else 0.15f), PillShape)
                                .clickable(onClick = onSeasons).padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.EmojiEvents, if (archived) "Season ${s.season}. Choose season" else "Choose season", Modifier.size(16.dp), tint = if (archived) c.onPrimary else Gold)
                            if (archived) { Spacer(Modifier.width(4.dp)); Text("S${s.season}", style = MaterialTheme.typography.labelMedium, color = c.onPrimary) }
                        }
                        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings", tint = Color.White) }
                    }
                    Box(Modifier.fillMaxWidth().height(2.dp).background(Brush.horizontalGradient(listOf(c.primary, c.primary.copy(alpha = 0.2f), Color.Transparent))))
                }
            }
        }
    }
}

@Composable
fun IflRoot(settings: AppSettings, pendingRoute: String?, onConsumed: () -> Unit) {
    val ctx = LocalContext.current
    val chrome = remember { Chrome() }
    val seed = if (settings.favColor != 0) settings.favColor else DEFAULT_SEED

    val sysDensity = LocalDensity.current
    CompositionLocalProvider(LocalSettings provides settings, LocalChrome provides chrome, LocalDensity provides Density(sysDensity.density, minOf(sysDensity.fontScale, 1.15f))) {
        IflTheme(seed, settings.theme) {
            val dark = isDark(settings.theme)
            val view = LocalView.current
            SideEffect {
                ctx.findActivity()?.window?.let {
                    val c = WindowCompat.getInsetsController(it, view)
                    c.isAppearanceLightStatusBars = false      // the header is navy in both themes
                    c.isAppearanceLightNavigationBars = !dark
                }
            }

            val navController = rememberNavController()
            var showSettings by remember { mutableStateOf(false) }
            var showSeasons by remember { mutableStateOf(false) }
            var playerId by remember { mutableStateOf<String?>(null) }

            // the season the kept tab pages belong to; after a season switch the tabs start over
            val tabsSeason = remember { arrayOf(settings.season) }
            val go: (String) -> Unit = { r -> val fresh = settings.season != tabsSeason[0]; tabsSeason[0] = settings.season; navController.goTop(r, fresh) }
            val nav = remember(navController) {
                Nav(
                    // links name the season being browsed (0 = current), so a kept page never switches season under you
                    game = { navController.navigate(gameRoute(it, settings.season ?: 0)) },
                    team = { navController.navigate("team/$it") },
                    watch = { navController.navigate(watchRoute(it, settings.season ?: 0)) },
                    gameIn = { id, season -> navController.navigate(gameRoute(id, season)) },
                    watchAt = { id, season, play -> navController.navigate(watchRoute(id, season, play)) },
                    player = { playerId = it },
                    settings = { showSettings = true },
                    seasons = { showSeasons = true },
                    timeline = { navController.navigate("timeline") },
                    toGames = { go("scores") },
                    toStandings = { go("league") },
                    toClubs = { go("clubs") },
                )
            }

            LaunchedEffect(pendingRoute) {
                if (pendingRoute != null) { navController.navigate(pendingRoute); onConsumed() }
            }
            LaunchedEffect(settings.base) { delay(600); Prefetch.warm() }
            // look for a newer release on GitHub (when the app opens, at most every 6 hours)
            LaunchedEffect(settings.updateAuto, settings.updatePre) {
                if (settings.updateAuto && System.currentTimeMillis() - settings.updateCheckedAt > 6 * 3600_000L) {
                    delay(4000)
                    Updater.check(ctx.applicationContext, settings.updatePre) { settings.markUpdateChecked(it) }
                }
            }
            // keep the game alarms in step with the schedule (one request, only when alerts are on)
            LaunchedEffect(settings.notifyOn, settings.notifyMode, settings.notifyTeams, settings.notifyKickoff, settings.notifyLive, settings.notifyFinal, settings.scoreMode, settings.scoreTeam, settings.base) {
                while (true) { Notify.sync(ctx.applicationContext, settings); delay(10 * 60_000L) }
            }

            val entry by navController.currentBackStackEntryAsState()
            val route = entry?.destination?.route
            val top = DESTS.any { it.route == route }
            val tab = tabOf(route)

            // the header bar slides away while a page scrolls down and comes back as soon as it scrolls up (it's back on every new page)
            val density = LocalDensity.current
            val barPx = with(density) { HeaderBarHeight.toPx() }
            val barOffset = remember { mutableFloatStateOf(0f) }          // 0 = shown, -barPx = hidden
            LaunchedEffect(route) { barOffset.floatValue = 0f }
            val collapse = remember(barPx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        barOffset.floatValue = (barOffset.floatValue + available.y).coerceIn(-barPx, 0f)
                        return Offset.Zero
                    }
                }
            }

            CompositionLocalProvider(LocalNav provides nav) {
                BoxWithConstraints(Modifier.background(MaterialTheme.colorScheme.background)) {
                    val wide = maxWidth >= 600.dp
                    Row {
                        if (wide && !chrome.fullscreen) Row {
                            NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Image(painterResource(R.drawable.ifl_logo), "IFL", Modifier.padding(top = 12.dp, bottom = 12.dp).height(48.dp))
                                val itemColors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary, selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                for (d in DESTS) NavigationRailItem(
                                    selected = tab == d.route, onClick = { go(d.route) }, colors = itemColors,
                                    icon = { Icon(if (tab == d.route) d.icon else d.iconOff, d.label) }, label = { NavLabel(d.label) },
                                )
                            }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Scaffold(
                            topBar = {
                                if (!chrome.fullscreen) Column {
                                    Header(
                                        top, when (route) { "timeline" -> "Timeline"; else -> chrome.detailTitle }, 1f + barOffset.floatValue / barPx,
                                        onBack = { navController.popBackStack() }, onSeasons = { showSeasons = true }, onSettings = { showSettings = true },
                                    )
                                    UpdateBanner(settings) { showSettings = true }
                                }
                            },
                            bottomBar = {
                                if (!wide && !chrome.fullscreen) Column {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                                        val itemColors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimary, selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primary,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        for (d in DESTS) NavigationBarItem(
                                            selected = tab == d.route, onClick = { go(d.route) }, colors = itemColors,
                                            icon = { Icon(if (tab == d.route) d.icon else d.iconOff, d.label) }, label = { NavLabel(d.label) },
                                        )
                                    }
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.background,
                        ) { padding ->
                            BoxWithConstraints(Modifier.padding(padding).fillMaxSize().nestedScroll(collapse), contentAlignment = Alignment.TopCenter) {
                                CompositionLocalProvider(LocalWinSize provides winSizeFor(maxWidth)) {
                                    Box(Modifier.widthIn(max = 1400.dp).fillMaxSize()) {
                                        NavHost(navController, startDestination = "home", modifier = Modifier.fillMaxSize()) {
                                            composable("home") { HomeScreen() }
                                            composable("scores") { GamesScreen() }
                                            composable("league") { LeagueScreen() }
                                            composable("stats") { StatsScreen() }
                                            composable("clubs") { ClubsScreen() }
                                            composable("timeline") { TimelineScreen() }
                                            composable(GAME_ROUTE, listOf(navArgument("id") { type = NavType.StringType }, navArgument("season") { type = NavType.IntType; defaultValue = -1 })) {
                                                GameScreen(it.arguments?.getString("id") ?: "", it.arguments?.getInt("season") ?: -1)
                                            }
                                            composable("team/{id}", listOf(navArgument("id") { type = NavType.StringType })) { TeamScreen(it.arguments?.getString("id") ?: "") }
                                            composable(WATCH_ROUTE, listOf(navArgument("id") { type = NavType.StringType }, navArgument("season") { type = NavType.IntType; defaultValue = -1 }, navArgument("play") { type = NavType.IntType; defaultValue = -1 })) {
                                                WatchScreen(it.arguments?.getString("id") ?: "", it.arguments?.getInt("season") ?: -1, it.arguments?.getInt("play") ?: -1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (showSettings) SettingsSheet { showSettings = false }
                if (showSeasons) SeasonSheet(onDismiss = { showSeasons = false }) {
                    showSeasons = false
                    go("home")
                }
                playerId?.let { pid ->
                    PlayerSheet(pid, onDismiss = { playerId = null }) { teamId -> playerId = null; navController.navigate("team/$teamId") }
                }
            }
        }
    }
}
