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
 * Keeps the game alarms. Every game the user follows gets one exact alarm a little before its scheduled kickoff. When it fires, the
 * {@link LiveService} connects to the server's live stream, so the kickoff alert, the live score and the final score go out the moment they
 * happen on air (a game that starts late because the one before it ran long is simply waited for). If the service can't be started, the
 * receiver falls back to checking the server every {@link #TICK_MS}.
 * The list is stored so alarms can be restored after a reboot. Entries: {id, ms, label, kick, score}. Options: {live, final, focus}.
 */
final class GameAlarms {
    static final String ACTION = "com.iflgamecast.app.GAME_START";
    static final String ACTION_TICK = "com.iflgamecast.app.GAME_TICK";
    private static final String PREFS = "ifl_alarms";
    private static final String KEY_BASE = "base";
    private static final String KEY_LIST = "list";
    private static final String KEY_OPTS = "opts";

    /** Connect this long before a scheduled kickoff, so the first play is caught as it airs. */
    static final long LEAD_MS = 90_000L;
    /** Games air for about 8 minutes (longer in the playoffs); stop following one this long after its start whatever happens. */
    static final long FOLLOW_MS = 25 * 60_000L;
    /** Poll interval of the fallback used only when the live service can't run. */
    static final long TICK_MS = 30_000L;

    /** Set by the activity: true while the app is on screen. */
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

    static JSONArray list(Context c) {
        try { return new JSONArray(prefs(c).getString(KEY_LIST, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    /** The stored entry for a game, or null when the user doesn't follow it. */
    static JSONObject entry(Context c, String id) {
        JSONArray l = list(c);
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o != null && id.equalsIgnoreCase(o.optString("id"))) return o;
        }
        return null;
    }

    /** Replace all alarms with the given games and options. */
    static void apply(Context c, String base, JSONArray games, JSONObject opts) {
        cancelAlarms(c);     // the stored list is replaced in one go: a running LiveService must never see it empty in between
        prefs(c).edit().putString(KEY_BASE, base).putString(KEY_LIST, games.toString()).putString(KEY_OPTS, opts.toString()).apply();
        scheduleStored(c);
        LiveService.followsChanged();
    }

    /** Arms every stored game. A game that is already on (or about to be) gets an alarm right away, which starts the live service. */
    static void scheduleStored(Context c) {
        JSONArray l = list(c);
        long now = System.currentTimeMillis();
        boolean soon = false;
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null) continue;
            long ms = o.optLong("ms");
            String id = o.optString("id"), label = o.optString("label", "");
            if (ms - LEAD_MS > now) schedule(c, id, label, ms);
            else if (now < ms + FOLLOW_MS) soon = true;
        }
        if (soon) set(c, pending(c, ACTION, "now", "", 0L), now + 1_000L);
    }

    /** Alerts are off: forget every followed game, and take down the live score if one is showing. */
    static void cancelAll(Context c) {
        cancelAlarms(c);
        JSONArray l = list(c);
        prefs(c).edit().putString(KEY_LIST, "[]").apply();
        LiveService.followsChanged();
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o != null) GameAlarmReceiver.cancel(c, GameAlarmReceiver.liveId(o.optString("id")));
        }
    }

    private static void cancelAlarms(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        JSONArray l = list(c);
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id");
            am.cancel(pending(c, ACTION, id, "", 0L));
            am.cancel(pending(c, ACTION_TICK, id, "", 0L));
        }
        am.cancel(pending(c, ACTION, "now", "", 0L));
    }

    /** Exact alarms are what keeps alerts on time. Android 13+ grants them to this app at install (USE_EXACT_ALARM); 12 asks the user. */
    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        return ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).canScheduleExactAlarms();
    }

    /** A game moved to a new time: re-arm its alarm and remember the new time, so a reboot restores the right one. */
    static void reschedule(Context c, String id, long ms) {
        JSONArray l = list(c);
        String label = "";
        try {
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.getJSONObject(i);
                if (id.equalsIgnoreCase(o.optString("id"))) { o.put("ms", ms); label = o.optString("label", ""); }
            }
            prefs(c).edit().putString(KEY_LIST, l.toString()).apply();
        } catch (Exception ignored) { }
        // already due but not next on air: look again in a minute, not every second
        long now = System.currentTimeMillis();
        if (ms - LEAD_MS > now) schedule(c, id, label, ms);
        else set(c, pending(c, ACTION, id, label, ms), now + 60_000L);
    }

    static void schedule(Context c, String id, String label, long ms) {
        set(c, pending(c, ACTION, id, label, ms), Math.max(System.currentTimeMillis() + 1_000L, ms - LEAD_MS));
    }

    /** The fallback's next check of a game that is on (or about to be). */
    static void scheduleTick(Context c, String id, String label, long startMs, long at) {
        set(c, pending(c, ACTION_TICK, id, label, startMs), at);
    }

    private static void set(Context c, PendingIntent pi, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);   // inexact: may arrive late
    }

    /** The same PendingIntent (same request code) is rebuilt to cancel or replace an alarm. */
    private static PendingIntent pending(Context c, String action, String id, String label, long ms) {
        Intent i = new Intent(c, GameAlarmReceiver.class).setAction(action);
        i.putExtra("id", id).putExtra("label", label).putExtra("ms", ms);
        int code = (action.equals(ACTION_TICK) ? "tick:" : "start:").concat(id).hashCode();
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
