package com.iflgamecast.app

import androidx.compose.ui.graphics.Color
import org.json.JSONObject

fun parseColor(hex: String?, fallback: Color): Color = try { Color(android.graphics.Color.parseColor(hex)) } catch (e: Exception) { fallback }

/**
 * A club. From Season 5 a club's [id] (what the API and the save use, e.g. "OC1") can differ from its [abbr] (what is shown, e.g. "FPF"):
 * always show [abbr], always link and compare with [id].
 */
data class Team(
    val id: String,
    val abbr: String,
    val name: String,
    val city: String,
    val nickname: String,
    val c1: Color,
    val c2: Color,
    val logo: String?,
    val score: Int?,
    /** "OFC" / "RFC" from Season 5, null before the split (or when the reply doesn't say). */
    val conference: String? = null,
    /** An expansion slot whose name, colours and crest are still provisional. */
    val placeholder: Boolean = false,
) {
    val logoUrl: String? get() = logo?.let { Api.base + it }
}

fun teamOf(o: JSONObject): Team {
    val cols = o.a("colors").strings()
    return Team(
        id = o.s("id"), abbr = o.s("abbr").ifEmpty { o.s("id") }, name = o.s("name"), city = o.s("city"),
        nickname = o.s("nickname").ifEmpty { o.s("name") },
        c1 = parseColor(cols.getOrNull(0), Color(0xFF6B6B78)), c2 = parseColor(cols.getOrNull(1), Color(0xFFFFFFFF)),
        logo = o.sn("logo"), score = if (o.isNull("score")) null else o.optInt("score"),
        conference = o.sn("conference") ?: o.o("division")?.sn("conference"), placeholder = o.b("placeholder"),
    )
}

data class Venue(val name: String?, val town: String?, val host: String?)

data class Game(
    val id: String,
    val week: String,
    val label: String?,
    val stage: String,
    val playoff: Boolean,
    val status: String,           // scheduled | live | final
    val startsAtMs: Long?,
    val home: Team,
    val away: Team,
    val overtime: Boolean,
    val winner: String?,
    val venue: Venue?,
    /** Playoff round name ("OFC Semifinal", "RFC Championship", "IFL Bowl"); null in the regular season. */
    val round: String? = null,
    /** The conference a playoff game belongs to ("OFC" / "RFC"); null for the Bowl and the regular season. */
    val conference: String? = null,
    val season: Int = 0,
) {
    val isLive get() = status == "live"
    val isFinal get() = status == "final"
    val isScheduled get() = status == "scheduled"
    val isBowl get() = id == "P-F" || stage == "bowl"
    val weekLabel: String get() = if (playoff || week == "P") (round ?: label ?: "Playoffs") else "Week $week"
}

fun gameOf(o: JSONObject): Game {
    val v = o.o("venue")
    return Game(
        id = o.s("id"), week = o.s("week"), label = o.sn("label"), stage = o.s("stage"), playoff = o.b("playoff"), status = o.s("status"),
        startsAtMs = if (o.isNull("startsAtMs")) null else o.optLong("startsAtMs"),
        home = teamOf(o.o("home") ?: JSONObject()), away = teamOf(o.o("away") ?: JSONObject()),
        overtime = o.b("overtime"), winner = o.sn("winner"),
        venue = v?.let { Venue(it.sn("name"), it.sn("town"), it.sn("host")) },
        round = o.sn("round") ?: (if (o.b("playoff")) o.sn("label") else null), conference = o.sn("conference"), season = o.i("season"),
    )
}

data class Play(
    val n: Int,
    val kind: String,
    val quarter: Int,
    val clock: String,
    val situation: String?,
    val text: String,
    val tags: List<String>,
    val banner: String?,
    val scoringTeam: String?,
    val homeScore: Int,
    val awayScore: Int,
)

fun playOf(o: JSONObject): Play {
    val sc = o.o("score")
    return Play(
        n = o.i("n"), kind = o.s("kind"), quarter = o.i("quarter", 1), clock = o.s("clock"), situation = o.sn("situation"), text = o.s("text"),
        tags = o.a("tags").strings(), banner = o.sn("banner"), scoringTeam = o.sn("scoringTeam"),
        homeScore = sc?.i("home") ?: 0, awayScore = sc?.i("away") ?: 0,
    )
}

data class Rating(val ovr: Int, val off: Int, val def: Int)

fun ratingOf(o: JSONObject?): Rating? = o?.let { Rating(it.i("ovr"), it.i("off"), it.i("def")) }

/** A club in the teams list: its division ("OFC West", or "IFL West" before Season 5) and conference (null before the split). */
data class TeamListing(val team: Team, val division: String, val conference: String?, val record: String, val rating: Rating?)

fun teamListingOf(o: JSONObject): TeamListing {
    val d = o.o("division")
    return TeamListing(teamOf(o), d?.s("name") ?: "League", d?.sn("conference"), o.s("record"), ratingOf(o.o("rating")))
}

/* ---------------------------------------------------------------- conferences (Season 5 on) */

data class Conference(val id: String, val name: String, val short: String, val color: Color)

/** The two conferences of the split, in the order the server lists them. OFC is the original league's blue, RFC the breakaway red. */
val CONFERENCES = listOf(
    Conference("OFC", "Original Football Conference", "OFC", Color(0xFF2F6FE4)),
    Conference("RFC", "Renegade Football Conference", "RFC", Color(0xFFE0403A)),
)

fun conferenceOf(id: String?): Conference? = CONFERENCES.firstOrNull { it.id.equals(id, true) }

/** The conference a division belongs to, read from its name ("OFC West") when the reply has no conference field. */
fun conferenceOfDivision(name: String, conference: String? = null): String? =
    conference ?: CONFERENCES.firstOrNull { name.startsWith(it.id + " ") || name.startsWith(it.id + "-") }?.id

/** West, Central, East: the order the site lists divisions in within a conference. */
fun divisionRank(name: String): Int {
    val n = name.lowercase()
    return when { "west" in n -> 0; "central" in n -> 1; "east" in n -> 2; else -> 9 }
}

val ORD = listOf("", "1st", "2nd", "3rd", "4th")
fun qLabel(q: Int): String = if (q >= 5) (if (q == 5) "OT" else "${q - 4}OT") else "Q$q"
fun qName(q: Int): String = if (q >= 5) (if (q == 5) "Overtime" else "${q - 4}OT") else "Quarter $q"
