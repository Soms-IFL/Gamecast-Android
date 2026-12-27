package com.iflgamecast.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Request
import okio.BufferedSource
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/* ---------------------------------------------------------------- the server's live stream (Server-Sent Events) */

class LiveEvent(val name: String, val data: String, val id: String?)

/** GET /api/v1/games/live/stream: "state" (a game is on), "play", "final", "idle" (nothing on, with what's next) and "end", as they air. */
object LiveStream {
    // the server pings every 15 s, so a connection silent for this long is dead
    private val client by lazy { Http.client.newBuilder().readTimeout(45, TimeUnit.SECONDS).build() }

    fun call(base: String, lastEventId: String? = null): Call = client.newCall(
        Request.Builder().url("$base/api/v1/games/live/stream").header("Accept", "text/event-stream")
            .apply { lastEventId?.let { header("Last-Event-ID", it) } }.build()
    )

    /** Hands every event to [handle] until the stream ends (returns false) or [handle] returns true (returns true). */
    suspend fun read(src: BufferedSource, handle: suspend (LiveEvent) -> Boolean): Boolean {
        var event = ""; val data = StringBuilder(); var id: String? = null
        while (true) {
            val line = src.readUtf8Line() ?: return false
            when {
                line.isEmpty() -> {
                    if (data.isNotEmpty() && handle(LiveEvent(event.ifEmpty { "message" }, data.toString(), id))) return true
                    event = ""; data.setLength(0); id = null
                }
                line.startsWith(":") -> Unit                    // ping
                line.startsWith("event:") -> event = line.substring(6).trim()
                line.startsWith("data:") -> { if (data.isNotEmpty()) data.append('\n'); data.append(line.substring(5).trimStart()) }
                line.startsWith("id:") -> id = line.substring(3).trim()
            }
        }
    }

    /** One connection's events. Completes when the server closes it, fails when it breaks; cancelling the collector closes it at once. */
    fun events(base: String): Flow<LiveEvent> = callbackFlow {
        val call = call(base)
        launch(Dispatchers.IO) {
            try {
                call.execute().use { res ->
                    if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                    read(res.body?.source() ?: throw IOException("empty stream")) { send(it); false }
                }
                close()
            } catch (e: Exception) { close(e) }
        }
        awaitClose { call.cancel() }
    }
}

/* ---------------------------------------------------------------- applying events to a GET /games/live reply */

/** Pure updates of the live game's details. Each returns a new object: the old one may still be on screen. */
internal object LiveMerge {
    private fun copy(o: JSONObject) = JSONObject().also { c -> for (k in o.keyList()) c.put(k, o.get(k)) }

    fun gameId(det: JSONObject?): String? = det?.o("game")?.sn("id")
    fun aired(det: JSONObject): Int = det.o("progress")?.i("playsAired") ?: 0

    private fun withScores(game: JSONObject, home: JSONObject?, away: JSONObject?, key: String): JSONObject {
        val g = copy(game)
        for ((side, src) in listOf("home" to home, "away" to away)) {
            val t = g.o(side)
            if (t != null && src != null && src.hasValue(key)) g.put(side, copy(t).put("score", src.i(key)))
        }
        return g
    }

    /** A "state" event: the same shape as the details, without the recent plays (kept from [cur] when it's the same game). */
    fun state(cur: JSONObject?, ev: JSONObject): JSONObject {
        val d = copy(ev).put("live", true)
        if (!d.has("recentPlays") && cur != null && gameId(cur) == gameId(ev)) d.put("recentPlays", cur.a("recentPlays"))
        return d
    }

