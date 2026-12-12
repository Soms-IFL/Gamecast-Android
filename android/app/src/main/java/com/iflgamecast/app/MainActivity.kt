package com.iflgamecast.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.SportsFootball
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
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
    val toGames: () -> Unit,
    val toStandings: () -> Unit,
)

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav not provided") }

class MainActivity : ComponentActivity() {
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingRoute.value = routeFromIntent(intent)
        val settings = AppSettings.from(this)
        setContent { IflRoot(settings, pendingRoute.value) { pendingRoute.value = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingRoute.value = routeFromIntent(intent)
    }

    // notification live-score updates are skipped while the app is on screen (it already shows them)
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
    Dest("games", "Games", Icons.Filled.SportsFootball, Icons.Outlined.SportsFootball),
    Dest("standings", "Standings", Icons.Filled.Leaderboard, Icons.Outlined.Leaderboard),
    Dest("teams", "Teams", Icons.Filled.Groups, Icons.Outlined.Groups),
    Dest("leaders", "Leaders", Icons.Filled.MilitaryTech, Icons.Outlined.MilitaryTech),
)

/** One-line nav label that ignores big system font sizes (a long label like "Standings" used to wrap onto two lines). */
@Composable
private fun NavLabel(text: String) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1f))) {
        // measured at its natural width (not clipped to the slot) and tightly spaced, so "STANDINGS" is never cut off
        Text(
            text.uppercase(), Modifier.wrapContentWidth(unbounded = true), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), fontSize = 10.5.sp,
        )
    }
}

private fun NavHostController.goTop(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IflRoot(settings: AppSettings, pendingRoute: String?, onConsumed: () -> Unit) {
    val ctx = LocalContext.current
    val chrome = remember { Chrome() }
    val seed = if (settings.favColor != 0) settings.favColor else DEFAULT_SEED

    CompositionLocalProvider(LocalSettings provides settings, LocalChrome provides chrome) {
        IflTheme(seed, settings.theme) {
            val dark = isDark(settings.theme)
            val view = LocalView.current
            SideEffect {
                ctx.findActivity()?.window?.let {
                    val c = WindowCompat.getInsetsController(it, view)
                    c.isAppearanceLightStatusBars = false      // the header is dark in both themes
                    c.isAppearanceLightNavigationBars = !dark
                }
            }

            val navController = rememberNavController()
            var showSettings by remember { mutableStateOf(false) }
            var showSeasons by remember { mutableStateOf(false) }
            var playerId by remember { mutableStateOf<String?>(null) }

            val nav = remember(navController) {
                Nav(
                    game = { navController.navigate(gameRoute(it)) },
                    team = { navController.navigate("team/$it") },
                    watch = { navController.navigate(watchRoute(it)) },
                    gameIn = { id, season -> navController.navigate(gameRoute(id, season)) },
                    watchAt = { id, season, play -> navController.navigate(watchRoute(id, season, play)) },
                    player = { playerId = it },
                    settings = { showSettings = true },
                    toGames = { navController.goTop("games") },
                    toStandings = { navController.goTop("standings") },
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
            // keep the game-start alarms in step with the schedule (cheap: one request, only when alerts are on)
            LaunchedEffect(settings.notifyOn, settings.notifyMode, settings.notifyTeams, settings.notifyKickoff, settings.notifyLive, settings.notifyFinal, settings.scoreMode, settings.scoreTeam, settings.base) {
                while (true) { Notify.sync(ctx.applicationContext, settings); delay(15 * 60_000L) }
            }

            val entry by navController.currentBackStackEntryAsState()
            val route = entry?.destination?.route
            val top = DESTS.any { it.route == route }

            CompositionLocalProvider(LocalNav provides nav) {
                BoxWithConstraints(Modifier.background(MaterialTheme.colorScheme.background)) {
                    val wide = maxWidth >= 600.dp
                    Row {
                        if (wide && !chrome.fullscreen) Row {
                          NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Image(painterResource(R.drawable.ifl_logo), "IFL", Modifier.padding(top = 8.dp, bottom = 8.dp).height(52.dp))
                            val navRoute = when { route == GAME_ROUTE || route == WATCH_ROUTE -> "games"; route == "team/{id}" -> "teams"; else -> route }
                            val itemColors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = Color.Transparent,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            for (d in DESTS) NavigationRailItem(
                                selected = navRoute == d.route, onClick = { navController.goTop(d.route) }, colors = itemColors,
                                icon = { Icon(if (navRoute == d.route) d.icon else d.iconOff, d.label) }, label = { NavLabel(d.label) },
                            )
                          }
                          VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Scaffold(
                            topBar = {
                                if (!chrome.fullscreen) Column {
                                TopAppBar(
                                    title = {
                                        Text(
                                            when (route) { "home" -> "IFL GAMECAST"; "games" -> "GAMES"; "standings" -> "STANDINGS"; "teams" -> "TEAMS"; "leaders" -> "LEADERS"; else -> chrome.detailTitle },
                                            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge,
                                        )
                                    },
                                    navigationIcon = {
                                        if (top) Image(painterResource(R.drawable.ifl_logo), "IFL", Modifier.padding(start = 12.dp, end = 4.dp).height(42.dp))
                                        else IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                                    },
                                    actions = {
                                        IconButton(
                                            onClick = { showSeasons = true },
                                            colors = if (settings.season != null) IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) else IconButtonDefaults.iconButtonColors(),
                                        ) { Icon(Icons.Filled.History, if (settings.season != null) "Season ${settings.season} (archived). Choose season" else "Choose season") }
                                        IconButton(onClick = { showSettings = true }) { Icon(Icons.Filled.Settings, "Settings") }
                                    },
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = TopBarColor, titleContentColor = Color.White,
                                        navigationIconContentColor = Color.White, actionIconContentColor = Color.White,
                                    ),
                                )
                                Box(Modifier.fillMaxWidth().height(3.dp).background(MaterialTheme.colorScheme.primary))
                                UpdateBanner(settings) { showSettings = true }
                                }
                            },
                            bottomBar = {
                                if (!wide && top && !chrome.fullscreen) Column {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                                        val itemColors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = Color.Transparent,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        for (d in DESTS) NavigationBarItem(
                                            selected = route == d.route, onClick = { navController.goTop(d.route) }, colors = itemColors,
                                            icon = { Icon(if (route == d.route) d.icon else d.iconOff, d.label) }, label = { NavLabel(d.label) },
                                        )
                                    }
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.background,
                        ) { padding ->
                            BoxWithConstraints(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                              CompositionLocalProvider(LocalWinSize provides winSizeFor(maxWidth)) {
                                Box(Modifier.widthIn(max = 1400.dp).fillMaxSize()) {
                            NavHost(navController, startDestination = "home", modifier = Modifier.fillMaxSize()) {
                                composable("home") { HomeScreen() }
                                composable("games") { GamesScreen() }
                                composable("standings") { StandingsScreen() }
                                composable("teams") { TeamsScreen() }
                                composable("leaders") { LeadersScreen() }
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
                    navController.goTop("home")
                }
                playerId?.let { pid ->
                    PlayerSheet(pid, onDismiss = { playerId = null }) { teamId -> playerId = null; navController.navigate("team/$teamId") }
                }
            }
        }
    }
}
