package com.iflgamecast.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Season 5 (two conferences, 24 clubs) as the live API sends it. */
class Season5Test {
    private val falcons = """{"id":"OC1","abbr":"FPF","name":"Fillmore Park Falcons","city":"Fillmore Park","nickname":"Falcons","placeholder":false,
        "colors":["#122341","#ef5432"],"logo":"/logos/Fillmore%20Park%20Falcons.svg","division":{"id":"OFC-Central","name":"OFC Central","conference":"OFC"},
        "record":"1-0","rating":{"ovr":71,"off":72,"def":70}}"""

    @Test fun clubIdAndAbbreviationDiffer() {
        val t = teamOf(JSONObject(falcons))
        assertEquals("OC1", t.id)          // what links and comparisons use
        assertEquals("FPF", t.abbr)        // what is shown
        assertEquals("OFC", t.conference)
        assertFalse(t.placeholder)
    }

    @Test fun listingCarriesDivisionAndConference() {
        val l = teamListingOf(JSONObject(falcons))
        assertEquals("OFC Central", l.division)
        assertEquals("OFC", l.conference)
        assertEquals(71, l.rating?.ovr)
    }

    @Test fun conferenceFromDivisionName() {
        assertEquals("RFC", conferenceOfDivision("RFC West"))
        assertEquals("OFC", conferenceOfDivision("OFC-East"))
        assertNull(conferenceOfDivision("IFL West"))                 // before the split
        assertEquals("RFC", conferenceOfDivision("Anything", "RFC"))  // the field wins when present
    }

    @Test fun divisionsSortWestCentralEast() {
        val names = listOf("RFC East", "RFC West", "RFC Central").sortedBy { divisionRank(it) }
        assertEquals(listOf("RFC West", "RFC Central", "RFC East"), names)
    }

    @Test fun playoffGameShowsItsRound() {
        val g = gameOf(JSONObject("""{"id":"P-RFC-CC","season":5,"week":"P","label":"RFC Championship","stage":"semi","playoff":true,
            "round":"RFC Championship","conference":"RFC","status":"scheduled","startsAtMs":null,
            "home":{"id":"MIS","abbr":"MIS","name":"Miskauga Boulders","colors":["#5f646c","#e07b24"]},
            "away":{"id":"KYL","abbr":"KYL","name":"Kyleton Polar Bears","colors":["#2f7fc1","#e8f1f8"]}}"""))
        assertEquals("RFC Championship", g.weekLabel)
        assertEquals("RFC", g.conference)
        assertEquals(5, g.season)
        assertFalse(g.isBowl)
    }

    @Test fun bowlHasNoConference() {
        val g = gameOf(JSONObject("""{"id":"P-F","week":"P","label":"IFL Bowl","stage":"bowl","playoff":true,"round":"IFL Bowl","conference":null,
            "status":"scheduled","home":{"id":"ARG"},"away":{"id":"MIS"}}"""))
        assertTrue(g.isBowl)
        assertNull(g.conference)
        assertEquals("IFL Bowl", g.weekLabel)
    }

    @Test fun regularSeasonGameIsAWeek() {
        val g = gameOf(JSONObject("""{"id":"W1G1","week":1,"label":null,"stage":"reg","playoff":false,"round":null,"status":"final","home":{"id":"OC1"},"away":{"id":"ARG"}}"""))
        assertEquals("Week 1", g.weekLabel)
        assertNull(g.round)
    }

    @Test fun oddsNoteNamesTheConferenceSeed() {
        val o = OddsResult(emptyMap(), emptyMap(), true, listOf("ASH", "ARG", "OC1", "DEN", "MIS", "KYL", "PAR", "LAI"), null, 192, 192, 800, split = true)
        assertEquals("No. 3 seed in the OFC.", o.note("OC1"))
        assertEquals("No. 2 seed in the RFC.", o.note("KYL"))
        assertEquals("Missed the playoffs this season.", o.note("NSO"))
    }
}
