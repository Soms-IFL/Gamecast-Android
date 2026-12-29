package com.iflgamecast.app

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/*
 * A club's page data. Normally GET /api/v1/teams/{id}. The server's route for it only accepts three-letter ids, so four Season 5 clubs
 * whose save ids contain a digit (OC1 Fillmore Park, OE1 Bordenville, OE2 Syndicate, RE2 Mt. Lebanon) get "Unknown endpoint". For
 * those the same reply is put together from endpoints that do accept them: the teams list, the standings, the club's games and the
 * season's rosters and injuries.
 */

/** The raw season (rosters, injuries, games with seeds): /api/state for the season in progress, /api/history/N for finished ones. */
suspend fun seasonRaw(season: Int?): JSONObject {
    if (season == null) return Api.internal("/api/state", 20_000L).o("season") ?: throw ApiException(404, "No season data")
    return try {
        Api.internal("/api/history/$season", 600_000L)
    } catch (e: ApiException) {
        if (e.code != 404) throw e
        Api.internal("/api/state", 20_000L).o("season")?.takeIf { it.i("number") == season } ?: throw e
    }
}

suspend fun loadTeam(id: String, season: Int?): JSONObject {
    try {
        return Api.v1("teams/$id", season)
    } catch (e: ApiException) {
        if (e.code != 404 || id.matches(Regex("[A-Za-z]{3}"))) throw e    // a real "not found" for an ordinary id
    }
    return coroutineScope {
        val list = async { Api.v1("teams", season) }
        val standings = async { runCatching { Api.v1("standings", season) }.getOrNull() }
        val games = async { runCatching { Api.v1("games", season, "team" to id, "limit" to 200) }.getOrNull() }
        val raw = async { runCatching { seasonRaw(season) }.getOrNull() }
        assembleTeam(id, list.await(), standings.await(), games.await(), raw.await())
            ?: throw ApiException(404, "Team $id did not play in this season.")
    }
}

/** Builds the /teams/{id} reply from the other endpoints' replies (pure, so it can be tested). Null when the club isn't in [list]. */
fun assembleTeam(id: String, list: JSONObject, standings: JSONObject?, games: JSONObject?, raw: JSONObject?): JSONObject? {
    val entry = list.a("teams").mapObjs { it }.firstOrNull { it.s("id").equals(id, true) } ?: return null
    val out = JSONObject(entry.toString())
    out.put("season", list.i("season"))
    // the standings row has the full record (points, streak, home / away); the list only has "W-L"
    val row = standings?.a("overall")?.mapObjs { it }?.firstOrNull { it.obj("team").s("id").equals(id, true) }
    out.put("record", row ?: JSONObject.NULL)
    val injuries = raw?.o("injuries") ?: JSONObject()
    val roster = JSONArray()
    raw?.o("rosters")?.optJSONArray(entry.s("id"))?.let { arr ->
        for (p in arr.mapObjs { it }) {
            val inj = injuries.o(p.s("id"))
            roster.put(JSONObject()
                .put("id", p.s("id")).put("name", p.s("name")).put("short", p.s("short")).put("position", p.s("pos")).put("number", p.i("num"))
                .put("team", entry.s("id")).put("rating", p.i("r")).put("age", p.i("age")).put("yearsPro", p.i("yrs"))
                .put("injury", if (inj == null) JSONObject.NULL else JSONObject().put("part", inj.s("part"))
                    .put("gamesLeft", if (inj.i("left") >= 999) JSONObject.NULL else inj.i("left")).put("seasonEnding", inj.i("left") >= 999)))
        }
    }
    out.put("roster", roster)
    out.put("schedule", games?.a("games") ?: JSONArray())
    return out
}

/** Where a club plays its home games. [host] is the id of the club whose field it is: another club's when the field is shared. */
data class HomeField(val name: String, val town: String?, val host: String?)

/**
 * A club's home field, from its /teams/{id} reply. This is the field of its latest regular-season home game rather than the reply's
 * `stadium`, which is missing for clubs that share a field, ignores clubs that haven't moved into their own yet, and always describes
 * today, even for an archived season. Playoff games can be at a neutral site, so they don't count. `stadium` is the fallback before a
 * season has games. Null when neither is known.
 */
fun homeFieldOf(t: JSONObject): HomeField? {
    val id = t.s("id")
    val latest = t.a("schedule").mapObjs { gameOf(it) }
        .filter { !it.playoff && it.home.id == id && it.venue?.name != null }
        .maxByOrNull { it.week.toIntOrNull() ?: 0 }?.venue
    if (latest?.name != null) return HomeField(latest.name, latest.town, latest.host)
    return t.o("stadium")?.let { st -> st.sn("name")?.let { HomeField(it, st.sn("town"), id) } }
}
