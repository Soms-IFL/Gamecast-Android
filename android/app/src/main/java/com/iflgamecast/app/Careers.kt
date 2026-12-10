package com.iflgamecast.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/* ---------------------------------------------------------------- careers (GET /players/{id} → career, /players/former) */

/** One readable line of the stats that matter for a position (the same wording the server uses for `summary`). */
fun careerLine(pos: String, t: JSONObject?): String {
    if (pos == "OL") return "Offensive line (no individual stats)"
    if (t == null || t.i("gp") == 0) return "No recorded stats"
    fun n(k: String) = "%,d".format(t.d(k).toLong())
    return when (pos) {
        "QB" -> "${n("py")} pass yds, ${n("ptd")} TD, ${n("pint")} INT"
        "RB" -> "${n("ry")} rush yds, ${n("rtd")} TD"
        "WR", "TE" -> "${n("rec")} catches, ${n("recy")} yds, ${n("rectd")} TD"
        "DL", "LB" -> "${n("tk")} tackles, ${n("sacks")} sacks"
        "CB", "S" -> "${n("tk")} tackles, ${n("ints")} INT"
        "K" -> "${n("fgm")}/${n("fga")} FG, ${n("xpm")} XP"
        "P" -> "${n("pn")} punts, ${if (t.i("pn") > 0) "%.1f".format(t.d("pny") / t.d("pn")) else "0"} avg"
        else -> "${n("gp")} games"
    }
}

fun originText(o: JSONObject?): String? = when (o?.s("type")) {
    "draft" -> "Drafted in Season ${o.i("season")} · round ${o.i("round")}, pick ${o.i("pick")}"
    "original" -> "Original roster"
    "expansion" -> "Joined with an expansion team"
    else -> null
}

/** Career block for the player sheet: championships, how they joined, career totals and one row per season. */
@Composable
fun CareerSection(career: JSONObject, onTeam: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val pos = career.s("position")
    val titles = career.a("championships").ints()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Career")
        if (titles.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.EmojiEvents, null, Modifier.size(18.dp), tint = Color(0xFFE0A800)); Spacer(Modifier.width(6.dp))
            Text((if (titles.size == 1) "IFL champion · Season " else "${titles.size}× IFL champion · Seasons ") + titles.joinToString(", "), style = MaterialTheme.typography.titleSmall)
        }
        originText(career.o("origin"))?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
        FilledCard {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Career totals", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                        Text(career.s("summary").ifEmpty { careerLine(pos, career.o("careerStats")) }, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("${career.i("gamesPlayed")} GP", style = MaterialTheme.typography.titleSmall)
                }
                val seasons = career.a("bySeason").mapObjs { it }.sortedByDescending { it.i("season") }
                for (row in seasons) {
                    HorizontalDivider(color = c.outlineVariant)
                    val t = teamOf(row.obj("team"))
                    Row(Modifier.fillMaxWidth().clickable { onTeam(t.id) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("S${row.i("season")}", Modifier.width(32.dp), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                        TeamBadge(t, 24.dp); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.abbr + if (row.b("champion")) "  ★ Champions" else "", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(careerLine(pos, row.o("stats")), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${row.i("rating")}", style = MaterialTheme.typography.titleSmall)
                            Text("OVR", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- retired players */

private class Former(val j: JSONObject) {
    val id = j.s("id"); val name = j.s("name"); val pos = j.s("position")
    val team = j.o("team")?.let { teamOf(it) }
    val leftAfter = j.o("retired")?.i("afterSeason") ?: j.i("lastSeason")
    val retired = j.s("status") == "retired"
}

private val GROUPS = listOf("By season", "By team", "By position")

/** Everyone who has left the league (GET /players/former), grouped by when they left, their last team or position, with a name search. */
@Composable
fun RetiredScreen() {
    val s = LocalSettings.current
    val nav = LocalNav.current
    val c = MaterialTheme.colorScheme
    var group by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val loader = rememberLoad(s.base, staleFirst = true) { Api.v1("players/former", null, "limit" to 2000).a("players").mapObjs { Former(it) } }
    when (val st = loader.state.value) {
        is Load.Loading -> ScreenSkeleton()
        is Load.Err -> {
            val e = st.e
            // servers older than the careers update answer "No player "former"" (404) or reject the request (400)
            if (e is ApiException && (e.code == 404 || e.code == 400)) EmptyState(Icons.Filled.PersonOff, "Retired players aren't available yet", "This server needs the latest Gamecast update for player careers.")
            else ErrorState(e, loader.reload)
        }
        is Load.Ok -> {
            val all = st.v
            val q = query.trim()
            val shown = if (q.isEmpty()) all else all.filter { it.name.contains(q, ignoreCase = true) || (it.team?.name?.contains(q, ignoreCase = true) == true) }
            val groups: List<Pair<String, List<Former>>> = when (group) {
                0 -> shown.groupBy { it.leftAfter }.toSortedMap(compareByDescending { it }).map { (n, l) -> (if (l.all { it.retired }) "Retired after Season $n" else "Left after Season $n") to l }
                1 -> shown.groupBy { it.team?.name ?: "Unknown team" }.toSortedMap().map { it.key to it.value }
                else -> shown.groupBy { it.pos }.toList().sortedBy { (p, _) -> POS_ORDER.indexOf(p).let { i -> if (i < 0) 99 else i } }.map { (p, l) -> (POS_NAME[p] ?: p) to l }
            }
            Column(Modifier.fillMaxSize()) {
                ScrollTabs(GROUPS, group) { group = it }
                CenteredContent {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(pagePadding()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            OutlinedTextField(
                                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = ButtonShape,
                                leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Search players or teams") },
                            )
                        }
                        item { Text("${shown.size} former player${if (shown.size == 1) "" else "s"}", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant) }
                        if (all.isEmpty()) item { EmptyState(Icons.Filled.PersonOff, "No one has left the league yet", "Players appear here once they retire.") }
                        else if (shown.isEmpty()) item { EmptyState(Icons.Filled.Search, "No matches", "Try another name.") }
                        for ((title, list) in groups) {
                            item(key = "h$group$title") { SectionHeader(title) }
                            item(key = "l$group$title") {
                                FilledCard {
                                    Column {
                                        list.sortedByDescending { it.j.i("peakRating") }.forEachIndexed { i, p ->
                                            if (i > 0) HorizontalDivider(color = c.outlineVariant)
                                            Row(Modifier.fillMaxWidth().clickable { nav.player(p.id) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                p.team?.let { TeamBadge(it, 32.dp) }; Spacer(Modifier.width(12.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text("${p.name} · ${p.pos}" + if (p.j.a("championships").length() > 0) "  ★" else "", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(p.j.s("summary"), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    val span = p.j.i("firstSeason").let { f -> if (f == p.j.i("lastSeason")) "Season $f" else "Seasons $f–${p.j.i("lastSeason")}" }
                                                    Text("$span · ${p.team?.abbr ?: ""}", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                                                }
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text("${p.j.i("peakRating")}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
                                                    Text("PEAK", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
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
    }
}
