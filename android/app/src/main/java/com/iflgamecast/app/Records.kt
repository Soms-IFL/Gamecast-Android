package com.iflgamecast.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/* ---------------------------------------------------------------- the record book (GET /api/v1/records) */

/** Record groups in the order the server lists them: id for `?group=`, tab label. Streaks and careers only exist all-time. */
private class RGroup(val id: String, val label: String, val allTimeOnly: Boolean = false)

private val RECORD_GROUPS = listOf(
    RGroup("plays", "Plays"), RGroup("playerGame", "Player games"), RGroup("teamGame", "Team games"), RGroup("drives", "Drives"),
    RGroup("playerSeason", "Player seasons"), RGroup("teamSeason", "Team seasons"),
    RGroup("streaks", "Streaks & titles", true), RGroup("career", "Careers", true),
)

/** A record's value as shown: whole numbers with thousands separators, seconds as m:ss, anything else to one decimal. */
fun fmtRecordValue(v: Double, unit: String): String = when {
    unit == "time" -> mmss(Math.round(v).toInt())
    v == Math.rint(v) -> "%,d".format(v.toLong())
    else -> "%.1f".format(v)
}

private fun unitSuffix(unit: String) = when (unit) { "yards" -> "yds"; "points" -> "pts"; "plays" -> "plays"; "games" -> "games"; "wins" -> "wins"; else -> "" }

/** "Week 6", "S4", "KYL 42 – 21 PAR": where a record happened. */
private fun gameContext(g: JSONObject?): String {
    if (g == null) return ""
    val label = g.s("label")
    val sc = g.o("score")
    val away = g.o("away")?.s("abbr") ?: ""; val home = g.o("home")?.s("abbr") ?: ""
    val result = if (sc != null) "$away ${sc.i("away")} – ${sc.i("home")} $home" else "$away @ $home"
    return listOf("S${g.i("season")}", label, result + if (g.b("overtime")) " (OT)" else "").filter { it.isNotEmpty() }.joinToString(" · ")
}

/** A short stat line for a player's big game (what the record was set with). */
private fun gameStatBlurb(pos: String, st: JSONObject?): String {
    if (st == null) return ""
    return when (pos) {
        "QB" -> if (st.i("pa") > 0) "${st.i("pc")}/${st.i("pa")}, ${st.i("py")} yds, ${st.i("ptd")} TD" else ""
        "RB" -> if (st.i("ra") > 0) "${st.i("ra")} carries, ${st.i("ry")} yds, ${st.i("rtd")} TD" else ""
        "WR", "TE" -> if (st.i("rec") > 0) "${st.i("rec")} catches, ${st.i("recy")} yds, ${st.i("rectd")} TD" else ""
        else -> ""
    }
}

/** The line under a record's name: opponent and game, plus whatever else sets the record apart. */
internal fun recordDetail(groupId: String, e: JSONObject): String {
    val opp = e.o("opponent")?.s("abbr")?.let { "vs $it" }
    val ctx = gameContext(e.o("game"))
    return when (groupId) {
        "plays" -> {
            val p = e.o("play")
            val passer = e.o("passer")?.s("name")?.let { "pass from $it" }
            listOfNotNull(p?.s("type"), passer, p?.let { "Q${it.i("quarter")} ${it.s("clock")}" }, opp, ctx.ifEmpty { null }).filter { it.isNotEmpty() }.joinToString(" · ")
        }
        "playerGame" -> listOfNotNull(gameStatBlurb(e.o("player")?.s("position") ?: "", e.o("statLine")).ifEmpty { null }, opp, ctx.ifEmpty { null }).joinToString(" · ")
        "teamGame" -> listOfNotNull(e.i("quarter").takeIf { it > 0 }?.let { "Q$it" }, opp, ctx.ifEmpty { null }).joinToString(" · ")
        "drives" -> {
            val d = e.o("drive")
            listOfNotNull(d?.let { "${it.s("from")} · ${it.i("plays")} plays, ${it.i("yards")} yds" }, d?.s("result")?.ifEmpty { null }, opp, ctx.ifEmpty { null }).joinToString(" · ")
        }
        "playerSeason" -> listOfNotNull("Season ${e.i("season")}", "${e.i("gamesPlayed")} games", if (e.b("inProgress")) "in progress" else null).joinToString(" · ")
        "teamSeason" -> listOfNotNull("Season ${e.i("season")}", e.s("record").ifEmpty { null }, "${e.i("pointsFor")} PF, ${e.i("pointsAgainst")} PA").joinToString(" · ")
        "streaks" -> {
            val range = if (e.has("from") && e.has("to")) "${e.s("from")} – ${e.s("to")}" else ""
            listOfNotNull(range.ifEmpty { null }, if (e.b("ongoing")) "ongoing" else null).joinToString(" · ")
        }
        "career" -> {
            val span = if (e.i("firstSeason") == e.i("lastSeason")) "Season ${e.i("firstSeason")}" else "Seasons ${e.i("firstSeason")}–${e.i("lastSeason")}"
            listOfNotNull(span, e.s("status").ifEmpty { null }).joinToString(" · ")
        }
        else -> ctx
    }
}