    /** A "play" event: the new score and the play itself. The down, ball and win probability after it follow with the next details request. */
    fun play(det: JSONObject, p: JSONObject): JSONObject {
        val n = p.i("n")
        if (n <= aired(det)) return det                    // the details already include it
        val d = copy(det)
        val score = p.o("score")
        if (score != null) d.put("game", withScores(det.obj("game"), JSONObject().put("s", score.i("home")), JSONObject().put("s", score.i("away")), "s"))
        d.put("progress", (det.o("progress")?.let { copy(it) } ?: JSONObject()).put("playsAired", n))
        val plays = det.a("recentPlays").mapObjs { it }.filter { it.i("n") != n } + p
        d.put("recentPlays", JSONArray(plays.takeLast(8)))
        return d
    }

    /** A "final" event for the game in [det]: that game as the games list will show it, so it can join the results at once. */
    fun finalGame(det: JSONObject, ev: JSONObject): Game? {
        val g = det.o("game") ?: return null
        if (!g.s("id").equals(ev.s("id"), true)) return null
        return gameOf(withScores(g, ev.o("home"), ev.o("away"), "score").put("status", "final").put("overtime", ev.b("overtime")).put("winner", ev.opt("winner")))
    }

    /** True when [fresh] was answered before the play [cur] already shows: using it would take the score back. */
    fun isBehind(cur: JSONObject?, fresh: JSONObject): Boolean =
        cur != null && fresh.b("live") && gameId(cur) == gameId(fresh) && aired(fresh) < aired(cur)
}

/* ---------------------------------------------------------------- Home */

internal class HomeData(val status: JSONObject, val live: JSONObject?, val upcoming: List<Game>, val finals: List<Game>)

/**
 * What Home shows, kept current while it is on screen. The live stream pushes kickoffs, plays and finals the moment they air: the score is
 * updated straight from the event, then the details (down, ball, win probability) are requested. A slow poll runs beside it as a safety net,
 * and a fast one takes over whenever the stream is down. Everything here runs on the main thread, so the fields need no locking.
 */
internal class HomeFeed(private val base: String) {
    var state by mutableStateOf<Load<HomeData>>(Load.Loading)
        private set

    private var status: JSONObject? = null
    private var live: JSONObject? = null
    private var upcoming: List<Game> = emptyList()
    private var finals: List<Game> = emptyList()
    private var listsAt = 0L

    /** The game that has just ended: shown among the results until the server's list has it, and never taken for live again. */
    private var ended: Game? = null
    private var endedAt = 0L

    private var streaming = false
    private var eventAt = 0L                                 // when the stream last changed something
    private var wantAll = true
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private fun now() = System.currentTimeMillis()

    private fun refreshSoon(all: Boolean) { if (all) wantAll = true; wake.trySend(Unit) }

    fun retry() { state = Load.Loading; refreshSoon(all = true) }

    private fun publish() {
        val st = status ?: return
        val done = ended?.takeIf { now() - endedAt < 120_000 }
        val results = if (done != null && finals.none { it.id == done.id }) (listOf(done) + finals).take(LIST_SIZE) else finals
        val taken = results.mapTo(HashSet()) { it.id }.also { ids -> LiveMerge.gameId(live)?.let { ids.add(it) } }
        state = Load.Ok(HomeData(st, live, upcoming.filter { it.id !in taken }, results))
    }

    /** Runs until cancelled (Home left the screen). */
    suspend fun run() = coroutineScope {
        if (state !is Load.Ok) showStored()
        wantAll = true
        launch { follow() }
        while (true) {
            try {
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (state !is Load.Ok) state = Load.Err(e)
            }
            withTimeoutOrNull(pollMs()) { wake.receive() }
        }
    }

    private fun pollMs(): Long {
        if (streaming) return if (live != null) 10_000L else 30_000L
        if (live != null) return 3_000L
        val next = status?.o("next")?.let { if (it.isNull("startsAtMs")) null else it.l("startsAtMs") }
        return if (next != null && next - now() < 30_000L) 4_000L else 15_000L      // about to start, or running late
    }

