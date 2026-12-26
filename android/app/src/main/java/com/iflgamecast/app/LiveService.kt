package com.iflgamecast.app

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Keeps game notifications in sync with the broadcast. Started by a game's alarm shortly before its kickoff, it holds the server's live
 * stream open (GET /api/v1/games/live/stream, Server-Sent Events) and reacts to each event as it airs:
 *  - a followed game going on air → the kickoff alert (when it really starts, even if the previous game ran long);
 *  - every play → the live score notification is updated in place;
 *  - the final → the final score.
 * Between games the stream says what's next; the service waits for a followed game due soon, or stops (re-arming the alarms of followed
 * games that were pushed back). While it runs, its own foreground notification is the live score (or "waiting for kickoff").
 */
class LiveService : Service() {
    companion object {
        private const val FG_ID = 0x1F1A
        /** Stay connected for a followed game that is due to start within this long. */
        private const val WAIT_MS = 15 * 60_000L
        private const val MAX_RUN_MS = 4 * 3600_000L

        /** Throws when the system won't let a foreground service start right now; the caller then falls back to polling. */
        @JvmStatic
        fun start(c: Context) {
            ContextCompat.startForegroundService(c, Intent(c, LiveService::class.java))
        }

        @Volatile private var running: LiveService? = null

        /** The followed games changed (alerts turned off, other teams picked): a running service with nothing left to follow stops at once. */
        @JvmStatic
        fun followsChanged() { running?.stopIfUnfollowed() }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wake: PowerManager.WakeLock? = null

    /** The game on air (as the stream last described it, scores kept current) and its latest quarter / clock. */
    @Volatile private var cur: JSONObject? = null
    private var quarter = 0
    private var clock = ""
    private var lastEventId: String? = null
    private val done: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** The open stream, so stopping can break off a read that is waiting for the next play. */
    @Volatile private var call: Call? = null
    private var lastStartId = 0
    /** Set (under the lock) once the service is going away: nothing may be posted after that, or it would stay behind. */
    private var stopped = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val first = waiting("Connecting to the live broadcast…")
        if (Build.VERSION.SDK_INT >= 29) startForeground(FG_ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(FG_ID, first)
        lastStartId = startId
        synchronized(this) { stopped = false }
        running = this
        if (job?.isActive != true) job = scope.launch { run() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (running === this) running = null
        shutDown()
        scope.cancel()
        super.onDestroy()
    }

    /** Ends the stream and makes sure an event already being handled can't post anything more. */
    private fun shutDown() {
        synchronized(this) { stopped = true }
        job?.cancel()
        call?.cancel()
        releaseWake()
    }

    private fun stopIfUnfollowed() {
        if (entry(cur?.s("id")) != null || anyDue(System.currentTimeMillis())) return
        shutDown()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(lastStartId)       // not if a newer start is on its way: that one must still get to run
    }

    /* ---------------------------------------------------------------- followed games */

    private fun entry(id: String?): JSONObject? = id?.let { GameAlarms.entry(this, it) }
    private fun opts() = GameAlarms.opts(this)
    private fun keyOf(g: JSONObject) = g.s("id") + "@" + g.i("season")

    /** A followed game that hasn't finished and is due (or on) within [WAIT_MS]. */
    private fun anyDue(now: Long): Boolean {
        val l = GameAlarms.list(this)
        for (i in 0 until l.length()) {
            val o = l.optJSONObject(i) ?: continue
            val ms = o.optLong("ms")
            if (o.optString("id") !in done && ms - WAIT_MS <= now && now < ms + GameAlarms.FOLLOW_MS) return true
        }
        return false
    }

    /* ---------------------------------------------------------------- the stream */

    private suspend fun run() {
        val started = System.currentTimeMillis()
        var backoff = 2_000L
        try {
            while (scope.isActive && System.currentTimeMillis() - started < MAX_RUN_MS) {
                if (!anyDue(System.currentTimeMillis())) break
                try {
                    if (stream()) break          // the stream said there's nothing followed coming soon
                    backoff = 2_000L
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    delay(backoff)               // dropped or offline: resume from the last play seen
                    backoff = (backoff * 2).coerceAtMost(30_000L)
                }
            }
        } finally {
            if (currentCoroutineContext().isActive) {      // when cancelled, whoever cancelled it has cleaned up
                rearm()
                releaseWake()
                stopSelf()
            }
        }
    }

    /** Reads the stream until it ends. Returns true when the service should stop (nothing followed is due). */
    private suspend fun stream(): Boolean {
        val client = Http.client.newBuilder().readTimeout(45, TimeUnit.SECONDS).build()   // the server pings every 15 s
        val req = Request.Builder().url(GameAlarms.base(this) + "/api/v1/games/live/stream")
            .header("Accept", "text/event-stream").apply { lastEventId?.let { header("Last-Event-ID", it) } }.build()
        val c = client.newCall(req)
        call = c
        currentCoroutineContext().ensureActive()       // stopped before the call could be cancelled
        c.execute().use { res ->
            if (!res.isSuccessful) throw java.io.IOException("HTTP ${res.code}")
            val src = res.body?.source() ?: throw java.io.IOException("empty stream")
            var event = ""; val data = StringBuilder(); var id: String? = null
            while (true) {
                val line = src.readUtf8Line() ?: return false       // closed: reconnect
                when {
                    line.isEmpty() -> {
                        if (data.isNotEmpty() && handle(event.ifEmpty { "message" }, data.toString(), id)) return true
                        event = ""; data.setLength(0); id = null
                    }
                    line.startsWith(":") -> Unit                    // ping
                    line.startsWith("event:") -> event = line.substring(6).trim()
                    line.startsWith("data:") -> { if (data.isNotEmpty()) data.append('\n'); data.append(line.substring(5).trimStart()) }
                    line.startsWith("id:") -> id = line.substring(3).trim()
                }
            }
        }
    }

    /** One event. Returns true to stop the service. */
    private fun handle(event: String, raw: String, id: String?): Boolean {
        val d = try { JSONObject(raw) } catch (e: Exception) { return false }
        val o = opts()
        when (event) {
            "state" -> {
                val g = d.o("game") ?: return false
                cur = g
                d.o("situation")?.let { quarter = it.i("quarter"); clock = it.s("clock") }
                val e = entry(g.s("id"))
                if (e != null && g.s("status") == "live") {
                    holdWake()
                    if (e.optBoolean("kick", true) && GameAlarmReceiver.markOnce(this, "kick:" + keyOf(g))) GameAlarmReceiver.postKick(this, g.s("id"), g)
                }
                refresh()
            }
            "play" -> {
                if (id != null) lastEventId = id
                val g = cur ?: return false
                d.o("score")?.let { sc -> g.o("home")?.put("score", sc.i("home")); g.o("away")?.put("score", sc.i("away")) }
                quarter = d.i("quarter", quarter); clock = d.s("clock")
                refresh()
            }
            "final" -> {
                val g = cur ?: return false
                if (!g.s("id").equals(d.s("id"), true)) return false
                d.o("home")?.let { g.o("home")?.put("score", it.i("score")) }
                d.o("away")?.let { g.o("away")?.put("score", it.i("score")) }
                g.put("overtime", d.b("overtime")).put("status", "final")
                val e = entry(g.s("id"))
                if (e != null) {
                    done.add(g.s("id"))
                    GameAlarmReceiver.cancel(this, GameAlarmReceiver.liveId(g.s("id")))
                    if (e.optBoolean("score", false) && o.optBoolean("final", true) && GameAlarmReceiver.markOnce(this, "final:" + keyOf(g)))
                        GameAlarmReceiver.postFinal(this, g.s("id"), g, o.optString("focus", ""))
                }
                cur = null
                releaseWake()
                refresh()
            }
            "idle" -> {
                cur = null
                releaseWake()
                val next = d.o("next")
                val now = System.currentTimeMillis()
                val nextFollowed = next != null && entry(next.s("id")) != null && next.s("id") !in done
                val startMs = next?.let { if (it.isNull("startsAtMs")) null else it.optLong("startsAtMs") }
                if (nextFollowed && startMs != null && startMs - now <= WAIT_MS) {
                    updateFg(waiting("Up next: ${next.obj("away").s("abbr")} @ ${next.obj("home").s("abbr")} · ${fmtTime(startMs)}"))
                    return false
                }
                return true
            }
            "end" -> throw java.io.IOException(d.s("reason"))
        }
        return false
    }

    /* ---------------------------------------------------------------- the foreground notification */

    private fun refresh() {
        val g = cur
        val e = entry(g?.s("id"))
        if (g != null && e != null && g.s("status") == "live" && e.optBoolean("score", false) && opts().optBoolean("live", true)) {
            val home = g.obj("home"); val away = g.obj("away")
            val t = NotifyText.live(away.s("abbr"), home.s("abbr"), away.s("nickname"), home.s("nickname"), away.i("score"), home.i("score"),
                quarter, clock, GameAlarmReceiver.focusAbbr(home, away, opts().optString("focus", "")))
            updateFg(GameAlarmReceiver.build(this, g.s("id"), GameAlarmReceiver.CHANNEL_LIVE, t[0], t[1], true, Notification.CATEGORY_STATUS))
        } else if (g != null && e != null) {
            updateFg(waiting("${g.obj("away").s("abbr")} @ ${g.obj("home").s("abbr")} is on"))
        } else updateFg(waiting("Waiting for your next game to start"))
    }

    private fun waiting(text: String): Notification =
        GameAlarmReceiver.build(this, cur?.s("id") ?: "", GameAlarmReceiver.CHANNEL_LIVE, "IFL Gamecast", text, true, Notification.CATEGORY_STATUS)

    private fun updateFg(n: Notification) {
        synchronized(this) {
            if (!stopped) (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(FG_ID, n)
        }
    }

    /* ---------------------------------------------------------------- housekeeping */

    /** Followed games whose alarm has already gone off but which haven't been played (pushed back): arm them again at their new time. */
    private suspend fun rearm() {
        try {
            val now = System.currentTimeMillis()
            val l = GameAlarms.list(this)
            val pending = (0 until l.length()).mapNotNull { l.optJSONObject(it) }
                .filter { it.optString("id") !in done && it.optLong("ms") - GameAlarms.LEAD_MS <= now && now < it.optLong("ms") + GameAlarms.FOLLOW_MS }
            if (pending.isEmpty()) return
            val upcoming = Api.v1("games", null, "status" to "scheduled", "limit" to 60).a("games").mapObjs { it }
            for (p in pending) {
                val g = upcoming.firstOrNull { it.s("id").equals(p.optString("id"), true) } ?: continue
                if (!g.isNull("startsAtMs")) GameAlarms.reschedule(this, p.optString("id"), g.optLong("startsAtMs"))
            }
        } catch (e: Exception) { /* offline: the next sync from the app re-arms them */ }
    }

    private fun holdWake() {
        if (wake?.isHeld == true) return
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ifl:live").apply {
            setReferenceCounted(false); acquire(GameAlarms.FOLLOW_MS)
        }
    }

    private fun releaseWake() {
        try { wake?.takeIf { it.isHeld }?.release() } catch (e: Exception) { }
        wake = null
    }
}
