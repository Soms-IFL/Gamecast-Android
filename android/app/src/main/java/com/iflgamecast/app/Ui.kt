package com.iflgamecast.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/* ---------------------------------------------------------------- formatting */

private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")
private val DAY_LONG_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d")

fun fmtTime(ms: Long): String = TIME_FMT.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

fun dayLabel(ms: Long, long: Boolean = false): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (d) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> (if (long) DAY_LONG_FMT else DAY_FMT).format(d)
    }
}

fun countdownText(ms: Long): String {
    val s = ((ms - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    if (s <= 0) return "Starting…"
    val h = s / 3600; val m = s % 3600 / 60; val sec = s % 60
    return when {
        h >= 48 -> "${h / 24} days"
        h > 0 -> "${h}h %02dm".format(m)
        else -> "$m:%02d".format(sec)
    }
}

fun pctText(x: Double): String = when {
    x >= 1.0 -> "100%"
    x <= 0.0 -> "0%"
    x >= 0.995 -> ">99%"
    x < 0.005 -> "<1%"
    else -> "${Math.round(x * 100)}%"
}

fun mmss(sec: Int): String = "${sec / 60}:%02d".format(sec % 60)
fun fmtClock(sec: Float): String { val s = Math.max(0, Math.round(sec)); return "${s / 60}:%02d".format(s % 60) }

fun readableOn(c: Color): Color = if (c.red * 0.2126f + c.green * 0.7152f + c.blue * 0.0722f > 0.55f) Color(0xFF111111) else Color.White

/** An ISO time from the API as epoch ms (null when missing or unreadable). */
fun isoMs(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

/** A ticking value, refreshed every second (countdowns). */
@Composable
fun tickingNow(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) { value = System.currentTimeMillis(); delay(1000) }
}

/* ---------------------------------------------------------------- loading helpers */

sealed class Load<out T> {
    object Loading : Load<Nothing>()
    class Ok<T>(val v: T) : Load<T>()
    class Err(val e: Throwable) : Load<Nothing>()
}

class Loader<T>(val state: State<Load<T>>, val reload: () -> Unit)

/** Runs [block] when [keys] change (and every [pollMs] if > 0), exposing Loading / Ok / Err. A failed refresh keeps the last good value. */
@Composable
fun <T> rememberLoad(vararg keys: Any?, pollMs: Long = 0L, staleFirst: Boolean = false, block: suspend () -> T): Loader<T> {
    val state = remember(*keys) { mutableStateOf<Load<T>>(Load.Loading) }
    var tick by remember(*keys) { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(*keys, tick) {
        if (staleFirst) {
            // show what was stored last time straight away (if it's all there), then refresh below
            try { state.value = Load.Ok(withContext(cacheOnly) { block() }) } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        }
        suspend fun load() {
            try {
                state.value = Load.Ok(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (state.value !is Load.Ok) state.value = Load.Err(e)
            }
        }
        // polling stops while the app is in the background and starts again, at once, when it returns
        if (pollMs <= 0) load()
        else lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { load(); delay(pollMs) } }
    }
    return Loader(state) { state.value = Load.Loading; tick++ }
}

@Composable
fun <T> LoadView(loader: Loader<T>, content: @Composable (T) -> Unit) {
    when (val st = loader.state.value) {
        is Load.Loading -> ScreenSkeleton()
        is Load.Err -> ErrorState(st.e, loader.reload)
        is Load.Ok -> content(st.v)
    }
}

/** Like LoadView but sized to its content (for use inside a list item). */
@Composable
fun <T> LoadViewInline(loader: Loader<T>, content: @Composable (T) -> Unit) {
    when (val st = loader.state.value) {
        is Load.Loading -> LoadingBox(Modifier.fillMaxWidth().height(120.dp))
        is Load.Err -> Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(st.e.message ?: "Something went wrong", color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.material3.TextButton(onClick = loader.reload) { Text("Try again") }
        }
        is Load.Ok -> content(st.v)
    }
}

/** Placeholder panels that pulse while a screen loads, so the page has its shape before the data arrives. */
@Composable
fun ScreenSkeleton(rows: Int = 6) {
    val alpha by rememberInfiniteTransition(label = "skeleton").animateFloat(
        0.35f, 0.85f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha",
    )
    val tone = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(rows) {
            Box(Modifier.fillMaxWidth().height(if (it == 0) 150.dp else 72.dp).graphicsLayer { this.alpha = alpha }.background(tone, CardShape))
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun ErrorState(e: Throwable, onRetry: () -> Unit) {
    val title: String; val body: String
    if (e is ApiException && e.code == 0) {
        title = "Can't reach the server"; body = "The app couldn't connect to ${Api.base}. Check your connection or the server address in settings."
    } else if (e is ApiException && e.code == 404) {
        title = "Not found"; body = e.message ?: "The server doesn't have that."
    } else {
        title = "Something went wrong"; body = e.message ?: ""
    }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Filled.CloudOff, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        Text(title.uppercase(), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        AppButton(onClick = onRetry) { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Try again") }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/* ---------------------------------------------------------------- crests and marks */

/**
 * A club crest. The crests are transparent artwork, shown as they are; until one has loaded (or if a club has none) a rounded tile in the
 * club's colours with its abbreviation stands in.
 */
@Composable
fun TeamBadge(t: Team, size: Dp) {
    val ctx = LocalContext.current
    val big = size > 40.dp
    val logoUrl = t.logoUrl
    var loaded by remember(logoUrl, big) { mutableStateOf(logoUrl != null && Logos.isCached(ctx, logoUrl, big)) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (!loaded) Box(
            Modifier.fillMaxSize(0.86f).clip(RoundedCornerShape(size * 0.26f)).background(Brush.linearGradient(listOf(t.c1, t.c1.darker(0.6f))))
                .border(BorderStroke((size.value / 22f).coerceIn(1f, 3f).dp, t.c2.copy(alpha = 0.8f)), RoundedCornerShape(size * 0.26f)),
            contentAlignment = Alignment.Center,
        ) { Text(t.abbr, color = readableOn(t.c1), fontSize = (size.value * 0.27f).sp, fontFamily = HeadingFamily, maxLines = 1) }
        if (logoUrl != null) AsyncImage(
            model = remember(logoUrl, big) { Logos.request(ctx, logoUrl, big) }, contentDescription = t.name, contentScale = ContentScale.Fit,
            onSuccess = { loaded = true }, modifier = Modifier.fillMaxSize(),
        )
    }
}

fun Color.darker(f: Float) = Color(red * f, green * f, blue * f, alpha)

/** A conference's crest (served by the site at /conferences/OFC.svg), or a coloured tile with its initials. */
@Composable
fun ConferenceMark(id: String?, size: Dp) {
    val conf = conferenceOf(id) ?: return
    val ctx = LocalContext.current
    val confUrl = Api.base + "/conferences/${conf.id}.svg"
    var loaded by remember(conf.id, size > 40.dp) { mutableStateOf(Logos.isCached(ctx, confUrl, size > 40.dp)) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (!loaded) Box(Modifier.fillMaxSize(0.9f).clip(RoundedCornerShape(size * 0.22f)).background(conf.color), contentAlignment = Alignment.Center) {
            Text(conf.short, color = Color.White, fontSize = (size.value * 0.3f).sp, fontFamily = HeadingFamily)
        }
        AsyncImage(
            model = remember(confUrl, size > 40.dp) { Logos.request(ctx, confUrl, size > 40.dp) }, contentDescription = conf.name,
            contentScale = ContentScale.Fit, onSuccess = { loaded = true }, modifier = Modifier.fillMaxSize(),
        )
    }
}

/* ---------------------------------------------------------------- small components */

@Composable
fun Tag(text: String, container: Color = MaterialTheme.colorScheme.surfaceContainerHighest, content: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Surface(color = container, contentColor = content, shape = PillShape) {
        Text(text.uppercase(), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** Red "LIVE" pill with a pulsing dot. */
@Composable
fun LiveBadge(text: String = "LIVE") {
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "dot")
    Surface(color = LiveRed, contentColor = Color.White, shape = PillShape) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).graphicsLayer { alpha = pulse }.clip(CircleShape).background(Color.White))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** The small "International Football League / Season 5" line above page titles and heroes. */
@Composable
fun Kicker(vararg parts: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(parts.filter { it.isNotEmpty() }.joinToString("  /  ").uppercase(), style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Section title: an accent slash and bold italic capitals, with an optional action link. */
@Composable
fun SectionHeader(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(18.dp).graphicsLayer { rotationZ = 14f }.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(10.dp))
            Text(title.uppercase(), style = MaterialTheme.typography.titleLarge, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (actionLabel != null && onAction != null) Row(
            Modifier.clip(PillShape).clickable(onClick = onAction).padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(actionLabel.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A page title in the broadcast style: kicker, then big italic capitals. */
@Composable
fun PageTitle(title: String, vararg kicker: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (kicker.isNotEmpty()) Kicker(*kicker)
            Text(title.uppercase(), style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** A panel: the app's card, a rounded surface with a hairline edge. */
@Composable
fun FilledCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color = MaterialTheme.colorScheme.surfaceContainerLow, content: @Composable () -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = color)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) Card(onClick, modifier.fillMaxWidth(), colors = colors, shape = CardShape, border = border) { content() }
    else Card(modifier.fillMaxWidth(), colors = colors, shape = CardShape, border = border) { content() }
}

/** A navy hero panel with a glow in [glow] (a team's colour) behind its content; dark in both themes, like the site's feature cards. */
@Composable
fun HeroPanel(modifier: Modifier = Modifier, glow: Color = MaterialTheme.colorScheme.primary, glow2: Color? = null, onClick: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    val base = HeroNavy
    Box(
        modifier.fillMaxWidth().clip(CardShape)
            .background(Brush.linearGradient(listOf(base, Color(0xFF09132A))))
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width * 0.92f, size.height * 0.1f), radius = size.width * 0.65f), size.width * 0.65f, Offset(size.width * 0.92f, size.height * 0.1f))
                if (glow2 != null) drawCircle(Brush.radialGradient(listOf(glow2.copy(alpha = 0.45f), Color.Transparent), center = Offset(size.width * 0.05f, size.height * 0.95f), radius = size.width * 0.6f), size.width * 0.6f, Offset(size.width * 0.05f, size.height * 0.95f))
            }
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)), CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        content = content,
    )
}

/** A grey band naming a group of rows inside a panel (a date, a division). */
@Composable
fun PanelBand(text: String, trailing: String? = null, lead: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (lead != null) { lead(); Spacer(Modifier.width(8.dp)) }
        Text(text.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) Text(trailing.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A scoreboard row: both teams with crests and scores (winner bright, loser dimmed), then the status column. */
@Composable
fun GameRow(g: Game, detail: Boolean = true, onClick: () -> Unit) {
    val s = LocalSettings.current
    val c = MaterialTheme.colorScheme
    val line = c.outlineVariant
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).drawBehind {
            val x = size.width - 92.dp.toPx()
            drawLine(line, Offset(x, 10.dp.toPx()), Offset(x, size.height - 10.dp.toPx()), 1.dp.toPx())
            if (g.isLive) drawRect(LiveRed, Offset.Zero, androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in listOf(g.away, g.home)) {
                val won = g.isFinal && g.winner == t.id
                val lost = g.isFinal && g.winner != null && g.winner != t.id
                val tone = if (lost) c.onSurfaceVariant else c.onSurface
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(t, 30.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(t.abbr, Modifier.width(44.dp), style = MaterialTheme.typography.titleMedium, color = tone, maxLines = 1)
                    Text(
                        t.nickname + if (s.favId == t.id) "  ★" else "", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant,
                    )
                    if (t.score != null) {
                        if (won) Text("◀", Modifier.padding(end = 6.dp), fontSize = 9.sp, color = c.primary)
                        Text("${t.score}", Modifier.width(34.dp), style = MaterialTheme.typography.titleLarge, color = tone, textAlign = TextAlign.End, fontWeight = if (won) FontWeight.Black else FontWeight.Bold)
                    }
                }
            }
        }
        Column(Modifier.width(92.dp).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            when {
                g.isLive -> { LiveBadge(); if (detail) Text(g.weekLabel.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                g.isFinal -> {
                    Text(if (g.overtime) "FINAL/OT" else "FINAL", style = MaterialTheme.typography.labelLarge)
                    if (detail) Text(g.weekLabel.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                else -> {
                    val ms = g.startsAtMs
                    if (ms != null) {
                        Text(fmtTime(ms), style = MaterialTheme.typography.labelLarge)
                        if (detail) Text(dayLabel(ms).uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1)
                    } else Text("TBD", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                }
            }
        }
    }
}

/** A panel of scoreboard rows, optionally under a band (a date or a round). */
@Composable
fun GameList(games: List<Game>, header: String? = null, detail: Boolean = true, onGame: (Game) -> Unit) {
    FilledCard {
        Column {
            if (header != null) PanelBand(header)
            games.forEachIndexed { i, g ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                GameRow(g, detail) { onGame(g) }
            }
        }
    }
}

/** Both teams' chances (away, home) in whole percent, always adding up to 100. */
internal fun winPercents(homeProb: Float): Pair<Int, Int> = Math.round(homeProb.coerceIn(0f, 1f) * 100).let { (100 - it) to it }

/** Win-probability bar split between the two teams' colours. */
@Composable
fun WinProbBar(away: Team, home: Team, homeProb: Float, label: String = "Win probability", onDark: Boolean = false) {
    val p = homeProb.coerceIn(0f, 1f)
    val (awayPct, homePct) = winPercents(p)
    val muted = if (onDark) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth().height(8.dp).clip(PillShape).background(if (onDark) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerHighest), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (1f - p > 0.001f) Box(Modifier.weight(1f - p).fillMaxSize().background(away.c1))
            if (p > 0.001f) Box(Modifier.weight(p).fillMaxSize().background(home.c1))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${away.abbr} $awayPct%", style = MaterialTheme.typography.labelMedium, color = muted)
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = muted)
            Text("$homePct% ${home.abbr}", style = MaterialTheme.typography.labelMedium, color = muted)
        }
    }
}

@Composable
fun PlayItem(p: Play, game: Game?, highlight: Boolean = p.scoringTeam != null) {
    val c = MaterialTheme.colorScheme
    val scorer = game?.let { g -> listOf(g.home, g.away).firstOrNull { it.id == p.scoringTeam } }
    Row(
        Modifier.fillMaxWidth()
            .then(if (highlight) Modifier.background(Brush.horizontalGradient(listOf((scorer?.c1 ?: c.primary).copy(alpha = 0.22f), Color.Transparent)), RoundedCornerShape(10.dp)) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(Modifier.width(52.dp)) {
            Text(qLabel(p.quarter), style = MaterialTheme.typography.labelLarge, color = c.onSurface)
            Text(p.clock, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
        }
        Column(Modifier.weight(1f)) {
            if (p.situation != null) Text(p.situation.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
            Text(p.text, style = MaterialTheme.typography.bodyMedium)
            val labels = ArrayList<Pair<String, Int>>()   // text, kind: 0 plain, 1 scoring, 2 bad
            val tagSet = p.tags
            p.banner?.let { labels.add(it to if (p.scoringTeam != null) 1 else if (tagSet.any { t -> t == "TO" || t == "FLAG" }) 2 else 0) }
            for (t in tagSet) when (t) {
                "TO" -> if (labels.none { it.first == "TURNOVER" || it.first == p.banner }) labels.add("TURNOVER" to 2)
                "INJ" -> if (labels.none { it.first == "INJURY" }) labels.add("INJURY" to 0)
                "ONSIDE", "2PT", "MISS" -> if (p.banner == null) labels.add(t to 0)          // the banner already says it ("2-PT GOOD", "NO GOOD")
            }
            if (p.scoringTeam != null && game != null) labels.add("${game.away.abbr} ${p.awayScore} – ${p.homeScore} ${game.home.abbr}" to 1)
            if (labels.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((text, kind) in labels) when (kind) {
                    1 -> Tag(text, c.primary, c.onPrimary)
                    2 -> Tag(text, c.errorContainer, c.onErrorContainer)
                    else -> Tag(text)
                }
            }
        }
    }
}

/* ---------------------------------------------------------------- controls */

val ButtonShape = RoundedCornerShape(50)
val SheetShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

@Composable
fun AppButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    Button(onClick, modifier, enabled, shape = ButtonShape, contentPadding = contentPadding, content = content)

@Composable
fun AppTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    FilledTonalButton(onClick, modifier, enabled, shape = ButtonShape, contentPadding = contentPadding, content = content)

@Composable
fun AppOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    OutlinedButton(onClick, modifier, enabled, shape = ButtonShape, contentPadding = contentPadding, content = content)

/** A white pill button for use on navy heroes. */
@Composable
fun HeroButton(text: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Button(onClick, shape = ButtonShape, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0B1426)), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** One pill in a row of choices (weeks, conferences, divisions, stat categories). */
@Composable
fun TabCell(label: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, pad: Dp = 14.dp, lead: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier.height(36.dp).clip(PillShape)
            .background(if (selected && enabled) c.primary else Color.Transparent)
            .then(if (!selected) Modifier.border(1.dp, c.outlineVariant, PillShape) else Modifier)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = pad),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (lead != null) { lead(); Spacer(Modifier.width(6.dp)) }
        Text(
            label.uppercase(), style = MaterialTheme.typography.labelLarge, maxLines = 1,
            color = if (!enabled) c.outline else if (selected) c.onPrimary else c.onSurfaceVariant,
        )
    }
}

/** A scrolling row of pills, with an optional extra control at the end. */
@Composable
fun ScrollTabs(
    labels: List<String>, selected: Int, modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(),
    trailing: (@Composable () -> Unit)? = null, onSelect: (Int) -> Unit,
) {
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(labels) { i, l -> TabCell(l, i == selected) { onSelect(i) } }
            if (trailing != null) item { trailing() }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** A few choices sharing the width equally in one segmented pill (game and team pages). */
@Composable
fun EqualTabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier, enabled: (Int) -> Boolean = { true }, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().background(c.background).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().clip(PillShape).background(c.surfaceContainerHigh).padding(4.dp)) {
            labels.forEachIndexed { i, l ->
                val sel = i == selected; val on = enabled(i)
                Box(
                    Modifier.weight(1f).height(34.dp).clip(PillShape).background(if (sel && on) c.primary else Color.Transparent)
                        .selectable(selected = sel, enabled = on, role = Role.Tab) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(l.uppercase(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (!on) c.outline else if (sel) c.onPrimary else c.onSurfaceVariant)
                }
            }
        }
    }
}

/** Small capitalised caption above a group of settings or a block of fields. */
@Composable
fun CaptionHeader(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * A team's full name over two lines (city, then nickname), so long names such as "Argiroupolis Silvers" or "New Southington Skylines"
 * are shown in full instead of wrapping and losing their second word in a narrow table column.
 */
@Composable
fun TeamNameCell(t: Team, modifier: Modifier = Modifier, starred: Boolean = false, compact: Boolean = false) {
    val city = t.city.ifEmpty { t.name }
    val nick = if (t.city.isNotEmpty() && t.name.startsWith(t.city)) t.name.removePrefix(t.city).trim() else ""
    Column(modifier) {
        Text(
            city + if (starred) " ★" else "", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
        )
        if (nick.isNotEmpty()) Text(nick, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A panel row that opens something: leading content, title and subtitle, and a chevron. */
@Composable
fun LinkRow(title: String, subtitle: String? = null, lead: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (lead != null) { lead(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) trailing()
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A column of rows in one panel with hairlines between them. */
@Composable
fun PanelColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    FilledCard(modifier) { Column(content = content) }
}
