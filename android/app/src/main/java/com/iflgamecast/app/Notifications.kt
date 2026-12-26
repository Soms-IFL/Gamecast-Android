package com.iflgamecast.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/* ---------------------------------------------------------------- what to be notified about */

/** The notification choices, independent of Compose so the planning below can be unit-tested. */
data class NotifyOptions(
    val mode: String,                // "all" | "teams"
    val teams: Set<String>,          // team ids, used when mode == "teams"
    val kickoff: Boolean,            // "game starting" alert
    val live: Boolean,               // live score kept up to date while the game is on
    val final: Boolean,              // final score when it ends
    val scoreMode: String,           // "same" = scores for every game you are notified about, "team" = only for [scoreTeam]'s games
    val scoreTeam: String?,
)

/** The few fields of a game the planner needs. */
data class GameLite(val id: String, val startsAtMs: Long?, val status: String, val homeId: String, val awayId: String, val homeAbbr: String, val awayAbbr: String)

/** One game to arm: [kick] = send the "game starting" alert, [score] = follow the score (live updates / final result). */
data class PlanItem(val id: String, val ms: Long, val label: String, val kick: Boolean, val score: Boolean)

object NotifyPlan {
    private fun involves(g: GameLite, team: String?) = team != null && (g.homeId == team || g.awayId == team)

    /** Is this game one the user picked (all games, or a game of one of the chosen teams)? */
    fun selected(g: GameLite, o: NotifyOptions): Boolean = o.mode == "all" || g.homeId in o.teams || g.awayId in o.teams

    /**
     * Games to arm alarms for, soonest first. A game is included when it should get the kickoff alert (kickoff is on and the game is one
     * you picked) or have its score followed (live or final updates are on, and it is one you picked, or, with "one team" scores,
     * a game of that team). Games that already finished are never included; a game that is live right now is, so its score can be followed.
     * So is one that should have started by now but is waiting for the game before it to end.
     */
    fun plan(games: List<GameLite>, o: NotifyOptions, now: Long, limit: Int = 120): List<PlanItem> =
        games.asSequence()
            .filter { it.status == "live" || (it.status == "scheduled" && (it.startsAtMs ?: 0L) > now - GameAlarms.FOLLOW_MS) }
            .mapNotNull { g ->
                val ms = g.startsAtMs ?: return@mapNotNull null
                val pick = selected(g, o)
                val kick = o.kickoff && pick && g.status == "scheduled"
                val score = (o.live || o.final) && (if (o.scoreMode == "team") involves(g, o.scoreTeam) else pick)
                if (kick || score) PlanItem(g.id, ms, "${g.awayAbbr} @ ${g.homeAbbr}", kick, score) else null
            }
            .sortedBy { it.ms }.take(limit).toList()
}

/* ---------------------------------------------------------------- scheduling */

object Notify {
    fun hasPermission(ctx: Context): Boolean {
        val runtime = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return runtime && NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    }

    /** Hands the schedule to the alarm scheduler: one alarm per game you picked, plus score tracking for the ones whose scores you want. */
    suspend fun sync(ctx: Context, s: AppSettings) {
        try {
            if (!s.notifyOn || !hasPermission(ctx)) { GameAlarms.cancelAll(ctx); return }
            val o = s.notifyOptions()
            val games = Api.allGames(null).map { GameLite(it.id, it.startsAtMs, it.status, it.home.id, it.away.id, it.home.abbr, it.away.abbr) }
            if (!s.notifyOn) return        // turned off while the schedule was loading
            val plan = NotifyPlan.plan(games, o, System.currentTimeMillis())
            val arr = JSONArray()
            for (p in plan) arr.put(JSONObject().put("id", p.id).put("ms", p.ms).put("label", p.label).put("kick", p.kick).put("score", p.score))
            val opts = JSONObject().put("live", o.live).put("final", o.final).put("focus", if (o.scoreMode == "team") (o.scoreTeam ?: "") else "")
            GameAlarms.apply(ctx, s.base, arr, opts)
        } catch (e: Exception) { /* offline: keep the alarms we already have */ }
    }

    /** A sample of each kind of notification, so the settings can be checked without waiting for a game. */
    fun sendTest(ctx: Context) = GameAlarmReceiver.postSamples(ctx.applicationContext)
}
