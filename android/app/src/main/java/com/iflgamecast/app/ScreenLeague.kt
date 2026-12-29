package com.iflgamecast.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stadium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/* ---------------------------------------------------------------- shared: conference filter */

/** All / OFC / RFC pills (only when the season has conferences). [sel] is "all" or a conference id. */
@Composable
private fun ConferenceFilter(split: Boolean, sel: String, extra: List<Pair<String, String>> = emptyList(), onSel: (String) -> Unit) {
    val opts = buildList {
        add("all" to "All")
        if (split) for (c in CONFERENCES) add(c.id to c.short)
        addAll(extra)
    }
    if (opts.size <= 1) return
    LazyRow(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(opts) { (k, label) -> TabCell(label, sel == k, lead = if (conferenceOf(k) != null) ({ ConferenceMark(k, 18.dp) }) else null) { onSel(k) } }
    }
}

/* ---------------------------------------------------------------- standings */

private class Col(val label: String, val width: Dp, val value: (JSONObject) -> String, val color: ((JSONObject) -> Color?)? = null)

@Composable
private fun StandingsTable(title: String?, confId: String?, rows: List<JSONObject>, full: Boolean, seeds: Map<String, Int> = emptyMap(), byPosition: Boolean = false, onTeam: (String) -> Unit) {
    val s = LocalSettings.current
    val c = MaterialTheme.colorScheme
    val good = successColor(); val bad = c.error
    val cols = buildList {
        add(Col("W-L", 56.dp, { r -> "${r.i("wins")}-${r.i("losses")}" + if (r.i("ties") > 0) "-${r.i("ties")}" else "" }))
        add(Col("PCT", 52.dp, { r -> "%.3f".format(r.d("pct")).removePrefix("0") }))
        add(Col("DIV", 52.dp, { r -> r.s("divisionRecord") }))
        add(Col("PF", 44.dp, { r -> "${r.i("pointsFor")}" }))
        add(Col("PA", 44.dp, { r -> "${r.i("pointsAgainst")}" }))
        add(Col("DIFF", 52.dp, { r -> (if (r.i("differential") > 0) "+" else "") + r.i("differential") }, { r -> if (r.i("differential") > 0) good else if (r.i("differential") < 0) bad else null }))
        if (full) { add(Col("HOME", 56.dp, { r -> r.s("home") })); add(Col("AWAY", 56.dp, { r -> r.s("away") })) }
        add(Col("STRK", 48.dp, { r -> r.s("streak").ifEmpty { "–" } }))
    }
    val statsW = cols.fold(24.dp) { a, col -> a + col.width }          // stats scroll sideways; the team column stays put
    val headH = 34.dp; val rowH = 56.dp
    FilledCard {
        Column {
            if (title != null) PanelBand(title, lead = confId?.let { { ConferenceMark(it, 20.dp) } })
            val band = c.surfaceContainer
            Row(Modifier.drawBehind { drawRect(band, Offset.Zero, Size(size.width, headH.toPx())) }) {
                Column(Modifier.width(176.dp)) {
                    Box(Modifier.fillMaxWidth().height(headH).padding(start = 14.dp), contentAlignment = Alignment.CenterStart) {
                        Text("TEAM", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                    }
                    rows.forEachIndexed { i, r ->
                        val t = teamOf(r.obj("team"))
                        if (i > 0) HorizontalDivider(color = c.outlineVariant)
                        Row(Modifier.fillMaxWidth().height(rowH).clickable { onTeam(t.id) }.padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            val seed = seeds[t.id]
                            Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                                if (seed != null) Box(Modifier.size(18.dp).clip(CircleShape).background(c.primary), contentAlignment = Alignment.Center) {
                                    Text("$seed", style = MaterialTheme.typography.labelSmall, color = c.onPrimary)
                                } else Text("${if (byPosition) i + 1 else r.i("rank", i + 1)}", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(4.dp))
                            TeamBadge(t, 30.dp); Spacer(Modifier.width(8.dp))
                            TeamNameCell(t, Modifier.weight(1f), starred = s.favId == t.id)
                        }
                    }
                }
                Column(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    Row(Modifier.width(statsW).height(headH).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (col in cols) Text(col.label, Modifier.width(col.width), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                    }
                    rows.forEachIndexed { i, r ->
                        val t = teamOf(r.obj("team"))
                        if (i > 0) HorizontalDivider(Modifier.width(statsW), color = c.outlineVariant)
                        Row(Modifier.width(statsW).height(rowH).clickable { onTeam(t.id) }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            cols.forEachIndexed { k, col ->
                                Text(col.value(r), Modifier.width(col.width), textAlign = TextAlign.End, color = col.color?.invoke(r) ?: Color.Unspecified,
                                    style = if (k == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

private class LeagueData(val standings: JSONObject, val playoffGames: List<Game>)

/** League: standings (by division within each conference, or overall), the playoff bracket and title odds. */
@Composable
fun LeagueScreen() {
    val s = LocalSettings.current
    val nav = LocalNav.current
    val ctx = LocalContext.current.applicationContext
    val loader = rememberLoad(s.season, s.base, staleFirst = true) {
        coroutineScope {
            val st = async { Api.v1("standings", s.season) }
            val po = async { runCatching { Api.v1("games", s.season, "playoff" to "true", "limit" to 50).a("games").mapObjs { gameOf(it) }.filter { it.playoff } }.getOrDefault(emptyList()) }
            LeagueData(st.await(), po.await())
        }
    }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var confSel by rememberSaveable { mutableStateOf("all") }
    LoadView(loader) { ld ->
        val d = ld.standings
        val divisions = d.a("divisions").mapObjs { it }
        val split = divisions.any { conferenceOfDivision(it.s("name"), it.sn("conference")) != null }
        // a conference picked in a two-conference season means nothing before the split (and its pill is gone there)
        val conf = if (split) confSel else "all"
        val seedObjs = d.o("playoffs")?.a("seeds")?.mapObjs { it }.orEmpty()
        val seeds = seedObjs.associate { it.s("id") to it.i("seed") }
        val size = LocalWinSize.current
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.background(MaterialTheme.colorScheme.background).padding(start = pagePadding(), end = pagePadding(), top = 12.dp)) {
                PageTitle("Standings", "Season ${d.i("season")}", "${d.i("regularSeasonGamesPlayed")} of ${d.i("regularSeasonGames")} games played")
            }
            EqualTabs(listOf("Divisions", "Conference", "Playoffs", "Odds"), mode) { mode = it }
            if (mode != 3) ConferenceFilter(split, conf) { confSel = it }
            LazyVerticalGrid(
                if (size == WinSize.Compact || mode != 0) GridCells.Fixed(1) else GridCells.Adaptive(420.dp), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = pagePadding(), end = pagePadding(), bottom = 24.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                d.o("champion")?.let { ch -> if (mode == 0) item(span = full) { ChampionCard(teamOf(ch), d.i("season")) { nav.team(ch.s("id")) } } }
                when (mode) {
                    0 -> {
                        val shown = divisions.filter { conf == "all" || conferenceOfDivision(it.s("name"), it.sn("conference")) == conf }
                            .sortedWith(compareBy({ CONFERENCES.indexOfFirst { c -> c.id == conferenceOfDivision(it.s("name"), it.sn("conference")) } }, { divisionRank(it.s("name")) }))
                        for (dv in shown) item(key = "div${dv.s("id")}") {
                            StandingsTable(dv.s("name"), conferenceOfDivision(dv.s("name"), dv.sn("conference")), dv.a("teams").mapObjs { it }, false, seeds, onTeam = nav.team)
                        }
                        item(span = full) { Text("Numbered circles are playoff seeds. " + if (split) "Each conference's three division winners are seeded ahead of one wild card." else "Division winners are seeded ahead of the best wild cards.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    1 -> {
                        val overall = d.a("overall").mapObjs { it }
                        val confOfTeam = HashMap<String, String?>()
                        for (dv in divisions) for (r in dv.a("teams").mapObjs { it }) confOfTeam[r.obj("team").s("id")] = conferenceOfDivision(dv.s("name"), dv.sn("conference"))
                        val groups = if (!split) listOf<String?>(null) else if (conf == "all") CONFERENCES.map { it.id } else listOf(conf)
                        for (g in groups) item(span = full, key = "conf$g") {
                            val rows = overall.filter { g == null || confOfTeam[it.obj("team").s("id")] == g }
                            StandingsTable(conferenceOf(g)?.name ?: "League", g, rows, true, seeds, byPosition = g != null, onTeam = nav.team)      // the server's rank here is league-wide
                        }
                    }
                    2 -> item(span = full) { Bracket(seedObjs, ld.playoffGames, split, conf, nav) }
                    else -> item(span = full) { OddsTable(ctx, nav) }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- playoff bracket */

@Composable
private fun SeedRow(seed: Int?, t: Team, how: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(seed?.toString() ?: "", Modifier.width(26.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        TeamBadge(t, 36.dp); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (how != null) Text(how, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A matchup that hasn't been scheduled yet: "1 ASH vs 4 TBD". */
@Composable
private fun PendingMatch(label: String, a: String, b: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$a  vs  $b", style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * The postseason, round by round. From Season 5: in each conference 1 v 4 and 2 v 3, then the conference championship; the two conference
 * champions meet in the IFL Bowl. Before: 1 v 4 and 2 v 3 semifinals, then the Bowl.
 */
@Composable
private fun Bracket(seedObjs: List<JSONObject>, games: List<Game>, split: Boolean, conf: String, nav: Nav) {
    if (seedObjs.isEmpty()) {
        EmptyState(Icons.Filled.EmojiEvents, "The playoff field isn't set yet",
            if (split) "Eight clubs make it: in each conference the three division winners and one wild card. The Odds tab shows everyone's chances."
            else "Four clubs make it: the division winners and the best wild cards. The Odds tab shows everyone's chances.")
        return
    }
    val byId = games.associateBy { it.id }
    val groups = if (split) CONFERENCES.filter { conf == "all" || it.id == conf }.map { it.id } else listOf<String?>(null)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for (g in groups) {
            val seeds = seedObjs.filter { g == null || it.sn("conference") == g }.sortedBy { it.i("seed") }
            val pre = if (g == null) "P-" else "P-$g-"
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(conferenceOf(g)?.name ?: "Playoff seeds")
                PanelColumn {
                    seeds.forEachIndexed { i, x ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val t = teamOf(x)
                        SeedRow(x.i("seed"), t, x.sn("qualified")) { nav.team(t.id) }
                    }
                }
                val ab = { k: Int -> seeds.getOrNull(k)?.let { "${it.i("seed")} ${it.s("abbr")}" } ?: "TBD" }
                val semis = listOf(pre + "SF1" to (ab(0) to ab(3)), pre + "SF2" to (ab(1) to ab(2)))
                PanelColumn {
                    PanelBand(if (g == null) "Semifinals" else "$g Semifinals")
                    semis.forEachIndexed { i, (id, pair) ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        byId[id]?.let { GameRow(it, false) { nav.game(it.id) } } ?: PendingMatch("Semifinal ${i + 1}", pair.first, pair.second)
                    }
                }
                if (g != null) PanelColumn {
                    PanelBand("$g Championship")
                    byId[pre + "CC"]?.let { GameRow(it, false) { nav.game(it.id) } } ?: PendingMatch("Conference title", "SF1 winner", "SF2 winner")
                }
            }
        }
        if (conf == "all" || !split) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("IFL Bowl")
            PanelColumn {
                byId["P-F"]?.let { GameRow(it, false) { nav.game(it.id) } }
                    ?: PendingMatch("Championship", if (split) "OFC champion" else "SF1 winner", if (split) "RFC champion" else "SF2 winner")
            }
        }
    }
}

/* ---------------------------------------------------------------- odds */

@Composable
private fun OddsTable(ctx: android.content.Context, nav: Nav) {
    val s = LocalSettings.current
    if (s.season != null) { EmptyState(Icons.Filled.Insights, "Odds are for the current season", "Switch back to the current season to see playoff and IFL Bowl chances."); return }
    val odds = rememberLoad(s.base) { OddsLoader.load(ctx) }
    LoadViewInline(odds) { o ->
        if (o == null) { EmptyState(Icons.Filled.Insights, "Odds aren't available yet"); return@LoadViewInline }
        val ids = o.teams.keys.filter { o.refs.containsKey(it) }
            .sortedWith(compareByDescending<String> { o.teams[it]?.champ ?: 0.0 }.thenByDescending { o.teams[it]?.bowl ?: 0.0 }.thenByDescending { o.teams[it]?.playoffs ?: 0.0 })
        val heads = if (o.split) listOf("PLAYOFF", "CONF", "BOWL", "TITLE") else listOf("PLAYOFF", "BOWL", "TITLE")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledCard {
                Column {
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text("TEAM", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        for (h in heads) Text(h, Modifier.width(if (h == "PLAYOFF") 58.dp else 46.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    for ((i, id) in ids.withIndex()) {
                        val t = o.teams.getValue(id); val ref = o.refs[id] ?: continue
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth().clickable { nav.team(id) }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", Modifier.width(22.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TeamBadge(ref, 28.dp); Spacer(Modifier.width(8.dp))
                            Text(ref.abbr + if (s.favId == id) " ★" else "", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(pctText(t.playoffs), Modifier.width(58.dp), textAlign = TextAlign.End)
                            if (o.split) Text(pctText(t.conf), Modifier.width(46.dp), textAlign = TextAlign.End)
                            Text(pctText(t.bowl), Modifier.width(46.dp), textAlign = TextAlign.End)
                            Text(pctText(t.champ), Modifier.width(46.dp), textAlign = TextAlign.End, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Text((if (o.champion == null) "${o.note(null)}. " else "") + (if (o.split) "Conf = wins its conference; " else "") + "Bowl = reaches the IFL Bowl; title = wins it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

/* ---------------------------------------------------------------- clubs */

/** Clubs: every club by conference and division, and the retired players. */
@Composable
fun ClubsScreen() {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.background(MaterialTheme.colorScheme.background).padding(start = pagePadding(), end = pagePadding(), top = 12.dp)) {
            PageTitle(if (page == 0) "Clubs" else "Retired", "International Football League", if (page == 0) "Teams" else "Players")
        }
        EqualTabs(listOf("Clubs", "Retired players"), page) { page = it }
        Box(Modifier.weight(1f)) { if (page == 0) TeamsList() else RetiredScreen() }
    }
}

@Composable
private fun TeamsList() {
    val s = LocalSettings.current
    val nav = LocalNav.current
    val loader = rememberLoad(s.season, s.base, staleFirst = true) { Api.v1("teams", s.season).a("teams").mapObjs { teamListingOf(it) } }
    var sel by rememberSaveable { mutableStateOf("all") }
    LoadView(loader) { teams ->
        val split = teams.any { it.conference != null }
        val active = if (split) sel else "all"          // no conference pills before the split, so a saved conference mustn't empty the list
        val shown = teams.filter { active == "all" || it.conference == active }
        val groups = shown.groupBy { it.division }.toSortedMap(compareBy({ name -> CONFERENCES.indexOfFirst { name.startsWith(it.id) } }, { divisionRank(it) }, { it }))
        Column(Modifier.fillMaxSize()) {
            ConferenceFilter(split, active) { sel = it }
            LazyVerticalGrid(
                GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = pagePadding(), end = pagePadding(), bottom = 24.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for ((name, list) in groups) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                            conferenceOfDivision(name, list.firstOrNull()?.conference)?.let { ConferenceMark(it, 22.dp); Spacer(Modifier.width(8.dp)) }
                            Text(name.uppercase(), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    items(list, key = { it.team.id }) { tl -> ClubCard(tl, s.favId == tl.team.id) { nav.team(tl.team.id) } }
                }
            }
        }
    }
}

/** A club tile: its colours as a soft wash, the crest, name, record and rating. */
@Composable
private fun ClubCard(tl: TeamListing, fav: Boolean, onClick: () -> Unit) {
    val t = tl.team
    FilledCard(onClick = onClick) {
        Box(Modifier.fillMaxWidth().drawBehind {
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(t.c1.copy(alpha = 0.45f), Color.Transparent)), Offset.Zero, Size(size.width, size.height * 0.7f))
        }) {
            Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TeamBadge(t, 64.dp)
                Spacer(Modifier.height(6.dp))
                Text(t.city.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(t.nickname.uppercase() + if (fav) " ★" else "", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tl.record + (tl.rating?.let { "  ·  OVR ${it.ovr}" } ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (t.placeholder) Tag("Provisional")
            }
        }
    }
}

internal val POS_ORDER = listOf("QB", "RB", "WR", "TE", "OL", "DL", "LB", "CB", "S", "K", "P")
internal val POS_NAME = mapOf("QB" to "Quarterbacks", "RB" to "Running backs", "WR" to "Wide receivers", "TE" to "Tight ends", "OL" to "Offensive line", "DL" to "Defensive line", "LB" to "Linebackers", "CB" to "Cornerbacks", "S" to "Safeties", "K" to "Kickers", "P" to "Punters")

@Composable
fun TeamScreen(id: String) {
    val s = LocalSettings.current
    val nav = LocalNav.current
    val ctx = LocalContext.current.applicationContext
    val loader = rememberLoad(id, s.season, s.base, staleFirst = true) { loadTeam(id, s.season) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val st = loader.state.value
    SetTitle((st as? Load.Ok)?.v?.s("name") ?: "Club")
    LoadView(loader) { t ->
        val team = teamOf(t)
        val rec = t.o("record"); val rating = ratingOf(t.o("rating"))
        val roster = t.a("roster").mapObjs { it }
        val schedule = t.a("schedule").mapObjs { gameOf(it) }
        val isFav = s.favId == team.id
        val div = t.o("division")
        val conf = conferenceOfDivision(div?.s("name") ?: "", div?.sn("conference"))
        val size = LocalWinSize.current
        val field = remember(t) { homeFieldOf(t) }
        val topItems: LazyListScope.() -> Unit = {
            item {
                Box(Modifier.padding(16.dp)) {
                    HeroPanel(glow = team.c1, glow2 = team.c2.copy(alpha = 0.6f)) {
                        Column(Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TeamBadge(team, 96.dp); Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        conf?.let { ConferenceMark(it, 18.dp); Spacer(Modifier.width(6.dp)) }
                                        Kicker(div?.s("name") ?: "", team.abbr, color = Color.White.copy(alpha = 0.75f))
                                    }
                                    Text(team.city.uppercase(), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.85f))
                                    Text(team.nickname.uppercase(), style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        rec?.let { Pill("${it.i("wins")}-${it.i("losses")}" + if (it.i("ties") > 0) "-${it.i("ties")}" else "") }
                                        rec?.sn("streak")?.takeIf { it != "—" }?.let { Pill(it) }
                                        if (team.placeholder) Pill("Provisional")
                                    }
                                }
                            }
                            if (rating != null) Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((label, v) in listOf("OVERALL" to rating.ovr, "OFFENSE" to rating.off, "DEFENSE" to rating.def)) {
                                    Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.1f)).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("$v", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                                        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                                    }
                                }
                            }
                            field?.let { HomeFieldRow(it, team.id) }
                        }
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (isFav) AppTonalButton(onClick = { s.changeFav(null, 0) }) { Icon(Icons.Filled.Star, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("My club") }
                    else AppButton(onClick = { s.changeFav(team.id, team.c1.toArgb()) }) { Icon(Icons.Filled.StarBorder, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Make my club") }
                    rec?.let { Text("PF ${it.i("pointsFor")} · PA ${it.i("pointsAgainst")}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (s.season == null) item { Box(Modifier.padding(16.dp)) { TeamOddsInline(ctx, team.id) } }
        }
        val tabRow: @Composable () -> Unit = { EqualTabs(listOf("Roster", "Schedule"), tab) { tab = it } }
        val bodyItems: LazyListScope.() -> Unit = {
            if (tab == 0) {
                for (pos in POS_ORDER) {
                    val list = roster.filter { it.s("position") == pos }.sortedByDescending { it.i("rating") }
                    if (list.isEmpty()) continue
                    item(key = "pos$pos") {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            PanelColumn {
                                PanelBand(POS_NAME[pos] ?: pos, "${list.size}")
                                list.forEachIndexed { i, p ->
                                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Row(Modifier.fillMaxWidth().clickable { nav.player(p.s("id")) }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${p.i("number")}", Modifier.width(34.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Column(Modifier.weight(1f)) {
                                            Text(p.s("name"), maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                                            Text("Age ${p.i("age")} · ${p.i("yearsPro")} yr${if (p.i("yearsPro") == 1) "" else "s"} pro", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        p.o("injury")?.let { inj ->
                                            Tag(if (inj.outForSeason()) "Out – season" else "Out ${inj.i("gamesLeft")}", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text("${p.i("rating")}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(34.dp), textAlign = TextAlign.End)
                                    }
                                }
                            }
                        }
                    }
                }
            } else item {
                Box(Modifier.padding(16.dp)) { if (schedule.isEmpty()) EmptyState(Icons.Filled.Event, "No games scheduled") else GameList(schedule) { nav.game(it.id) } }
            }
        }
        if (size == WinSize.Expanded) {
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(0.4f).fillMaxHeight(), contentPadding = PaddingValues(start = 8.dp, bottom = 24.dp)) { topItems() }
                Column(Modifier.weight(0.6f).fillMaxHeight()) {
                    tabRow()
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) { bodyItems() }
                }
            }
        } else CenteredContent(if (size == WinSize.Medium) 720.dp else 760.dp) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) { topItems(); item { tabRow() }; bodyItems() }
        }
    }
}

/** The club's home field, under its ratings. For a shared field it also names the club that owns it. */
@Composable
private fun HomeFieldRow(field: HomeField, teamId: String) {
    val s = LocalSettings.current
    val hostId = field.host?.takeIf { it != teamId }
    val host = if (hostId == null) null else {
        val teams = rememberLoad(hostId, s.season, s.base, staleFirst = true) { Api.v1("teams", s.season).a("teams").mapObjs { teamOf(it) } }
        (teams.state.value as? Load.Ok)?.v?.firstOrNull { it.id == hostId }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Stadium, null, Modifier.size(24.dp), tint = Color.White.copy(alpha = 0.85f))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("HOME FIELD", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
            Text(field.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
            val place = listOfNotNull(field.town, host?.let { "Shared with ${it.name}" }).joinToString(" · ")
            if (place.isNotEmpty()) Text(place, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
        }
    }
}

@Composable
private fun Pill(text: String) {
    Box(Modifier.clip(PillShape).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun TeamOddsInline(ctx: android.content.Context, id: String) {
    val s = LocalSettings.current
    val odds = rememberLoad(id, s.base) { OddsLoader.load(ctx) }
    val st = odds.state.value
    if (st is Load.Ok && st.v != null) TeamOddsCard(st.v, id, showHeader = false)
}

/* ---------------------------------------------------------------- stats: leaders and records */

@Composable
fun StatsScreen() {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val s = LocalSettings.current
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.background(MaterialTheme.colorScheme.background).padding(start = pagePadding(), end = pagePadding(), top = 12.dp)) {
            PageTitle(if (page == 0) "Leaders" else "Record book", "Stats", if (s.season != null) "Season ${s.season}" else "")
        }
        EqualTabs(listOf("Leaders", "Records"), page) { page = it }
        Box(Modifier.weight(1f)) { if (page == 0) LeadersList() else RecordsScreen() }
    }
}

@Composable
private fun LeadersList() {
    val s = LocalSettings.current
    val nav = LocalNav.current
    val size = LocalWinSize.current
    var cat by rememberSaveable { mutableStateOf("overview") }
    val overview = rememberLoad(s.season, s.base, staleFirst = true) { Api.v1("leaders", s.season, "limit" to 5) }
    LoadView(overview) { ov ->
        val cats = ov.o("categories") ?: JSONObject()
        val keys = cats.keyList()
        val active = if (cat == "overview" || cat in keys) cat else "overview"
        Column(Modifier.fillMaxSize()) {
            ScrollTabs(listOf("Overview") + keys.map { cats.o(it)?.s("label") ?: it }, if (active == "overview") 0 else keys.indexOf(active) + 1) { cat = if (it == 0) "overview" else keys[it - 1] }
            if (active == "overview") {
                val nonEmpty = keys.filter { (cats.o(it)?.a("leaders")?.length() ?: 0) > 0 }
                if (nonEmpty.isEmpty()) EmptyState(Icons.Filled.MilitaryTech, "No stats yet", "Leaders appear once games have been played.")
                else LazyVerticalGrid(
                    if (size == WinSize.Compact) GridCells.Fixed(1) else GridCells.Adaptive(340.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(pagePadding()),
                    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    for (k in nonEmpty) item(key = k) {
                        val c = cats.obj(k)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(c.s("label"), "Top 25") { cat = k }
                            LeaderList(c.a("leaders").mapObjs { it }.take(3), nav)
                        }
                    }
                }
            } else {
                val full = rememberLoad(active, s.season, s.base) { Api.v1("leaders", s.season, "category" to active, "limit" to 25) }
                LoadView(full) { r ->
                    val list = r.o("categories")?.o(active)?.a("leaders")?.mapObjs { it }.orEmpty()
                    if (list.isEmpty()) EmptyState(Icons.Filled.MilitaryTech, "No leaders yet")
                    else CenteredContent { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(pagePadding())) { item { LeaderList(list, nav) } } }
                }
            }
        }
    }
}

@Composable
private fun LeaderList(list: List<JSONObject>, nav: Nav) {
    val c = MaterialTheme.colorScheme
    FilledCard {
        Column {
            list.forEachIndexed { i, l ->
                if (i > 0) HorizontalDivider(color = c.outlineVariant)
                val first = l.i("rank") == 1
                val team = teamOf(l.obj("teamInfo"))
                Row(
                    Modifier.fillMaxWidth().then(if (first) Modifier.drawBehind {
                        drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(team.c1.copy(alpha = 0.35f), Color.Transparent)))
                    } else Modifier).clickable { nav.player(l.s("id")) }.padding(horizontal = 14.dp, vertical = if (first) 14.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${l.i("rank")}", Modifier.width(24.dp), style = MaterialTheme.typography.titleMedium, color = if (first) c.primary else c.onSurfaceVariant)
                    TeamBadge(team, if (first) 40.dp else 32.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.s("name"), maxLines = 1, style = if (first) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge)
                        Text("${l.s("position")} · ${team.abbr} · ${l.i("gamesPlayed")} GP", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    Text("%,d".format(l.i("value")), style = if (first) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}
