package com.iflgamecast.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Game alarms land here. A start alarm hands over to {@link LiveService}, which follows the live stream and posts everything as it airs.
 * Only when that service can't be started (the system refused it) does this receiver follow the game itself, checking the server every
 * {@link GameAlarms#TICK_MS}. The notification building is shared with the service; all the wording is in {@link NotifyText}.
 */
public class GameAlarmReceiver extends BroadcastReceiver {
    static final String CHANNEL = "game_start";        // kickoff alerts: heads-up, with sound
    static final String CHANNEL_LIVE = "game_live";    // live score: quiet, updated in place
    static final String CHANNEL_FINAL = "game_final";  // final score

    @Override
    public void onReceive(final Context ctx, final Intent intent) {
        final Context c = ctx.getApplicationContext();
        if (GameAlarms.ACTION.equals(intent.getAction())) {
            try {
                LiveService.start(c);
                return;
            } catch (Exception refused) {
                // fall through: follow it the old way
            }
        }
        final PendingResult result = goAsync();
        new Thread(() -> {
            try {
                handle(c, intent);
            } catch (Exception ignored) {
            } finally {
                result.finish();
            }
        }).start();
    }

    /** Fallback: one check of a followed game, re-armed every TICK_MS until it ends. */
    private void handle(Context c, Intent intent) throws Exception {
        String id = intent.getStringExtra("id");
        if (id == null || "now".equals(id)) {
            // "now" means "whatever is on": find the followed games that are close and check each
            org.json.JSONArray l = GameAlarms.list(c);
            long now = System.currentTimeMillis();
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.optJSONObject(i);
                if (o != null && o.optLong("ms") - GameAlarms.LEAD_MS <= now && now < o.optLong("ms") + GameAlarms.FOLLOW_MS)
                    check(c, o.optString("id"), o.optString("label"), o.optLong("ms"), false);
            }
            return;
        }
        check(c, id, intent.getStringExtra("label"), intent.getLongExtra("ms", 0), GameAlarms.ACTION_TICK.equals(intent.getAction()));
    }

    private void check(Context c, String id, String label, long ms, boolean tick) throws Exception {
        if (label == null) label = "";
        JSONObject e = GameAlarms.entry(c, id);
        if (e == null) return;     // no longer followed (alerts turned off, or the game dropped from the picks): a leftover alarm stops here
        boolean kick = e.optBoolean("kick", true), score = e.optBoolean("score", false);
        JSONObject opts = GameAlarms.opts(c);
        boolean wantLive = score && opts.optBoolean("live", true), wantFinal = score && opts.optBoolean("final", true);
        String focus = opts.optString("focus", "");
        long now = System.currentTimeMillis();

        JSONObject root;
        try {
            root = fetch(GameAlarms.base(c) + "/api/v1/games/" + id);
        } catch (Exception offline) {
            if (now < ms + GameAlarms.FOLLOW_MS) GameAlarms.scheduleTick(c, id, label, ms, now + GameAlarms.TICK_MS);
            return;
        }
        JSONObject g = root.getJSONObject("game");
        String status = g.optString("status");
        long startsAt = g.isNull("startsAtMs") ? ms : g.optLong("startsAtMs");
        String key = id + "@" + g.optInt("season", 0);

        if ("final".equals(status)) {
            cancel(c, liveId(id));
            if (wantFinal && now < startsAt + GameAlarms.FOLLOW_MS && markOnce(c, "final:" + key)) postFinal(c, id, g, focus);
            return;
        }
        if ("scheduled".equals(status)) {
            if (g.isNull("startsAtMs")) return;                                       // schedule paused / unset
            if (startsAt - GameAlarms.LEAD_MS > now) { GameAlarms.reschedule(c, id, startsAt); return; }   // moved later
            GameAlarms.scheduleTick(c, id, label, startsAt, now + 10_000L);          // about to start: look again soon
            return;
        }
        // live
        if (kick && markOnce(c, "kick:" + key)) postKick(c, id, g);
        if (wantLive) postLive(c, id, g, root.optJSONObject("situation"), focus);
        if (now < startsAt + GameAlarms.FOLLOW_MS) GameAlarms.scheduleTick(c, id, label, startsAt, now + GameAlarms.TICK_MS);
    }

    /* ---------------------------------------------------------------- shared with LiveService */

    static SharedPreferences state(Context c) {
        return c.getSharedPreferences("ifl_alarm_state", Context.MODE_PRIVATE);
    }

    /** True the first time it's called for [key] (so each kickoff and final is announced once, by whichever path sees it first). */
    static synchronized boolean markOnce(Context c, String key) {
        if (state(c).getBoolean(key, false)) return false;
        state(c).edit().putBoolean(key, true).apply();
        return true;
    }

    static int liveId(String id) { return ("live:" + id).hashCode(); }
    static int kickId(String id) { return ("kick:" + id).hashCode(); }
    static int finalId(String id) { return ("final:" + id).hashCode(); }

    static void cancel(Context c, int notificationId) {
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(notificationId);
    }

    static String focusAbbr(JSONObject home, JSONObject away, String focus) {
        if (focus == null || focus.isEmpty()) return "";
        if (focus.equalsIgnoreCase(home.optString("id")) || focus.equalsIgnoreCase(home.optString("abbr"))) return home.optString("abbr");
        if (focus.equalsIgnoreCase(away.optString("id")) || focus.equalsIgnoreCase(away.optString("abbr"))) return away.optString("abbr");
        return "";
    }

    static void postKick(Context c, String id, JSONObject g) {
        JSONObject home = g.optJSONObject("home"), away = g.optJSONObject("away");
        if (home == null || away == null) return;
        String[] t = NotifyText.kickoff(away.optString("abbr"), home.optString("abbr"), away.optString("name"), home.optString("name"));
        notifyGame(c, id, kickId(id), CHANNEL, t[0], t[1], false, Notification.CATEGORY_EVENT);
    }

    static void postLive(Context c, String id, JSONObject g, JSONObject situation, String focus) {
        JSONObject home = g.optJSONObject("home"), away = g.optJSONObject("away");
        if (home == null || away == null) return;
        int q = situation == null ? 0 : situation.optInt("quarter", 0);
        String clock = situation == null ? "" : situation.optString("clock", "");
        String[] t = NotifyText.live(away.optString("abbr"), home.optString("abbr"), away.optString("nickname"), home.optString("nickname"),
                away.optInt("score"), home.optInt("score"), q, clock, focusAbbr(home, away, focus));
        notifyGame(c, id, liveId(id), CHANNEL_LIVE, t[0], t[1], true, Notification.CATEGORY_STATUS);
    }

    static void postFinal(Context c, String id, JSONObject g, String focus) {
        JSONObject home = g.optJSONObject("home"), away = g.optJSONObject("away");
        if (home == null || away == null) return;
        String[] t = NotifyText.fin(away.optString("abbr"), home.optString("abbr"), away.optString("nickname"), home.optString("nickname"),
                away.optInt("score"), home.optInt("score"), g.optBoolean("overtime"), focusAbbr(home, away, focus));
        notifyGame(c, id, finalId(id), CHANNEL_FINAL, t[0], t[1], false, Notification.CATEGORY_EVENT);
    }

    /** Sample notifications for the "Send a test" button in settings. They have no game id, so tapping one just opens the app. */
    static void postSamples(Context c) {
        String[] k = NotifyText.kickoff("ARG", "FPF", "Argiroupolis Silvers", "Fillmore Park Falcons");
        notifyGame(c, "", kickId("TEST-K"), CHANNEL, k[0], k[1], false, Notification.CATEGORY_EVENT);
        String[] l = NotifyText.live("ARG", "FPF", "Silvers", "Falcons", 14, 7, 2, "4:12", "");
        Notification live = build(c, "", CHANNEL_LIVE, l[0], l[1], true, Notification.CATEGORY_STATUS);
        live.flags &= ~Notification.FLAG_ONGOING_EVENT;      // a sample can be swiped away
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.areNotificationsEnabled()) nm.notify(liveId("TEST-L"), live);
        String[] f = NotifyText.fin("ARG", "FPF", "Silvers", "Falcons", 24, 17, false, "");
        notifyGame(c, "", finalId("TEST-F"), CHANNEL_FINAL, f[0], f[1], false, Notification.CATEGORY_EVENT);
    }

    static void ensureChannels(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Game start alerts", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_LIVE, "Live scores", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_FINAL, "Final scores", NotificationManager.IMPORTANCE_DEFAULT));
    }

    static PendingIntent openIntent(Context c, String route, int code) {
        Intent open = new Intent(c, MainActivity.class).putExtra("route", route)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, code, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Builds a game notification (tap = game page, action = viewer). Live ones are quiet, ongoing and replaced in place. */
    static Notification build(Context c, String id, String channel, String title, String text, boolean quiet, String category) {
        ensureChannels(c);
        PendingIntent tap = openIntent(c, "#/game/" + id, ("g:" + id).hashCode());
        PendingIntent watch = openIntent(c, "#/watch/" + id, ("w:" + id).hashCode());
        Notification.Builder b = new Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat_football)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(category)
                .setAutoCancel(!quiet)
                .setOnlyAlertOnce(true)
                .setColor(0xFF2F6FE4)
                .setContentIntent(tap)
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c, R.drawable.ic_stat_football),
                        CHANNEL_FINAL.equals(channel) ? "Replay" : "Watch", watch).build());
        if (quiet) b.setOngoing(true).setShowWhen(false).setTimeoutAfter(GameAlarms.FOLLOW_MS);
        return b.build();
    }

    static void notifyGame(Context c, String id, int notificationId, String channel, String title, String text, boolean quiet, String category) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (!nm.areNotificationsEnabled()) return;
        nm.notify(notificationId, build(c, id, channel, title, text, quiet, category));
    }

    private JSONObject fetch(String url) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(8000);
        con.setReadTimeout(8000);
        con.setRequestProperty("Accept", "application/json");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            return new JSONObject(sb.toString());
        } finally {
            con.disconnect();
        }
    }
}