    /** What was stored last time, straight away. The live game is only remembered while the app is running. */
    private suspend fun showStored() {
        try {
            withContext(cacheOnly) {
                val st = Api.v1("status")
                val det = if (st.o("live") != null) runCatching { liveDetails(false) }.getOrNull()?.takeIf { it.b("live") } else null
                val up = scheduled(); val fin = recentFinals(LIST_SIZE)
                status = st; live = det; upcoming = up; finals = fin
            }
            publish()
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
    }

    private suspend fun liveDetails(fresh: Boolean) = Api.v1("games/live", null, "plays" to 8, fresh = fresh)
    private suspend fun scheduled() = Api.v1("games", null, "status" to "scheduled", "limit" to LIST_SIZE).a("games").mapObjs { gameOf(it) }

    private suspend fun refresh() = coroutineScope {
        val all = wantAll || status == null || now() - listsAt > 30_000
        wantAll = false
        try {
            val det = async { liveDetails(true) }
            val st = if (all) async { Api.v1("status") } else null
            val up = if (all) async { scheduled() } else null
            val fin = if (all) async { recentFinals(LIST_SIZE) } else null
            applyDetails(det.await())
            if (status != null) publish()                    // the score doesn't wait for the lists
            if (st != null && up != null && fin != null) {
                val s = st.await(); val u = up.await(); val f = fin.await()
                status = s; upcoming = u; finals = f; listsAt = now()
                publish()
            }
        } catch (e: Throwable) {
            if (all) wantAll = true                          // still owed
            throw e
        }
    }

    private suspend fun applyDetails(fresh: JSONObject) {
        // for a moment after an event, an answer that was already on its way can be older than what the stream said
        val recent = now() - eventAt < 3_000
        if (recent && LiveMerge.isBehind(live, fresh)) { delay(300); refreshSoon(all = false); return }
        val next = fresh.takeIf { it.b("live") && it.o("game") != null }
        if (next == null && recent && live != null) return
        if (next != null && isEnded(next)) return
        if (listsAt > 0 && LiveMerge.gameId(next) != LiveMerge.gameId(live)) gameChanged()
        live = next
    }

    private fun isEnded(det: JSONObject): Boolean {
        val e = ended ?: return false
        return now() - endedAt < 120_000 && e.id == LiveMerge.gameId(det) && e.season == det.obj("game").i("season")
    }

    /** A game started or ended: the lists, the status and everything built from results are out of date. */
    private fun gameChanged() { Api.expireResults(); refreshSoon(all = true) }

    /* ---- the stream */

    private suspend fun follow() {
        var backoff = 1_000L
        while (true) {
            val opened = now()
            try {
                LiveStream.events(base).collect { streaming = true; on(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) { /* offline, or a server without the stream: polling carries on */
            } finally {
                streaming = false
            }
            if (now() - opened > 20_000) { backoff = 1_000L; refreshSoon(all = false) }      // it had been working: catch up now
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(30_000L)
        }
    }

    private fun on(ev: LiveEvent) {
        val d = try { JSONObject(ev.data) } catch (e: Exception) { return }
        when (ev.name) {
            "state" -> {
                if (d.o("game") == null || isEnded(d)) return
                val started = LiveMerge.gameId(live) != LiveMerge.gameId(d)
                live = LiveMerge.state(live, d); eventAt = now()
                if (started) gameChanged() else refreshSoon(all = false)
                publish()
            }
            "play" -> {
                val cur = live ?: return refreshSoon(all = false)
                // an event names its game in its id ("W9G3:12")
                if (ev.id != null && ':' in ev.id && !ev.id.substringBeforeLast(':').equals(LiveMerge.gameId(cur), true)) return refreshSoon(all = false)
                live = LiveMerge.play(cur, d); eventAt = now()
                refreshSoon(all = false)
                publish()
            }
            "final" -> {
                live?.let { LiveMerge.finalGame(it, d) }?.let { ended = it; endedAt = now(); live = null }
                eventAt = now()
                gameChanged()
                publish()
            }
            "idle" -> if (live != null) { live = null; eventAt = now(); gameChanged(); publish() }
        }
    }

    private companion object { const val LIST_SIZE = 6 }
}
