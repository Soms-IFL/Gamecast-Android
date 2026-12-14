package com.iflgamecast.app

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject

/*
 * The league's story, as the site tells it on its Timeline page: the founding eight, each season's champion (with the Bowl to replay),
 * the breakaway that split the league into two conferences, and the season in progress. Built from /api/v1/seasons and the teams list,
 * so new seasons appear on their own.
 */

private val ORIGINAL_EIGHT = listOf("MIS", "LAI", "GHB", "PAR", "DEN", "KYL", "ASH", "ARG")
private val BREAKAWAY_SIX = listOf("MIS", "PAR", "LAI", "MON", "BRV", "NWT")
private val RFC_FOUNDERS = BREAKAWAY_SIX + "KYL"
private val OFC_STAYED = listOf("NSO", "ASH", "ARG", "DEN", "GHB")

private class TimelineData(val seasons: List<JSONObject>, val details: Map<Int, JSONObject>, val teams: Map<String, Team>, val status: JSONObject?)

private class Chapter(val key: String, val label: String, val body: @Composable () -> Unit)

@Composable
fun TimelineScreen() {
    val s = LocalSettings.current
    val nav = LocalNav.current
    val loader = rememberLoad(s.base, staleFirst = true) {
        coroutineScope {
            val seasons = Api.v1("seasons").a("seasons").mapObjs { it }.sortedBy { it.i("number") }
            val teamsD = async { Api.v1("teams").a("teams").mapObjs { teamOf(it) }.associateBy { it.id } }
            val statusD = async { runCatching { Api.v1("status") }.getOrNull() }
            val details = seasons.filter { it.b("done") }.map { se -> async { se.i("number") to runCatching { Api.v1("seasons/${se.i("number")}") }.getOrNull() } }.awaitAll()
                .mapNotNull { (n, d) -> d?.let { n to it } }.toMap()
            TimelineData(seasons, details, teamsD.await(), statusD.await())
        }
    }
    LoadView(loader) { d ->
        val chapters = ArrayList<Chapter>()
        chapters.add(Chapter("origin", "Founding") { Founding(d.teams) })
        for (se in d.seasons) {
            val n = se.i("number")
            if (n >= 5 && d.teams.size >= 24 && chapters.none { it.key == "split" }) chapters.add(Chapter("split", "The split") { Split(d.teams) })
            chapters.add(Chapter("s$n", "Season $n") { SeasonChapter(se, d.details[n], d.teams, d.status, nav) })
        }
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val first by remember { derivedStateOf { list.firstVisibleItemIndex } }
        Column(Modifier.fillMaxSize()) {
            LazyRow(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(chapters) { i, c ->
                    val on = first == i + 1 || (i == 0 && first == 0)
                    TabCell(c.label, on) { scope.launch { list.animateScrollToItem(i + 1) } }
                }
            }
            CenteredContent {
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = pagePadding(), end = pagePadding(), bottom = 32.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    item { TimelineHero() }
                    for (c in chapters) item(key = c.key) { c.body() }
                }
            }
        }
    }
}

@Composable
private fun TimelineHero() {
    HeroPanel(glow = Color(0xFF2F6FE4), glow2 = Color(0xFFE0403A)) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Kicker("International Football League", "Est. 2025", color = Color.White.copy(alpha = 0.7f))
                Text("IFL TIMELINE", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                Text("Eight founding clubs. One breakaway. Two conferences.", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
            }
            Image(painterResource(R.drawable.ifl_logo), "IFL", Modifier.height(84.dp))
        }
    }
}

