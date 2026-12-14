package com.iflgamecast.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/* ---------------------------------------------------------------- playoff odds */

/** One club's chances. [conf] = win its conference (reach the Bowl through the conference title game); 0 before the Season 5 split. */
class TeamOdds(val playoffs: Double, val bowl: Double, val champ: Double, val conf: Double = 0.0)

class OddsResult(
    val teams: Map<String, TeamOdds>, val refs: Map<String, Team>, val playoffsKnown: Boolean, val seeds: List<String>,
    val champion: String?, val played: Int, val total: Int, val sims: Int,
    /** True from Season 5: eight playoff teams, four per conference, and conference title games before the Bowl. */
    val split: Boolean = false,
) {
    fun note(id: String?): String = when {
        champion != null -> if (champion == id) "Champions!" else ""
        playoffsKnown && id != null && id !in seeds -> "Missed the playoffs this season."
        playoffsKnown && id != null -> {
            val i = seeds.indexOf(id)
            if (split) "No. ${i % 4 + 1} seed in the ${if (i < 4) "OFC" else "RFC"}." else "Playoff seed ${i + 1}."
        }
        else -> "Simulated %,d times from team ratings · %d of %d games played".format(sims, played, total)
    }
}

/**
 * Chance for every team to make the playoffs, win its conference and reach and win the IFL Bowl: the rest of the season is simulated with
 * the engine's own pre-game win model (see assets/sim/glue.js), following the server's bracket (two conferences from Season 5).
 * Built only from the public API; cached until a game finishes or ten minutes pass.
 */
object OddsLoader {
    private var key: String? = null
    private var at = 0L
    private var cached: OddsResult? = null

    suspend fun load(ctx: Context): OddsResult? {
        val (games, tm, st) = coroutineScope {
            val g = async { Api.allGames(null) }
            val t = async { Api.v1("teams") }
            val s = async { Api.v1("standings") }
            Triple(g.await(), t.await(), s.await())
        }
        val teamsArr = tm.a("teams")
        val refs = LinkedHashMap<String, Team>()
        val ratings = JSONObject()
        for (n in 0 until teamsArr.length()) {
            val t = teamsArr.getJSONObject(n)
            val r = t.o("rating") ?: return null
            refs[t.s("id")] = teamOf(t)
            ratings.put(t.s("id"), JSONObject().put("off", r.i("off")).put("def", r.i("def")))
        }
        val reg = games.filter { !it.playoff }
        val played = JSONArray(); val remaining = JSONArray()
        for (g in reg) {
            if (g.isFinal) played.put(JSONObject().put("home", g.home.id).put("away", g.away.id).put("hs", g.home.score ?: 0).put("as", g.away.score ?: 0))
            else remaining.put(JSONObject().put("home", g.home.id).put("away", g.away.id).apply { g.venue?.host?.let { put("host", it) } })
        }
        // seeds in the server's order: OFC 1-4 then RFC 1-4 (Season 5 on), or 1-4
        val seedObjs = st.o("playoffs")?.a("seeds")?.mapObjs { it }.orEmpty()
            .sortedWith(compareBy({ CONFERENCES.indexOfFirst { c -> c.id == it.sn("conference") } }, { it.i("seed") }))
        val seedIds = seedObjs.map { it.s("id") }
        val bracket = JSONArray()
        for (g in games.filter { it.playoff }) bracket.put(JSONObject().put("gid", g.id).put("home", g.home.id).put("away", g.away.id)
            .put("host", g.venue?.host ?: JSONObject.NULL)
            .apply { if (g.isFinal) put("result", JSONObject().put("hs", g.home.score ?: 0).put("as", g.away.score ?: 0)) })
        val champion = st.o("champion")?.sn("id")
        val input = JSONObject().put("teams", JSONArray(refs.keys.toList())).put("ratings", ratings).put("played", played).put("remaining", remaining)
            .put("seeds", JSONArray(seedIds)).put("bracket", bracket).put("sims", 800).put("champion", champion ?: JSONObject.NULL)

        val k = listOf(played.length(), seedIds.size, games.count { it.playoff && it.isFinal }, games.count { it.playoff }, champion ?: "", refs.size).joinToString("|")
        if (k == key && System.currentTimeMillis() - at < 600_000 && cached != null) return cached
        // the simulation is the slow part: reuse the last result (saved on disk) while nothing about the season has changed
        val disk = ctx.getSharedPreferences("ifl_cache", Context.MODE_PRIVATE)
        val saved = if (disk.getString("odds_key2", null) == k && System.currentTimeMillis() - disk.getLong("odds_at", 0L) < 600_000) disk.getString("odds_out", null) else null
        val out = withContext(Dispatchers.Default) {
            JSONObject(saved ?: SimEngine.odds(ctx, input).also { disk.edit().putString("odds_key2", k).putString("odds_out", it).putLong("odds_at", System.currentTimeMillis()).apply() })
        }
        val tObj = out.o("teams") ?: return null
        val split = out.b("split") || refs.values.any { it.conference != null }
        val res = OddsResult(
            teams = tObj.keyList().associateWith { id -> tObj.getJSONObject(id).let { TeamOdds(it.d("playoffs"), it.d("bowl"), it.d("champ"), it.d("conf")) } },
            refs = refs, playoffsKnown = seedIds.isNotEmpty(), seeds = seedIds, champion = champion, played = played.length(), total = reg.size, sims = out.i("sims"),
            split = split,
        )
        key = k; at = System.currentTimeMillis(); cached = res
        return res
    }
}

