package com.iflgamecast.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The notification wording and which games get which alerts. */
class NotifyTest {
    // ---- wording
    @Test fun kickoffText() {
        val t = NotifyText.kickoff("ARG", "MON", "Argiroupolis Silvers", "Montford Monarchs")
        assertEquals("Game starting: ARG @ MON", t[0])
        assertEquals("Argiroupolis Silvers at Montford Monarchs — live now", t[1])
    }

    @Test fun liveScoreNeutral() {
        val t = NotifyText.live("ARG", "MON", "Silvers", "Monarchs", 14, 7, 2, "4:12", "")
        assertEquals("ARG 14 – 7 MON", t[0])
        assertEquals("Q2 4:12 · Silvers lead Monarchs by 7", t[1])
    }

    @Test fun liveScoreFromOneTeamsSide() {
        assertEquals("Q3 0:45 · Monarchs trail by 3", NotifyText.live("ARG", "MON", "Silvers", "Monarchs", 17, 14, 3, "0:45", "MON")[1])
        assertEquals("Q3 0:45 · Silvers lead by 3", NotifyText.live("ARG", "MON", "Silvers", "Monarchs", 17, 14, 3, "0:45", "ARG")[1])
        assertEquals("Q1 · Tied", NotifyText.live("ARG", "MON", "Silvers", "Monarchs", 0, 0, 1, "", "ARG")[1])
    }

    @Test fun overtimeQuarterNames() {
        assertEquals("OT", NotifyText.quarter(5))
        assertEquals("2OT", NotifyText.quarter(6))
        assertEquals("Q4", NotifyText.quarter(4))
        assertEquals("", NotifyText.quarter(0))
    }

    @Test fun finalScore() {
        val t = NotifyText.fin("ARG", "MON", "Silvers", "Monarchs", 24, 17, false, "")
        assertEquals("FINAL: ARG 24 – 17 MON", t[0])
        assertEquals("Silvers beat Monarchs by 7", t[1])
        assertEquals("FINAL/OT: ARG 20 – 23 MON", NotifyText.fin("ARG", "MON", "Silvers", "Monarchs", 20, 23, true, "")[0])
        assertEquals("Silvers lose by 3", NotifyText.fin("ARG", "MON", "Silvers", "Monarchs", 20, 23, true, "ARG")[1])
        assertEquals("Monarchs win by 3", NotifyText.fin("ARG", "MON", "Silvers", "Monarchs", 20, 23, true, "MON")[1])
        assertEquals("Tie game", NotifyText.fin("ARG", "MON", "Silvers", "Monarchs", 10, 10, false, "")[1])
    }

    // ---- planning
    private val now = 1_000_000_000L
    private fun g(id: String, home: String, away: String, status: String = "scheduled", at: Long = now + 600_000) = GameLite(id, at, status, home, away, home, away)
    private val games = listOf(g("A", "MON", "ARG"), g("B", "NSO", "LAI"), g("C", "KYL", "PAR"), g("D", "MIS", "ASH", status = "final", at = now - 3_600_000), g("E", "MON", "KYL", status = "live", at = now - 120_000))

    private fun opts(mode: String = "all", teams: Set<String> = emptySet(), kick: Boolean = true, live: Boolean = true, fin: Boolean = true, scoreMode: String = "same", scoreTeam: String? = null) =
        NotifyOptions(mode, teams, kick, live, fin, scoreMode, scoreTeam)

    @Test fun allGamesGetEverything_finishedGamesNever() {
        val p = NotifyPlan.plan(games, opts(), now)
        assertEquals(listOf("E", "A", "B", "C"), p.map { it.id })        // soonest first; the finished game D is skipped
        assertTrue(p.first { it.id == "A" }.kick && p.first { it.id == "A" }.score)
    }

    @Test fun aGameThatIsAlreadyLiveGetsNoKickoffAlertButItsScoreIsFollowed() {
        val e = NotifyPlan.plan(games, opts(), now).first { it.id == "E" }
        assertFalse(e.kick); assertTrue(e.score)
    }

    @Test fun selectedTeamsOnly() {
        val p = NotifyPlan.plan(games, opts(mode = "teams", teams = setOf("ARG", "KYL")), now)
        assertEquals(setOf("A", "C", "E"), p.map { it.id }.toSet())      // ARG plays in A, KYL in C and E
    }

    @Test fun noTeamsSelectedMeansNothing() {
        assertTrue(NotifyPlan.plan(games, opts(mode = "teams", teams = emptySet()), now).isEmpty())
    }

    @Test fun kickoffOnlyDoesNotFollowScores() {
        val p = NotifyPlan.plan(games, opts(live = false, fin = false), now)
        assertTrue(p.all { it.kick && !it.score })
        assertFalse(p.any { it.id == "E" })                              // live game with nothing to send
    }

    @Test fun scoresOnlyForOneTeam_kickoffStillForSelection() {
        val o = opts(mode = "teams", teams = setOf("ARG"), scoreMode = "team", scoreTeam = "KYL")
        val p = NotifyPlan.plan(games, o, now).associateBy { it.id }
        assertTrue(p.getValue("A").kick && !p.getValue("A").score)      // ARG's game: kickoff alert, no score
        assertTrue(!p.getValue("C").kick && p.getValue("C").score)      // KYL's game: scores only
        assertTrue(p.getValue("E").score)                               // KYL is live in E
        assertFalse(p.containsKey("B"))
    }

    @Test fun keepsAGameThatIsRunningLateButNotAnOldOne() {
        val late = g("L", "MON", "ARG", at = now - 5 * 60_000)          // due 5 minutes ago, the game before it is still on
        val old = g("O", "MON", "ARG", at = now - 60 * 60_000)
        val p = NotifyPlan.plan(listOf(late, old), opts(), now)
        assertEquals(listOf("L"), p.map { it.id })
        assertTrue(p[0].kick && p[0].score)
    }

    @Test fun winChancesAlwaysAddUpTo100() {
        for (n in 0..1000) { val (a, h) = winPercents(n / 1000f); assertEquals("home = $n", 100, a + h) }
        assertEquals(100 to 0, winPercents(-0.2f))
        assertEquals(0 to 100, winPercents(1.2f))
    }

    @Test fun limitsTheNumberOfAlarms() {
        val many = (1..150).map { g("G$it", "MON", "ARG", at = now + it * 60_000L) }
        assertEquals(120, NotifyPlan.plan(many, opts(), now).size)
    }
}
