package com.iflgamecast.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Keeps the game alarms. For each game the user follows there is a start alarm (kickoff alert, then score tracking) and, once the game is on,
 * a chain of short "tick" alarms that refresh the score until it ends. The list is stored so alarms can be restored after a reboot.
 * Entries: {id, ms, label, kick, score}. Options: {live, final, focus}.
 */
final class GameAlarms {
    static final String ACTION = "com.iflgamecast.app.GAME_START";
    static final String ACTION_TICK = "com.iflgamecast.app.GAME_TICK";
    private static final String PREFS = "ifl_alarms";
    private static final String KEY_BASE = "base";
    private static final String KEY_LIST = "list";
    private static final String KEY_OPTS = "opts";

    /** A game airs for about 7 minutes; stop following it this long after its start whatever happens. */
    static final long FOLLOW_MS = 20 * 60_000L;
    static final long TICK_MS = 45_000L;

    /** Set by the activity: true while the app is on screen (live score updates are skipped then, the app already shows them). */
    static volatile boolean appVisible = false;

    private GameAlarms() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String base(Context c) {
        return prefs(c).getString(KEY_BASE, "https://iflgamecast.colebolebole.xyz");
    }

    static JSONObject opts(Context c) {
        try { return new JSONObject(prefs(c).getString(KEY_OPTS, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** Replace all alarms with the given games and options. */
    static void apply(Context c, String base, JSONArray games, JSONObject opts) {
        cancelAll(c);
        prefs(c).edit().putString(KEY_BASE, base).putString(KEY_LIST, games.toString()).putString(KEY_OPTS, opts.toString()).apply();
        scheduleStored(c);
    }

    static void scheduleStored(Context c) {
        try {
            JSONArray list = new JSONArray(prefs(c).getString(KEY_LIST, "[]"));
            long now = System.currentTimeMillis();
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                long ms = o.getLong("ms");
                String id = o.getString("id"), label = o.optString("label", "");
                boolean kick = o.optBoolean("kick", true), score = o.optBoolean("score", false);
                if (ms > now - 60_000) schedule(c, id, label, ms, kick, score);
                else if (score && now < ms + FOLLOW_MS) scheduleTick(c, id, label, ms, kick, score, now + 3_000);   // already on air (or just restored after a reboot): follow it
            }
        } catch (Exception ignored) { }
    }

    static void cancelAll(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            JSONArray list = new JSONArray(prefs(c).getString(KEY_LIST, "[]"));
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                String id = o.getString("id"), label = o.optString("label", "");
                long ms = o.getLong("ms");
                boolean kick = o.optBoolean("kick", true), score = o.optBoolean("score", false);
                am.cancel(pending(c, ACTION, id, label, ms, kick, score));
                am.cancel(pending(c, ACTION_TICK, id, label, ms, kick, score));
            }
        } catch (Exception ignored) { }
        prefs(c).edit().putString(KEY_LIST, "[]").apply();
    }

    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        return ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).canScheduleExactAlarms();
    }

    /** A game moved to a new time: re-arm its alarm and remember the new time, so a reboot restores the right one. */
    static void reschedule(Context c, String id, String label, long ms, boolean kick, boolean score) {
        try {
            JSONArray list = new JSONArray(prefs(c).getString(KEY_LIST, "[]"));
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                if (id.equals(o.optString("id"))) o.put("ms", ms);
            }
            prefs(c).edit().putString(KEY_LIST, list.toString()).apply();
        } catch (Exception ignored) { }
        schedule(c, id, label, ms, kick, score);
    }

    static void schedule(Context c, String id, String label, long ms, boolean kick, boolean score) {
        set(c, pending(c, ACTION, id, label, ms, kick, score), ms);
    }

    /** The next score refresh for a game that is on (or about to be). */
    static void scheduleTick(Context c, String id, String label, long startMs, boolean kick, boolean score, long at) {
        set(c, pending(c, ACTION_TICK, id, label, startMs, kick, score), at);
    }

    private static void set(Context c, PendingIntent pi, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);   // inexact: may arrive a few minutes late
    }

    /** The same PendingIntent (same request code and extras) is rebuilt to cancel or replace an alarm. */
    private static PendingIntent pending(Context c, String action, String id, String label, long ms, boolean kick, boolean score) {
        Intent i = new Intent(c, GameAlarmReceiver.class).setAction(action);
        i.putExtra("id", id).putExtra("label", label).putExtra("ms", ms).putExtra("kick", kick).putExtra("score", score);
        int code = (action.equals(ACTION_TICK) ? "tick:" : "start:").concat(id).hashCode();
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