/** A chapter: a dot on the timeline's rail, the date line, the title and the copy, then whatever the chapter adds. */
@Composable
private fun ChapterFrame(date: String, title: String, copy: String, extra: @Composable () -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    Row {
        Column(Modifier.width(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 4.dp).size(14.dp).clip(CircleShape).background(c.primary))
            Box(Modifier.width(2.dp).height(60.dp).background(c.outlineVariant))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Kicker(date, color = c.primary)
            Text(title.uppercase(), style = MaterialTheme.typography.headlineSmall)
            Text(copy, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            extra()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClubChips(ids: List<String>, teams: Map<String, Team>) {
    val nav = LocalNav.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (id in ids) {
            val t = teams[id] ?: continue
            Row(
                Modifier.clip(PillShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { nav.team(id) }.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TeamBadge(t, 26.dp); Spacer(Modifier.width(6.dp))
                Text(t.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Founding(teams: Map<String, Team>) {
    ChapterFrame(
        "January 29, 2025", "The league begins in Fernopolis",
        "The Fernopolis Boulders founded the International Football League. They later moved to Miskauga, where the club would lead the push to reshape the league it had started.",
    ) {
        Text("THE ORIGINAL EIGHT", style = MaterialTheme.typography.titleMedium)
        Text("All eight clubs played in the International Football Conference (IFC). These are the founding franchises under their current names.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ClubChips(ORIGINAL_EIGHT, teams)
    }
}

@Composable
private fun Split(teams: Map<String, Team>) {
    ChapterFrame(
        "Between Seasons 4 and 5", "Miskauga leads the breakaway",
        "The Boulders believed the IFC gave its perennial contenders too much influence. Parikia, Laiyford, Montford, Bradyville and Newtown joined Miskauga in calling for a conference of their own.",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (id in BREAKAWAY_SIX) teams[id]?.let { TeamBadge(it, 44.dp) } }
        Text("KYLETON BECOMES THE SEVENTH", style = MaterialTheme.typography.titleMedium)
        Text("The Polar Bears had the second-best point differential across the first four seasons, including the playoffs, yet never reached the Bowl. Still stung by their losses to the Silvers, they sided with the six.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((conf, ids, note) in listOf(Triple("OFC", OFC_STAYED, "The IFC took a new name. Five clubs stayed."), Triple("RFC", RFC_FOUNDERS, "Seven clubs left the IFC to form the RFC."))) {
            FilledCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ConferenceMark(conf, 36.dp); Spacer(Modifier.width(10.dp))
                        Column {
                            Text((conferenceOf(conf)?.name ?: conf).uppercase(), style = MaterialTheme.typography.titleMedium)
                            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    ClubChips(ids, teams)
                }
            }
        }
    }
}

/** The story of a finished season (from the site's own telling where it has one), or the progress of the one under way. */
@Composable
private fun SeasonChapter(se: JSONObject, detail: JSONObject?, teams: Map<String, Team>, status: JSONObject?, nav: Nav) {
    val s = LocalSettings.current
    val n = se.i("number")
    val champ = se.o("champion")?.let { teamOf(it) }
    val runner = se.o("runnerUp")?.let { teamOf(it) }
    val clubs = detail?.a("teams")?.length() ?: if (n == 1) 8 else if (n <= 4) 12 else teams.size
    if (champ != null) {
        val bowl = detail?.o("iflBowl")?.let { gameOf(it) }
        var title = champ.city + if (n == 1) " wins the first IFL Bowl" else " lifts the trophy"
        var copy = "The ${champ.name} beat the ${runner?.name ?: "other finalist"} in the IFL Bowl."
        when {
            n == 1 && champ.id == "ARG" -> copy = "Argiroupolis edged Kyleton 30–27 in the semifinal and went on to beat ${runner?.city ?: "Ashford"} for the inaugural title. For the Polar Bears, that three-point loss would linger for years."
            n == 2 && champ.id == "MON" && runner?.id == "BRV" -> { title = "Two newcomers reach the Bowl"; copy = "Four clubs joined the original eight. Two of them, Montford and Bradyville, made the final in their first season. The Monarchs took the trophy home." }
            n == 3 && champ.id == "ARG" -> copy = "The defending champion Monarchs took the Silvers to overtime in the semifinal. Argiroupolis survived, then beat ${runner?.city ?: "their opponent"} in the Bowl."
            n == 4 && champ.id == "NSO" -> { title = "New Southington closes the IFC era"; copy = "The Skylines knocked out defending champion Argiroupolis in the semifinal. Their win over ${runner?.city ?: "their opponent"} made them the last champions of the single-conference league." }
        }
        ChapterFrame("Season $n  /  $clubs clubs", title, copy) {
            HeroPanel(glow = champ.c1, glow2 = Gold) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(champ, 64.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.EmojiEvents, null, Modifier.size(14.dp), tint = Gold); Spacer(Modifier.width(4.dp))
                            Kicker("IFL Bowl", "Season $n", color = Gold)
                        }
                        Text(champ.name.uppercase(), style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (bowl != null) {
                            val hi = maxOf(bowl.home.score ?: 0, bowl.away.score ?: 0); val lo = minOf(bowl.home.score ?: 0, bowl.away.score ?: 0)
                            Text("$hi–$lo${if (bowl.overtime) " OT" else ""} vs. ${runner?.name ?: ""}", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(onClick = { nav.watchAt("P-F", n, -1) }) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Replay Bowl") }
                AppOutlinedButton(onClick = { s.season = n; nav.toStandings() }) { Text("Standings") }
            }
        }
    } else {
        val st = status?.o("season")
        val played = st?.i("gamesPlayed") ?: 0; val total = st?.i("gamesTotal") ?: 0
        val two = teams.size >= 24
        ChapterFrame(
            "Season $n  /  ${teams.size} clubs", if (two) "The first two-conference season" else "The season so far",
            if (two) "Twelve expansion clubs doubled the field. Each conference has a West, Central and East division of four clubs. The OFC and RFC champions will meet in the IFL Bowl."
            else "The league has completed $played games this season.",
        ) {
            FilledCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$played / $total REGULAR-SEASON GAMES" + if (status?.b("paused") == true) " · PAUSED" else "", style = MaterialTheme.typography.labelLarge)
                    LinearProgressIndicator(progress = { if (total > 0) played.toFloat() / total else 0f }, Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), strokeCap = StrokeCap.Round)
                }
            }
            AppOutlinedButton(onClick = { s.season = null; nav.toGames() }) { Text("Season $n scores") }
        }
    }
}
