package com.iflgamecast.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Career lines and origins, shaped like GET /api/v1/players/{id} → career and GET /players/former. */
class CareerTest {
    @Test fun quarterbackLine() {
        val t = JSONObject("""{"gp":30,"py":6766,"ptd":42,"pint":20}""")
        assertEquals("6,766 pass yds, 42 TD, 20 INT", careerLine("QB", t))
    }

    @Test fun defenderAndKickerLines() {
        assertEquals("14 tackles, 4 sacks", careerLine("DL", JSONObject("""{"gp":10,"tk":14,"sacks":4}""")))
        assertEquals("22/25 FG, 40 XP", careerLine("K", JSONObject("""{"gp":15,"fgm":22,"fga":25,"xpm":40}""")))
        assertEquals("50 punts, 44.5 avg", careerLine("P", JSONObject("""{"gp":15,"pn":50,"pny":2225}""")))
    }

    @Test fun linemenAndEmptyStats() {
        assertEquals("Offensive line (no individual stats)", careerLine("OL", JSONObject("""{"gp":15}""")))
        assertEquals("No recorded stats", careerLine("RB", null))
        assertEquals("No recorded stats", careerLine("RB", JSONObject("{}")))
    }

    @Test fun origins() {
        assertEquals("Drafted in Season 2 · round 1, pick 3", originText(JSONObject("""{"type":"draft","season":2,"round":1,"pick":3}""")))
        assertEquals("Original roster", originText(JSONObject("""{"type":"original"}""")))
        assertNull(originText(null))
    }
}