/* ---------------------------------------------------------------- viewer data */

class ReplayData(val sim: SimData, val airStart: Long, val offset: Long)

/**
 * Server clock minus phone clock, used to line a live game up with the broadcast. Zero when the two agree to within a few seconds (or the
 * server time can't be read), so a missing value can never push the playhead somewhere absurd.
 */
internal fun clockOffset(serverMs: Long?, localMs: Long): Long {
    if (serverMs == null || serverMs <= 0L) return 0L
    val off = serverMs - localMs
    return if (kotlin.math.abs(off) < 3_000L) 0L else off
}

/**
 * The server's time: /api/state used to carry it as "now", but no longer does; the stable /api/v1/status has "nowMs". (The viewer used to
 * read a missing "now" as 0, which put the live playhead at the kickoff forever: "Q1 15:00 · Waiting for the next play…".)
 */
private suspend fun serverClockOffset(state: JSONObject): Long {
    val local = System.currentTimeMillis()
    val fromState = when (val n = state.opt("now")) {
        is Number -> n.toLong()
        is String -> runCatching { java.time.Instant.parse(n).toEpochMilli() }.getOrNull()
        else -> null
    }
    val server = fromState ?: runCatching { Api.v1("status").let { if (it.hasValue("nowMs")) it.l("nowMs") else null } }.getOrNull()
    return clockOffset(server, local)
}

/**
 * Everything the viewer needs for one game. The animation re-simulates the game from its seed; seeds live in the site's own data
 * endpoints (/api/state, /api/history/N), which the native app can read directly. Only games that have already started are allowed.
 */
suspend fun loadReplay(ctx: Context, g: Game, season: Int?): ReplayData {
    var offset = 0L
    // The season in progress is in /api/state; only finished seasons are in /api/history/N. A link that names a season (a record, say) can
    // point at the season in progress, so a name that history doesn't know is looked up in the current state before giving up.
    val data: JSONObject = if (season != null) {
        try {
            Api.internal("/api/history/$season", 600_000L)
        } catch (e: ApiException) {
            if (e.code != 404) throw e
            Api.internal("/api/state", 20_000L).o("season")?.takeIf { it.i("number") == season } ?: throw e
        }
    } else {
        val st = Api.internal("/api/state", if (g.isLive) 0L else 20_000L)
        offset = serverClockOffset(st)
        st.o("season") ?: throw ApiException(404, "No season data")
    }
    val games: JSONArray = data.a("games"); val rosters: JSONObject? = data.o("rosters")
    var gj: JSONObject? = null
    for (n in 0 until games.length()) { val x = games.optJSONObject(n); if (x != null && x.s("gid").equals(g.id, true)) { gj = x; break } }
    gj ?: throw ApiException(404, "Game data not found")
    val args = JSONObject().put("home", gj.s("home")).put("away", gj.s("away")).put("seed", gj.s("seed")).put("gid", gj.s("gid"))
        .put("playoff", gj.b("playoff")).put("out", gj.a("out")).put("venue", gj.o("venue") ?: JSONObject.NULL).put("rosters", rosters ?: JSONObject.NULL)
        .put("simVersion", if (gj.hasValue("simVersion")) gj.i("simVersion", 1) else 1)   // Season 5 stores the rules revision per game
    val sim = withContext(Dispatchers.Default) { parseSim(SimEngine.simulate(ctx, args)) }
    return ReplayData(sim, gj.l("airStart"), offset)
}

/* ---------------------------------------------------------------- startup warm-up */

object Prefetch {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    private fun enqueueLogos(ctx: Context, teams: JSONObject) {
        val loader = coil.Coil.imageLoader(ctx)
        for (team in teams.a("teams").mapObjs { teamOf(it) }) team.logoUrl?.let {
            loader.enqueue(Logos.request(ctx, it, false))
            loader.enqueue(Logos.request(ctx, it, true))
        }
    }

    /**
     * Called as the app process starts: begins the first screen's requests (the same ones Home makes, which then join them
     * instead of repeating them) and loads the team logos, from the stored team list first so they appear without waiting for the network.
     */
    fun early(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch {
            launch { runCatching { Api.v1("status") } }
            launch { runCatching { Api.v1("games/live", null, "plays" to 8) } }
            launch { runCatching { Api.v1("games", null, "status" to "scheduled", "limit" to 5) } }
            launch { runCatching { recentFinals(4) } }
            runCatching { withContext(cacheOnly) { Api.v1("teams") } }.onSuccess { enqueueLogos(app, it) }
            runCatching { Api.v1("teams") }.onSuccess { enqueueLogos(app, it) }
        }
    }

    /** Loads what the other tabs will ask for in the background, so switching tabs is instant. */
    suspend fun warm() = coroutineScope {
        launch { runCatching { Api.v1("standings") } }
        launch { runCatching { Api.allGames(null) } }
        launch { runCatching { Api.v1("leaders", null, "limit" to 5) } }
    }
}