/** The play number a record links to (0 if it isn't about one play), read from the play itself or the `?play=N` in its link. */
internal fun recordPlay(e: JSONObject): Int {
    e.o("play")?.i("n")?.takeIf { it > 0 }?.let { return it }
    val link = e.o("game")?.s("playUrl") ?: return 0
    return Regex("[?&]play=([0-9]+)").find(link)?.groupValues?.get(1)?.toIntOrNull() ?: 0
}

@Composable
fun RecordsScreen() {
    val nav = LocalNav.current
    val c = MaterialTheme.colorScheme
    var group by rememberSaveable { mutableIntStateOf(0) }
    var scope by rememberSaveable { mutableIntStateOf(0) }          // 0 = all-time, otherwise a season number
    val s = LocalSettings.current
    val shown = if (scope == 0) RECORD_GROUPS else RECORD_GROUPS.filter { !it.allTimeOnly }
    val g = shown[group.coerceIn(0, shown.size - 1)]
    val loader = rememberLoad(g.id, scope, s.base, staleFirst = true) {
        Api.v1("records", null, "group" to g.id, "season" to (if (scope == 0) "all" else scope.toString()), "limit" to 10)
    }
    Column(Modifier.fillMaxSize()) {
        ScrollTabs(shown.map { it.label }, shown.indexOf(g)) { group = it }
        when (val st = loader.state.value) {
            is Load.Loading -> ScreenSkeleton()
            is Load.Err -> {
                val e = st.e
                if (e is ApiException && (e.code == 404 || e.code == 400)) EmptyState(Icons.Filled.EmojiEvents, "Records aren't available yet", "This server needs the latest Gamecast update for the record book.")
                else ErrorState(e, loader.reload)
            }
            is Load.Ok -> {
                val r = st.v
                val seasons = r.a("seasons").ints()
                val grp = r.a("groups").mapObjs { it }.firstOrNull { it.s("id") == g.id }
                var menu by remember { mutableStateOf(false) }
                CenteredContent {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(pagePadding()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(grp?.s("note").orEmpty(), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                                    Text("${r.i("gamesAnalysed")} games analysed", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                                }
                                Box {
                                    TextButton(onClick = { menu = true }) {
                                        Text(if (scope == 0) "ALL-TIME" else "SEASON $scope", style = MaterialTheme.typography.labelLarge)
                                        Icon(Icons.Filled.ArrowDropDown, null)
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(text = { Text("All-time") }, onClick = { scope = 0; menu = false })
                                        for (n in seasons.sortedDescending()) DropdownMenuItem(text = { Text("Season $n") }, onClick = { scope = n; if (group >= RECORD_GROUPS.count { !it.allTimeOnly }) group = 0; menu = false })
                                    }
                                }
                            }
                        }
                        val cats = grp?.a("categories")?.mapObjs { it }?.filter { it.a("entries").length() > 0 }.orEmpty()
                        if (cats.isEmpty()) item { EmptyState(Icons.Filled.EmojiEvents, "No records yet", "Records appear once games have been played.") }
                        items(cats, key = { it.s("key") }) { cat ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SectionHeader(cat.s("label"))
                                FilledCard {
                                    Column {
                                        cat.a("entries").mapObjs { it }.forEachIndexed { i, e ->
                                            if (i > 0) HorizontalDivider(color = c.outlineVariant)
                                            RecordRow(g.id, cat.s("unit"), e, nav)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordRow(groupId: String, unit: String, e: JSONObject, nav: Nav) {
    val c = MaterialTheme.colorScheme
    val game = e.o("game")
    val player = e.o("player")
    val team = e.o("team")?.let { teamOf(it) }
    val playNo = recordPlay(e)
    val gameId = game?.s("id").orEmpty()
    val gameSeason = game?.i("season") ?: 0
    val open: () -> Unit = when {
        gameId.isNotEmpty() -> ({ nav.gameIn(gameId, gameSeason) })
        player != null -> ({ nav.player(player.s("id")) })
        team != null -> ({ nav.team(team.id) })
        else -> ({})
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text((if (e.b("tied")) "T" else "") + e.i("rank"), Modifier.width(30.dp), style = MaterialTheme.typography.labelLarge, color = if (e.i("rank") == 1) c.primary else c.onSurfaceVariant)
        team?.let { TeamBadge(it, 32.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val title = player?.let { it.s("name") + (it.s("position").takeIf { p -> p.isNotEmpty() }?.let { p -> " · $p" } ?: "") } ?: team?.name.orEmpty()
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = recordDetail(groupId, e)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (groupId == "plays") e.o("play")?.s("text")?.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(fmtRecordValue(e.d("value"), unit), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.End)
            val suffix = unitSuffix(unit)
            if (suffix.isNotEmpty()) Text(suffix, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
        }
        // a record about one play can be watched: the replay starts just before it
        if (playNo > 0 && gameId.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            androidx.compose.material3.IconButton(onClick = { nav.watchAt(gameId, gameSeason, playNo) }) { Icon(Icons.Filled.PlayCircle, "Watch this play", Modifier.size(28.dp), tint = c.primary) }
        }
    }
}
