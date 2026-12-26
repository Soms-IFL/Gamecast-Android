package com.iflgamecast.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.Stadium
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/* ---------------------------------------------------------------- shared hero pieces */

fun situationText(situation: JSONObject?): String {
    if (situation == null) return ""
    val down = situation.i("down")
    return if (down in 1..4) "${ORD[down]} & ${situation.i("toGo")}" else situation.s("phase").replaceFirstChar { it.uppercase() }
}

/** One side of a hero matchup: crest, abbreviation and nickname, score, possession marker. */
@Composable
private fun HeroSide(t: Team, score: Int?, hasBall: Boolean, dim: Boolean, modifier: Modifier = Modifier, onTeam: (() -> Unit)? = null) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.clip(CircleShape).then(if (onTeam != null) Modifier.clickable(onClick = onTeam) else Modifier)) { TeamBadge(t, 70.dp) }
        Text(t.abbr, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1)
        Text(t.nickname.uppercase(), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
        if (score != null) Text("$score", style = MaterialTheme.typography.displayMedium, color = Color.White.copy(alpha = if (dim) 0.55f else 1f))
        Box(Modifier.height(18.dp)) { if (hasBall) Icon(Icons.Filled.SportsFootball, null, Modifier.size(16.dp), tint = Gold) }
    }
}

/** The game on air: both crests on navy with each team's colour glowing behind it, the clock and down, win probability, Watch live. */
@Composable
fun LiveHero(det: JSONObject, onOpen: () -> Unit, onWatch: () -> Unit) {
    val g = gameOf(det.obj("game"))
    val sit = det.o("situation")
    val wp = det.o("winProbability")?.d("home", 0.5)?.toFloat()
    val nav = LocalNav.current
    HeroPanel(glow = g.home.c1, glow2 = g.away.c1, onClick = onOpen) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LiveBadge("LIVE NOW")
                Spacer(Modifier.width(10.dp))
                Kicker(g.weekLabel, g.venue?.name ?: "", color = Color.White.copy(alpha = 0.7f))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HeroSide(g.away, g.away.score ?: 0, sit?.sn("possession") == g.away.id, false, Modifier.weight(1f)) { nav.team(g.away.id) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val q = sit?.i("quarter") ?: 0
                    if (q > 0) Text(qLabel(q), style = MaterialTheme.typography.titleLarge, color = LiveRed)
                    Text(sit?.s("clock") ?: "", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Text(situationText(sit).uppercase(), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
                }
                HeroSide(g.home, g.home.score ?: 0, sit?.sn("possession") == g.home.id, false, Modifier.weight(1f)) { nav.team(g.home.id) }
            }
            if (wp != null) { Spacer(Modifier.height(10.dp)); WinProbBar(g.away, g.home, wp, onDark = true) }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                HeroButton("Watch live", Icons.Filled.LiveTv, onWatch)
            }
        }
    }
}

/** The next game: crests, kickoff time and a countdown. */
@Composable
fun NextHero(g: Game, paused: Boolean, onOpen: () -> Unit) {
    val now by tickingNow()
    val nav = LocalNav.current
    HeroPanel(glow = g.home.c1, glow2 = g.away.c1, onClick = onOpen) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag("Up next", Color.White.copy(alpha = 0.14f), Color.White)
                Spacer(Modifier.width(10.dp))
                Kicker(g.weekLabel, g.venue?.name ?: "", color = Color.White.copy(alpha = 0.7f))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HeroSide(g.away, null, false, false, Modifier.weight(1f)) { nav.team(g.away.id) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val ms = g.startsAtMs
                    if (ms != null) {
                        Text(dayLabel(ms).uppercase(), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
                        Text(fmtTime(ms), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                        if (!paused) Text(countdownText(ms).also { now.hashCode() }, style = MaterialTheme.typography.titleMedium, color = Gold)
                        else Text("PAUSED", style = MaterialTheme.typography.labelLarge, color = Gold)
                    } else Text("TBD", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                }
                HeroSide(g.home, null, false, false, Modifier.weight(1f)) { nav.team(g.home.id) }
            }
        }
    }
}

