package com.iflgamecast.app;

/**
 * The wording of game notifications. Pure functions (no Android types) so the text can be unit-tested.
 * Every method returns {title, text}. [focus] is the abbreviation of the team the user follows closely ("" for none): when given,
 * the text is written from that team's side ("Silvers lead by 7"), otherwise neutrally ("Silvers lead Monarchs by 7").
 */
final class NotifyText {
    private NotifyText() {}

    static String quarter(int q) {
        if (q <= 0) return "";
        if (q <= 4) return "Q" + q;
        return q == 5 ? "OT" : (q - 4) + "OT";
    }

    /** "Game starting: ARG @ MON" */
    static String[] kickoff(String awayAbbr, String homeAbbr, String awayName, String homeName) {
        return new String[] { "Game starting: " + awayAbbr + " @ " + homeAbbr, awayName + " at " + homeName + " — live now" };
    }

    /** "ARG 14 – 7 MON" over "Q2 9:34 · Silvers lead Monarchs by 7". */
    static String[] live(String awayAbbr, String homeAbbr, String awayNick, String homeNick, int awayScore, int homeScore, int quarter, String clock, String focus) {
        String title = awayAbbr + " " + awayScore + " – " + homeScore + " " + homeAbbr;
        String when = quarter > 0 ? quarter(quarter) + (clock == null || clock.isEmpty() ? "" : " " + clock) : "";
        String state = lead(awayAbbr, homeAbbr, awayNick, homeNick, awayScore, homeScore, focus, false);
        return new String[] { title, when.isEmpty() ? state : when + " · " + state };
    }

    /** "FINAL: ARG 24 – 17 MON" over "Silvers beat Monarchs". */
    static String[] fin(String awayAbbr, String homeAbbr, String awayNick, String homeNick, int awayScore, int homeScore, boolean overtime, String focus) {
        String title = "FINAL" + (overtime ? "/OT" : "") + ": " + awayAbbr + " " + awayScore + " – " + homeScore + " " + homeAbbr;
        return new String[] { title, lead(awayAbbr, homeAbbr, awayNick, homeNick, awayScore, homeScore, focus, true) };
    }

    private static String lead(String awayAbbr, String homeAbbr, String awayNick, String homeNick, int a, int h, String focus, boolean over) {
        if (a == h) return over ? "Tie game" : "Tied";
        boolean awayAhead = a > h;
        int by = Math.abs(a - h);
        String winner = awayAhead ? awayNick : homeNick, loser = awayAhead ? homeNick : awayNick;
        if (focus != null && !focus.isEmpty()) {
            boolean focusIsAway = focus.equalsIgnoreCase(awayAbbr), focusIsHome = focus.equalsIgnoreCase(homeAbbr);
            if (focusIsAway || focusIsHome) {
                boolean focusAhead = focusIsAway == awayAhead;
                String me = focusIsAway ? awayNick : homeNick;
                if (over) return me + (focusAhead ? " win by " : " lose by ") + by;
                return me + (focusAhead ? " lead by " : " trail by ") + by;
            }
        }
        return over ? winner + " beat " + loser + " by " + by : winner + " lead " + loser + " by " + by;
    }
}
