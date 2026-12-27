package com.iflgamecast.app

import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The live stream (captured from a kickoff) and how its events change what Home shows. */
class LiveFeedTest {
    private fun details(aired: Int, home: Int, away: Int) = JSONObject(
        """{"live":true,"game":{"id":"W9G3","season":6,"status":"live","home":{"id":"ARG","abbr":"ARG","score":$home},"away":{"id":"ASH","abbr":"ASH","score":$away}},
           "progress":{"playsAired":$aired},"situation":{"quarter":1,"down":2,"toGo":4,"phase":"play"},"recentPlays":[{"n":$aired,"text":"old"}]}""")

    private fun play(n: Int, home: Int, away: Int) = JSONObject("""{"n":$n,"text":"new","score":{"home":$home,"away":$away}}""")

    @Test fun readsEventsAndSkipsPings() = runBlocking {
        val src = Buffer().writeUtf8("retry: 3000\n\nevent: idle\ndata: {\"next\":null}\n\n: ping\n\nid: W9G3:2\nevent: play\ndata: {\"n\":2}\n\n")
        val got = ArrayList<LiveEvent>()
        assertFalse(LiveStream.read(src) { got.add(it); false })
        assertEquals(listOf("idle", "play"), got.map { it.name })
        assertEquals("W9G3:2", got[1].id)
        assertNull(got[0].id)
        assertEquals(2, JSONObject(got[1].data).i("n"))
    }

    @Test fun readingStopsWhenAsked() = runBlocking {
        val src = Buffer().writeUtf8("event: idle\ndata: {}\n\nevent: play\ndata: {}\n\n")
        var n = 0
        assertTrue(LiveStream.read(src) { n++; true })
        assertEquals(1, n)
    }

    @Test fun aPlayMovesTheScoreAtOnceAndLeavesTheOldObjectAlone() {
        val before = details(10, 0, 3)
        val after = LiveMerge.play(before, play(11, 7, 3))
        val g = gameOf(after.obj("game"))
        assertEquals(7, g.home.score); assertEquals(3, g.away.score)
        assertEquals(listOf(10, 11), after.a("recentPlays").mapObjs { it.i("n") })
        assertEquals(11, LiveMerge.aired(after))
        assertEquals(0, gameOf(before.obj("game")).home.score)
        assertEquals(10, LiveMerge.aired(before))
    }

    @Test fun aReplayedPlayNeverTakesTheScoreBack() {
        val cur = details(20, 14, 10)
        assertSame(cur, LiveMerge.play(cur, play(12, 7, 3)))
    }

    @Test fun anAnswerOlderThanTheLastPlayIsRecognised() {
        val cur = details(20, 14, 10)
        assertTrue(LiveMerge.isBehind(cur, details(19, 7, 10)))
        assertFalse(LiveMerge.isBehind(cur, details(20, 14, 10)))
        assertFalse(LiveMerge.isBehind(null, details(1, 0, 0)))
        assertFalse(LiveMerge.isBehind(cur, JSONObject("""{"live":false}""")))
    }

    @Test fun aFinalBecomesAResult() {
        val ev = JSONObject("""{"id":"W9G3","status":"final","home":{"id":"ARG","score":21},"away":{"id":"ASH","score":27},"overtime":true,"winner":"ASH"}""")
        val g = LiveMerge.finalGame(details(180, 21, 24), ev)!!
        assertTrue(g.isFinal); assertTrue(g.overtime)
        assertEquals("ASH", g.winner); assertEquals(27, g.away.score); assertEquals(21, g.home.score)
        assertNull(LiveMerge.finalGame(details(180, 21, 24), JSONObject("""{"id":"W9G4"}""")))
    }

    @Test fun reconnectingKeepsTheRecentPlaysOfTheSameGameOnly() {
        val ev = details(0, 0, 0).apply { remove("recentPlays"); remove("live") }
        assertEquals(1, LiveMerge.state(details(5, 0, 0), ev).a("recentPlays").length())
        val other = JSONObject(ev.toString()).apply { obj("game").put("id", "W9G4") }
        assertEquals(0, LiveMerge.state(details(5, 0, 0), other).a("recentPlays").length())
        assertTrue(LiveMerge.state(null, ev).b("live"))
    }

    @Test fun theDownIsOnlyShownDuringPlay() {
        fun text(phase: String) = situationText(JSONObject().put("down", 1).put("toGo", 10).put("phase", phase))
        assertEquals("1st & 10", text("play"))
        assertEquals("Coin toss", text("coin"))
        assertEquals("Kickoff", text("kickoff"))
        assertEquals("Extra point", text("pat"))
        assertEquals("Final", text("final"))
    }
}