@Composable
fun ChampionCard(team: Team, season: Int, onClick: () -> Unit) {
    HeroPanel(glow = team.c1, glow2 = Gold, onClick = onClick) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            TeamBadge(team, 64.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.EmojiEvents, null, Modifier.size(16.dp), tint = Gold); Spacer(Modifier.width(6.dp))
                    Kicker("Season $season", "IFL Bowl champions", color = Gold)
                }
                Text(team.name.uppercase(), style = MaterialTheme.typography.headlineSmall, color = Color.White)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White)
        }
    }
}

/* ---------------------------------------------------------------- playoff odds */

@Composable
fun OddsRows(t: TeamOdds, split: Boolean) {
    @Composable
    fun row(label: String, icon: ImageVector, v: Double) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(label.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text(pctText(v), style = MaterialTheme.typography.titleLarge)
            }
            LinearProgressIndicator(progress = { v.toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(6.dp), strokeCap = StrokeCap.Round,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        row("Make the playoffs", Icons.Filled.Flag, t.playoffs)
        if (split) row("Win the conference", Icons.Filled.Shield, t.conf)
        row("Reach the IFL Bowl", Icons.Filled.Stadium, t.bowl)
        row("Win the IFL Bowl", Icons.Filled.EmojiEvents, t.champ)
    }
}

@Composable
fun TeamOddsCard(o: OddsResult, id: String, showHeader: Boolean, onTeam: (() -> Unit)? = null) {
    val t = o.teams[id] ?: return
    val ref = o.refs[id]
    FilledCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (showHeader && ref != null) Row(Modifier.fillMaxWidth().then(if (onTeam != null) Modifier.clickable(onClick = onTeam) else Modifier), verticalAlignment = Alignment.CenterVertically) {
                TeamBadge(ref, 44.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Kicker("My team", "Title chances"); Text(ref.name.uppercase(), style = MaterialTheme.typography.titleLarge) }
                if (onTeam != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            } else Kicker("Title chances")
            OddsRows(t, o.split)
            val note = o.note(id)
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Loads the odds (once per change in games played) and shows the favourite team's card, a prompt, or a spinner. */
@Composable
fun FavoriteOddsCard(gamesPlayed: Int) {
    val s = LocalSettings.current
    val nav = LocalNav.current
    val ctx = LocalContext.current.applicationContext
    val fav = s.favId
    if (fav == null) {
        FilledCard(onClick = nav.settings) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Star, null, tint = MaterialTheme.colorScheme.onPrimary)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("FOLLOW YOUR CLUB", style = MaterialTheme.typography.titleLarge)
                    Text("Pick a club to colour the app, star its games and see its chances of winning the IFL Bowl.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
        }
        return
    }
    val odds = rememberLoad(fav, gamesPlayed, s.base) { OddsLoader.load(ctx) }
    when (val st = odds.state.value) {
        is Load.Loading -> FilledCard {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp); Spacer(Modifier.width(12.dp))
                Text("Working out your club's title chances…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        is Load.Ok -> st.v?.let { TeamOddsCard(it, fav, true) { nav.team(fav) } }
        is Load.Err -> Unit
    }
}

/* ---------------------------------------------------------------- score ticker */

private class StripItem(val game: Game, val label: String, val live: Boolean)

@Composable
private fun StripCard(it: StripItem, onClick: () -> Unit) {
    val g = it.game
    val c = MaterialTheme.colorScheme
    val favId = LocalSettings.current.favId
    Column(
        Modifier.width(132.dp).clip(RoundedCornerShape(10.dp)).background(c.surfaceContainerLow)
            .border(1.dp, if (it.live) LiveRed.copy(alpha = 0.7f) else c.outlineVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(it.label, style = MaterialTheme.typography.labelSmall, color = if (it.live) LiveRed else c.onSurfaceVariant, maxLines = 1)
        for (t in listOf(g.away, g.home)) {
            val lost = g.isFinal && g.winner != null && g.winner != t.id
            val tone = if (lost) c.onSurfaceVariant else c.onSurface
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamBadge(t, 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(t.abbr + if (favId == t.id) " ★" else "", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = tone, maxLines = 1)
                if (t.score != null) Text("${t.score}", style = MaterialTheme.typography.titleMedium, color = tone)
            }
        }
    }
}

/** The ticker across the top of Home: recent results, the live game, then what's next. Starts at the live / next game. */
@Composable
private fun ScoreStrip(d: HomeData, onGame: (String) -> Unit) {
    val items = ArrayList<StripItem>()
    for (g in d.finals.reversed()) items.add(StripItem(g, if (g.overtime) "FINAL/OT" else "FINAL", false))
    val firstCurrent = items.size
    d.live?.let { det ->
        val g = gameOf(det.obj("game"))
        val sit = det.o("situation")
        val q = sit?.i("quarter") ?: 0
        items.add(StripItem(g, "LIVE" + if (q > 0) " · ${qLabel(q)} ${sit?.s("clock") ?: ""}" else "", true))
    }
    for (g in d.upcoming) {
        if (d.live != null && g.id == d.live.o("game")?.s("id")) continue
        val ms = g.startsAtMs
        items.add(StripItem(g, if (ms != null) "${dayLabel(ms).uppercase()} ${fmtTime(ms)}" else "TBD", false))
    }
    if (items.isEmpty()) return
    val seen = HashSet<String>()
    items.retainAll { seen.add(it.game.id) }
    val current = firstCurrent.coerceAtMost(items.size - 1)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = current)
    // The strip rests at the live / next game and stays there as games start and finish, until you swipe it somewhere else. (The list alone
    // would hold on to the card it was showing: a live game added in front of that card ended up hidden off the left edge.)
    var resting by rememberSaveable { mutableStateOf(true) }
    val latestCurrent by rememberUpdatedState(current)
    LaunchedEffect(state) {
        state.interactionSource.interactions.collect { if (it is DragInteraction.Start) resting = false }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { moving -> if (!moving && !resting && state.firstVisibleItemIndex == latestCurrent) resting = true }
    }
    LaunchedEffect(items[current].game.id, current, resting) { if (resting) state.scrollToItem(current) }
    LazyRow(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background), state = state,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(items, key = { _, it -> it.game.id }) { _, it -> StripCard(it) { onGame(it.game.id) } }
    }
}

/* ---------------------------------------------------------------- headlines */

/** One story in the Home carousel, written from the league's own data (results, streaks, champions, the split). */
private class Story(val team: Team, val tag: String, val title: String, val body: String, val action: String, val gameId: String? = null, val timeline: Boolean = false)

private fun buildStories(finals: List<Game>, teams: List<TeamListing>, standings: JSONObject?, seasons: List<JSONObject>): List<Story> {
    val out = ArrayList<Story>()
    val ovr = teams.associate { it.team.id to (it.rating?.ovr ?: 0) }
    val byId = teams.associate { it.team.id to it.team }
    for (g in finals.take(3)) {
        val homeWon = (g.home.score ?: 0) > (g.away.score ?: 0)
        if ((g.home.score ?: 0) == (g.away.score ?: 0)) continue
        val w = if (homeWon) g.home else g.away; val l = if (homeWon) g.away else g.home
        val hi = maxOf(g.home.score ?: 0, g.away.score ?: 0); val lo = minOf(g.home.score ?: 0, g.away.score ?: 0)
        val margin = hi - lo
        val upset = (ovr[l.id] ?: 0) - (ovr[w.id] ?: 0) >= 4
        val verb = when { g.overtime -> "outlast"; margin >= 21 -> "rout"; margin <= 3 -> "edge"; else -> "beat" }
        out.add(Story(byId[w.id] ?: w, if (upset) "Upset" else "Result", "${w.city} $verb ${l.city}, $hi–$lo" + if (g.overtime) " in OT" else "",
            listOfNotNull(g.weekLabel, g.venue?.name).joinToString(" · ") + if (upset) ". The lower-rated club came out on top." else ".", "Replay game", g.id))
    }
    val rows = standings?.a("overall")?.mapObjs { it }.orEmpty()
    rows.mapNotNull { r -> Regex("^W(\\d+)$").find(r.s("streak"))?.groupValues?.get(1)?.toIntOrNull()?.let { n -> r to n } }
        .filter { it.second >= 3 }.maxByOrNull { it.second }?.let { (r, n) ->
            val t = teamOf(r.obj("team")); val team = byId[t.id] ?: t
            out.add(Story(team, "Streak", "${team.city} have won $n straight", "The ${team.nickname} are ${r.i("wins")}-${r.i("losses")} on the season.", "Meet the ${team.nickname}"))
        }
    seasons.firstOrNull { it.b("done") && it.o("champion") != null }?.let { se ->
        val t = teamOf(se.obj("champion")); val team = byId[t.id] ?: t
        out.add(Story(team, "Champions", "Defending champions: ${team.name}", "The Season ${se.i("number")} champions" + (se.o("runnerUp")?.let { " beat the ${it.s("name")} in the IFL Bowl." } ?: "."), "Meet the ${team.nickname}"))
    }
    if (teams.size >= 24) {
        val pick = teams.firstOrNull { it.team.id == "KYL" }?.team ?: teams.first().team
        out.add(Story(pick, "Realignment", "Two conferences, 24 clubs", "Twelve expansion clubs doubled the field. The OFC and RFC champions meet in the IFL Bowl.", "Explore the timeline", timeline = true))
    }
    return out
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Headlines(stories: List<Story>) {
    if (stories.isEmpty()) return
    val nav = LocalNav.current
    val pager = rememberPagerState(pageCount = { stories.size })
    LaunchedEffect(stories.size) {
        while (stories.size > 1) {
            delay(8000)
            if (pager.isScrollInProgress) continue          // being swiped right now
            // a swipe during the animation cancels it; that must not end the rotation
            try { pager.animateScrollToPage((pager.currentPage + 1) % stories.size) } catch (e: CancellationException) { currentCoroutineContext().ensureActive() }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(pager, pageSpacing = 12.dp) { i ->
            val st = stories[i]
            HeroPanel(Modifier.heightIn(min = 200.dp), glow = st.team.c1, glow2 = st.team.c2.copy(alpha = 0.5f)) {
                // the crest, big and cropped at the right edge, like the site's story art
                Box(Modifier.align(Alignment.CenterEnd).offset(x = 26.dp).graphicsLayer { alpha = 0.95f }) { TeamBadge(st.team, 150.dp) }
                Column(Modifier.fillMaxWidth(0.72f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            st.team.conference?.let { ConferenceMark(it, 18.dp); Spacer(Modifier.width(6.dp)) }
                            Kicker(st.team.city, st.tag, color = Color.White.copy(alpha = 0.75f))
                        }
                        Text(st.title.uppercase(), style = MaterialTheme.typography.headlineSmall, fontSize = 22.sp, lineHeight = 25.sp, color = Color.White, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        Text(st.body, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    HeroButton(st.action, if (st.gameId != null) Icons.Filled.PlayArrow else null) {
                        when {
                            st.gameId != null -> nav.watchAt(st.gameId, 0, -1)
                            st.timeline -> nav.timeline()
                            else -> nav.team(st.team.id)
                        }
                    }
                }
            }
        }
        if (stories.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(stories.size) { k ->
                Box(Modifier.padding(horizontal = 3.dp).size(width = if (k == pager.currentPage) 18.dp else 6.dp, height = 6.dp).clip(CircleShape)
                    .background(if (k == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
            }
        }
    }
}

/* ---------------------------------------------------------------- conference panels */

/** A conference with every club's crest by division (West, Central, East), like the site's front page. */
@Composable
fun ConferencePanel(confId: String?, title: String, teams: List<TeamListing>, onTeam: (String) -> Unit, onOpen: () -> Unit) {
    val conf = conferenceOf(confId)
    val divs = teams.groupBy { it.division }.toSortedMap(compareBy({ divisionRank(it) }, { it }))
    FilledCard {
        Column {
            Row(
                Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf((conf?.color ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.35f), Color.Transparent)))
                    .clickable(onClick = onOpen).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (conf != null) { ConferenceMark(conf.id, 36.dp); Spacer(Modifier.width(12.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(title.uppercase(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${teams.size} CLUBS · ${divs.size} DIVISIONS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
            for ((name, list) in divs) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name.substringAfterLast(' ').uppercase(), Modifier.width(62.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (tl in list) Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onTeam(tl.team.id) }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TeamBadge(tl.team, 34.dp)
                        Text(tl.team.abbr, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    repeat((4 - list.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- home */

/** The last [n] finished games, newest first (the API lists soonest first, so ask for the total and then the tail). */
internal suspend fun recentFinals(n: Int): List<Game> {
    val total = Api.v1("games", null, "status" to "final", "limit" to 1).i("total")
    if (total == 0) return emptyList()
    return Api.v1("games", null, "status" to "final", "limit" to n, "offset" to maxOf(0, total - n)).a("games").mapObjs { gameOf(it) }.reversed()
}

private class HomeData(val status: JSONObject, val live: JSONObject?, val upcoming: List<Game>, val finals: List<Game>)

private class LeagueBits(val teams: List<TeamListing>, val standings: JSONObject?, val seasons: List<JSONObject>)

@Composable
fun HomeScreen() {
    val s = LocalSettings.current
    val season = s.season
    if (season != null) { CenteredContent { ArchiveHome(season) }; return }
    val nav = LocalNav.current
    var state by remember(s.base) { mutableStateOf<Load<HomeData>>(Load.Loading) }
    var tick by remember(s.base) { mutableIntStateOf(0) }
    val bits = rememberLoad(s.base, staleFirst = true) {
        coroutineScope {
            val t = async { Api.v1("teams").a("teams").mapObjs { teamListingOf(it) } }
            val st = async { runCatching { Api.v1("standings") }.getOrNull() }
            val se = async { runCatching { Api.v1("seasons").a("seasons").mapObjs { it } }.getOrDefault(emptyList()) }
            LeagueBits(t.await(), st.await(), se.await())
        }
    }

    LaunchedEffect(s.base, tick) {
        var lists: Pair<List<Game>, List<Game>>? = null
        var listsAt = 0L
        var lastLive = false
        if (state !is Load.Ok) try {
            state = Load.Ok(withContext(cacheOnly) {
                val status = Api.v1("status")
                // the live game is only remembered while the app is running: coming back to Home shows it at once instead of "Up next"
                val live = if (status.o("live") != null) runCatching { Api.v1("games/live", null, "plays" to 8) }.getOrNull()?.takeIf { it.b("live") } else null
                HomeData(status, live, Api.v1("games", null, "status" to "scheduled", "limit" to 6).a("games").mapObjs { gameOf(it) }, recentFinals(6))
            })
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        while (true) {
            var live = false
            try {
                val data = coroutineScope {
                    val statusD = async { Api.v1("status") }
                    val liveD = async { Api.v1("games/live", null, "plays" to 8) }
                    val needLists = lists == null || System.currentTimeMillis() - listsAt > 30_000
                    val upD = if (needLists) async { Api.v1("games", null, "status" to "scheduled", "limit" to 6).a("games").mapObjs { gameOf(it) } } else null
                    val finD = if (needLists) async { recentFinals(6) } else null
                    val status = statusD.await()
                    live = status.o("live") != null
                    val det = liveD.await().takeIf { live && it.b("live") }
                    if (upD != null && finD != null) { lists = upD.await() to finD.await(); listsAt = System.currentTimeMillis() }
                    if (live != lastLive) { listsAt = 0L; lastLive = live }
                    HomeData(status, det, lists!!.first, lists!!.second)
                }
                state = Load.Ok(data)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (state !is Load.Ok) state = Load.Err(e)
            }
            delay(if (live) 4000 else 15000)
        }
    }

    when (val st = state) {
        is Load.Loading -> ScreenSkeleton()
        is Load.Err -> ErrorState(st.e) { state = Load.Loading; tick++ }
        is Load.Ok -> {
            val d = st.v
            val status = d.status
            val seasonObj = status.o("season")
            val done = seasonObj?.b("done") == true
            val next = status.o("next")?.let { gameOf(it) }
            val lb = (bits.state.value as? Load.Ok)?.v
            val size = LocalWinSize.current
            val main: LazyListScope.() -> Unit = {
                item {
                    PageTitle("League home", "International Football League", seasonObj?.let { "Season ${it.i("number")}" } ?: "") {
                        if (status.b("paused")) Row(
                            Modifier.clip(PillShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, PillShape).padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.PauseCircle, null, Modifier.size(14.dp), tint = Gold); Spacer(Modifier.width(5.dp))
                            Text("SCHEDULE PAUSED", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (d.live != null) {
                    val gid = d.live.o("game")?.s("id") ?: ""
                    item { LiveHero(d.live, { nav.game(gid) }, { nav.watch(gid) }) }
                    val plays = d.live.a("recentPlays").mapObjs { playOf(it) }.takeLast(4).reversed()
                    val lg = gameOf(d.live.obj("game"))
                    if (plays.isNotEmpty()) item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader("Latest plays", "Play-by-play") { nav.game(gid) }
                            FilledCard { Column(Modifier.padding(4.dp)) { plays.forEach { PlayItem(it, lg) } } }
                        }
                    }
                } else if (done) {
                    seasonObj?.o("champion")?.let { ch -> item { ChampionCard(teamOf(ch), seasonObj.i("number")) { nav.team(ch.s("id")) } } }
                } else if (next != null) {
                    item { NextHero(next, status.b("paused")) { nav.game(next.id) } }
                } else item {
                    FilledCard { EmptyState(Icons.Filled.EventBusy, "No game on air", status.sn("nextSeasonStartsAt")?.let { "The next season starts soon." } ?: "Nothing is scheduled right now.") }
                }
                if (lb != null) {
                    val stories = buildStories(d.finals, lb.teams, lb.standings, lb.seasons)
                    if (stories.isNotEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { SectionHeader("Headlines"); Headlines(stories) } }
                }
                if (!done) item { FavoriteOddsCard(seasonObj?.i("gamesPlayed") ?: 0) }
            }
            val side: LazyListScope.() -> Unit = {
                val up = d.upcoming.filter { !(next != null && it.id == next.id && d.live == null) }.take(4)
                if (up.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { SectionHeader("Coming up", "Scores", nav.toGames); GameList(up) { nav.game(it.id) } }
                }
                if (d.finals.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { SectionHeader("Latest results", "Scores", nav.toGames); GameList(d.finals.take(4)) { nav.game(it.id) } }
                }
                if (lb != null && lb.teams.isNotEmpty()) {
                    val byConf = lb.teams.groupBy { it.conference }
                    if (byConf.keys.any { it != null }) {
                        for (conf in CONFERENCES) byConf[conf.id]?.let { list ->
                            item(key = "conf${conf.id}") { ConferencePanel(conf.id, conf.name, list, nav.team, nav.toStandings) }
                        }
                    } else item(key = "conf") { ConferencePanel(null, "The league", lb.teams, nav.team, nav.toStandings) }
                }
                item { TimelineCard(nav.timeline) }
                if (seasonObj != null) item { SeasonCard(status, seasonObj) }
            }
            Column(Modifier.fillMaxSize()) {
                ScoreStrip(d) { nav.game(it) }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (size == WinSize.Expanded) Row(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.weight(1.1f).fillMaxHeight(), contentPadding = PaddingValues(start = 24.dp, top = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { main() }
                        LazyColumn(Modifier.weight(0.9f).fillMaxHeight(), contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { side() }
                    } else CenteredContent(if (size == WinSize.Medium) 720.dp else 900.dp) {
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = pagePadding(), end = pagePadding(), top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { main(); side() }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineCard(onOpen: () -> Unit) {
    HeroPanel(glow = MaterialTheme.colorScheme.primary, glow2 = Color(0xFFE0403A), onClick = onOpen) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.AutoStories, null, tint = Color.White)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Kicker("International Football League", "Est. 2025", color = Color.White.copy(alpha = 0.7f))
                Text("IFL TIMELINE", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text("Eight founding clubs. One breakaway. Two conferences.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White)
        }
    }
}

@Composable
private fun SeasonCard(status: JSONObject, season: JSONObject) {
    val played = season.i("gamesPlayed"); val total = season.i("gamesTotal")
    val bits = ArrayList<String>()
    if (season.b("done") && season.hasValue("champion")) bits.add("Season complete")
    else isoMs(status.sn("estimatedSeasonEnd"))?.let { ms -> bits.add("Est. finish ${dayLabel(ms)} ${fmtTime(ms)}") }
    isoMs(status.sn("nextSeasonStartsAt"))?.let { ms -> bits.add("Next season ${dayLabel(ms)} ${fmtTime(ms)}") }
    FilledCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Kicker(if (season.b("playoffsStarted")) "Playoffs under way" else "Regular season")
                    Text("SEASON ${season.i("number")}", style = MaterialTheme.typography.headlineSmall)
                }
                Text("$played / $total", style = MaterialTheme.typography.titleLarge)
                Text(" GAMES", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
            }
            LinearProgressIndicator(progress = { if (total > 0) played.toFloat() / total else 0f }, Modifier.fillMaxWidth().height(6.dp), strokeCap = StrokeCap.Round,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
            if (bits.isNotEmpty()) Text(bits.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ArchiveHome(season: Int) {
    val s = LocalSettings.current
    val nav = LocalNav.current
    val loader = rememberLoad(season, s.base) { Api.v1("seasons/$season") }
    LoadView(loader) { d ->
        val champ = d.o("champion")?.let { teamOf(it) }
        val bowl = d.o("iflBowl")?.let { gameOf(it) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                PageTitle("Season $season", "International Football League", "Archive") {
                    AppOutlinedButton(onClick = { s.season = null }) { Text("Current season") }
                }
            }
            if (champ != null) item { ChampionCard(champ, season) { nav.team(champ.id) } }
            if (bowl != null) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("IFL Bowl", "Replay") { nav.watch(bowl.id) }
                    GameList(listOf(bowl)) { nav.game(it.id) }
                }
            }
            item { SectionHeader("Final standings", "Full table", nav.toStandings) }
            for (dv in d.a("standings").mapObjs { it }) item {
                FilledCard {
                    Column {
                        PanelBand(dv.s("name"), lead = conferenceOfDivision(dv.s("name"), dv.sn("conference"))?.let { c -> { ConferenceMark(c, 18.dp) } })
                        dv.a("teams").mapObjs { it }.forEachIndexed { i, r ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            val t = teamOf(r.obj("team"))
                            Row(Modifier.fillMaxWidth().clickable { nav.team(t.id) }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${r.i("rank")}", Modifier.width(24.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TeamBadge(t, 30.dp); Spacer(Modifier.width(10.dp))
                                Text(t.name, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                                Text("${r.i("wins")}-${r.i("losses")}" + if (r.i("ties") > 0) "-${r.i("ties")}" else "", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
                            }
                        }
                    }
                }
            }
        }
    }
}
