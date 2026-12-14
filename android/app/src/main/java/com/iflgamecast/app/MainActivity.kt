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
        pendingRoute.value = routeFromIntent(intent)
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

private fun NavHostController.goTop(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** The navy header: the IFL crest and wordmark (or back + title on detail screens), the season chip and settings. */
@Composable
private fun Header(top: Boolean, title: String, onBack: () -> Unit, onSeasons: () -> Unit, onSettings: () -> Unit) {
    val s = LocalSettings.current
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(TopBarColor, Color(0xFF0B1730)))).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (top) {
                Image(painterResource(R.drawable.ifl_logo), "IFL", Modifier.padding(start = 8.dp, end = 10.dp).height(38.dp))
                Column(Modifier.weight(1f)) {
                    Text("IFL GAMECAST", style = MaterialTheme.typography.titleLarge, fontSize = 21.sp, color = Color.White, maxLines = 1)
                    Text("INTERNATIONAL FOOTBALL LEAGUE", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
                }
            } else {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text(title.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // season chip: the current season, or the archived one being browsed (highlighted)
            val archived = s.season != null
            Row(
                Modifier.clip(PillShape).background(if (archived) c.primary else Color.White.copy(alpha = 0.1f))
                    .border(1.dp, Color.White.copy(alpha = if (archived) 0f else 0.15f), PillShape)
                    .clickable(onClick = onSeasons).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.EmojiEvents, null, Modifier.size(14.dp), tint = if (archived) c.onPrimary else Gold)
                Spacer(Modifier.width(6.dp))
                Text(if (archived) "S${s.season}" else "SEASONS", style = MaterialTheme.typography.labelMedium, color = if (archived) c.onPrimary else Color.White)
            }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings", tint = Color.White) }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Brush.horizontalGradient(listOf(c.primary, c.primary.copy(alpha = 0.2f), Color.Transparent))))
    }
}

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
                    c.isAppearanceLightStatusBars = false      // the header is navy in both themes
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
                    seasons = { showSeasons = true },
                    timeline = { navController.navigate("timeline") },
                    toGames = { navController.goTop("scores") },
                    toStandings = { navController.goTop("league") },
                    toClubs = { navController.goTop("clubs") },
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
                                    selected = tab == d.route, onClick = { navController.goTop(d.route) }, colors = itemColors,
                                    icon = { Icon(if (tab == d.route) d.icon else d.iconOff, d.label) }, label = { NavLabel(d.label) },
                                )
                            }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Scaffold(
                            topBar = {
                                if (!chrome.fullscreen) Column {
                                    Header(
                                        top, when (route) { "timeline" -> "Timeline"; else -> chrome.detailTitle },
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
                                            selected = tab == d.route, onClick = { navController.goTop(d.route) }, colors = itemColors,
                                            icon = { Icon(if (tab == d.route) d.icon else d.iconOff, d.label) }, label = { NavLabel(d.label) },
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
                    navController.goTop("home")
                }
                playerId?.let { pid ->
                    PlayerSheet(pid, onDismiss = { playerId = null }) { teamId -> playerId = null; navController.navigate("team/$teamId") }
                }
            }
        }
    }
}
