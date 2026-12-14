package com.iflgamecast.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The club page for ids the server's /teams/{id} route rejects (OC1, OE1, OE2, RE2), built from other replies. */
class TeamDataTest {
    private val list = JSONObject("""{"season":5,"teams":[
        {"id":"OC1","abbr":"FPF","name":"Fillmore Park Falcons","city":"Fillmore Park","nickname":"Falcons","colors":["#122341","#ef5432"],
         "division":{"id":"OFC-Central","name":"OFC Central","conference":"OFC"},"record":"1-0","rating":{"ovr":71,"off":72,"def":70}},
        {"id":"ARG","abbr":"ARG","name":"Argiroupolis Silvers"}]}""")
    private val standings = JSONObject("""{"overall":[{"rank":1,"team":{"id":"OC1","abbr":"FPF"},"wins":1,"losses":0,"ties":0,"pointsFor":30,"pointsAgainst":23,"streak":"W1"}]}""")
    private val games = JSONObject("""{"games":[{"id":"W1G1","week":1,"status":"final","home":{"id":"OC1"},"away":{"id":"ARG"}}]}""")
    private val raw = JSONObject("""{"rosters":{"OC1":[
        {"id":"OC1-QB1","pos":"QB","num":12,"r":87,"age":26,"yrs":4,"name":"Emmett Vickers","short":"E. Vickers"},
        {"id":"OC1-RB1","pos":"RB","num":22,"r":75,"age":24,"yrs":2,"name":"Cruz Hale","short":"C. Hale"}]},
        "injuries":{"OC1-RB1":{"part":"knee","left":999}}}""")

    @Test fun buildsTheSameShapeAsTheTeamEndpoint() {
        val t = assembleTeam("OC1", list, standings, games, raw)!!
        val team = teamOf(t)
        assertEquals("FPF", team.abbr)
        assertEquals("OFC Central", t.obj("division").s("name"))
        assertEquals(71, ratingOf(t.o("rating"))?.ovr)
        assertEquals(30, t.obj("record").i("pointsFor"))
        assertEquals("W1", t.obj("record").s("streak"))
        assertEquals(1, t.a("schedule").length())
        val roster = t.a("roster").mapObjs { it }
        assertEquals(2, roster.size)
        assertEquals("QB", roster[0].s("position"))
        assertEquals(12, roster[0].i("number"))
        assertEquals(87, roster[0].i("rating"))
        assertTrue(roster[0].isNull("injury"))
        assertTrue(roster[1].obj("injury").outForSeason())
    }

    @Test fun unknownClubIsNull() {
        assertNull(assembleTeam("XYZ", list, standings, games, raw))
    }

    @Test fun worksWithoutTheOptionalReplies() {
        val t = assembleTeam("OC1", list, null, null, null)!!
        assertEquals(0, t.a("roster").length())
        assertEquals(0, t.a("schedule").length())
        assertTrue(t.isNull("record"))
    }
}
