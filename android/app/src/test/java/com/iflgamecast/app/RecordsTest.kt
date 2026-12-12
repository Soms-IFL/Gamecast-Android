package com.iflgamecast.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Record-book entries, as GET /api/v1/records?group=… returned them (fixtures captured from the live server). */
class RecordsTest {
    private fun fixture(name: String) = JSONObject(javaClass.getResource("/api/$name")!!.readText())
    private fun entries(name: String, group: String): List<JSONObject> =
        fixture(name).a("groups").mapObjs { it }.first { it.s("id") == group }.a("categories").mapObjs { it }.first { it.a("entries").length() > 0 }.a("entries").mapObjs { it }

    @Test fun valuesAreFormattedByUnit() {
        assertEquals("1,234", fmtRecordValue(1234.0, "yards"))
        assertEquals("52", fmtRecordValue(52.0, "points"))
        assertEquals("12:05", fmtRecordValue(725.0, "time"))
        assertEquals("44.5", fmtRecordValue(44.5, ""))
    }

    @Test fun aPlayRecordLinksToItsPlay() {
        val e = entries("records_plays.json", "plays").first()
        assertTrue(recordPlay(e) > 0)
        assertEquals(e.o("play")!!.i("n"), recordPlay(e))
        val detail = recordDetail("plays", e)
        assertTrue(detail, detail.contains("Q${e.o("play")!!.i("quarter")}"))
        assertTrue(detail, detail.contains("vs "))
    }

    @Test fun theLinkIsUsedWhenThePlayObjectIsMissing() {
        val e = JSONObject("""{"game":{"id":"W6G6","season":4,"playUrl":"/api/v1/games/W6G6?play=165"}}""")
        assertEquals(165, recordPlay(e))
        assertEquals(0, recordPlay(JSONObject("""{"game":{"id":"W6G6","season":4,"url":"/api/v1/games/W6G6"}}""")))
        assertEquals(0, recordPlay(JSONObject("{}")))
    }

    @Test fun streaksShowTheirSpan() {
        val e = entries("records_streaks.json", "streaks").first()
        val detail = recordDetail("streaks", e)
        assertTrue(detail, detail.contains("–"))
        assertEquals(0, recordPlay(e))                                   // not about a single play
    }

    @Test fun driveDetailNamesTheDrive() {
        val detail = recordDetail("drives", entries("records_drives_s3.json", "drives").first())
        assertTrue(detail, detail.contains("plays") && detail.contains("yds"))
    }

    @Test fun routeSeasonOverrides() {
        assertEquals(3, effectiveSeason(-1, 3))      // browsing season 3
        assertEquals(null, effectiveSeason(-1, null))
        assertEquals(null, effectiveSeason(0, 3))    // a notification: always the current season
        assertEquals(2, effectiveSeason(2, null))    // a record from season 2
    }
}
