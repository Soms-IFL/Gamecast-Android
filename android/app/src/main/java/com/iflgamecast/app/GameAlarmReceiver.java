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
 * Game notifications. Fires at a game's start (kickoff alert, then it starts following the score) and on every "tick" while the game is on
 * (the score is kept up to date in one silent notification), and posts the final score when it ends. It re-checks the server each time, so
 * moved, cancelled and finished games are handled. All the wording is in {@link NotifyText}.
 */
public class GameAlarmReceiver extends BroadcastReceiver {
    static final String CHANNEL = "game_start";   // kickoff alerts: heads-up, with sound
    static final String CHANNEL_LIVE = "game_live";   // live score: quiet, updated in place
    static final String CHANNEL_FINAL = "game_final"; // final score

    @Override
    public void onReceive(final Context ctx, final Intent intent) {
        final PendingResult result = goAsync();
        new Thread(() -> {
            try {
                handle(ctx.getApplicationContext(), intent);
            } catch (Exception ignored) {
            } finally {
                result.finish();
            }
        }).start();
    }

    private void handle(Context c, Intent intent) throws Exception {
        String id = intent.getStringExtra("id");
        String label = intent.getStringExtra("label");
        long ms = intent.getLongExtra("ms", 0);
        boolean kick = intent.getBooleanExtra("kick", true), score = intent.getBooleanExtra("score", false);
        boolean tick = GameAlarms.ACTION_TICK.equals(intent.getAction());
        if (id == null) return;
        if (label == null) label = "";
        JSONObject opts = GameAlarms.opts(c);
        boolean wantLive = score && opts.optBoolean("live", true), wantFinal = score && opts.optBoolean("final", true);
        String focus = opts.optString("focus", "");
        long now = System.currentTimeMillis();

        JSONObject root;
        try {
            root = fetch(GameAlarms.base(c) + "/api/v1/games/" + id);
        } catch (Exception offline) {
            // no network: a start alarm still gives the plain kickoff alert; a tick just tries again shortly
            if (!tick && kick) postKick(c, id, id.equals(label) || label.isEmpty() ? id : label, "Kickoff — tap to watch live");
            else if (tick && now < ms + GameAlarms.FOLLOW_MS) GameAlarms.scheduleTick(c, id, label, ms, kick, score, now + GameAlarms.TICK_MS);
            return;
        }
        JSONObject g = root.getJSONObject("game");
        String status = g.optString("status");
        JSONObject home = g.getJSONObject("home"), away = g.getJSONObject("away");
        long startsAt = g.isNull("startsAtMs") ? 0 : g.optLong("startsAtMs");
        if (startsAt == 0) startsAt = ms;
        String key = id + "@" + g.optInt("season", 0);

        if ("final".equals(status)) {
            // a result is only worth announcing soon after the game; a stale alarm (e.g. restored after a long reboot) stays quiet
            if (wantFinal && now < startsAt + GameAlarms.FOLLOW_MS && !state(c).getBoolean("final:" + key, false)) {
                state(c).edit().putBoolean("final:" + key, true).apply();
                postFinal(c, id, g, focus);
            } else if (score) {
                ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(id.hashCode());   // clear the live-score notification
            }
            return;
        }
        if ("scheduled".equals(status)) {
            if (g.isNull("startsAtMs")) return;                                   // schedule paused / unset
            if (startsAt > now + 120_000) {                                       // moved later: try again then
                if (tick) return;
                GameAlarms.reschedule(c, id, label, startsAt, kick, score);
                return;
            }
        }

        if (!tick && kick) {
            String[] t = NotifyText.kickoff(away.optString("abbr"), home.optString("abbr"), away.optString("name"), home.optString("name"));
            postKick(c, id, t[0], t[1]);
        }
        if (!(wantLive || wantFinal)) return;
        boolean onAir = "live".equals(status);
        if (onAir && wantLive && !GameAlarms.appVisible) postLive(c, id, g, root.optJSONObject("situation"), focus);
        // keep following until it ends (or we have followed for long enough)
        if (now < startsAt + GameAlarms.FOLLOW_MS) GameAlarms.scheduleTick(c, id, label, startsAt, kick, score, now + GameAlarms.TICK_MS);
    }

    private static SharedPreferences state(Context c) {
        return c.getSharedPreferences("ifl_alarm_state", Context.MODE_PRIVATE);
    }

    private static String focusAbbr(JSONObject home, JSONObject away, String focus) {
        if (focus == null || focus.isEmpty()) return "";
        if (focus.equalsIgnoreCase(home.optString("id")) || focus.equalsIgnoreCase(home.optString("abbr"))) return home.optString("abbr");
        if (focus.equalsIgnoreCase(away.optString("id")) || focus.equalsIgnoreCase(away.optString("abbr"))) return away.optString("abbr");
        return "";
    }

    private void postLive(Context c, String id, JSONObject g, JSONObject situation, String focus) throws Exception {
        JSONObject home = g.getJSONObject("home"), away = g.getJSONObject("away");
        int q = situation == null ? 0 : situation.optInt("quarter", 0);
        String clock = situation == null ? "" : situation.optString("clock", "");
        String[] t = NotifyText.live(away.optString("abbr"), home.optString("abbr"), away.optString("nickname"), home.optString("nickname"),
                away.optInt("score"), home.optInt("score"), q, clock, focusAbbr(home, away, focus));
        notify(c, id, CHANNEL_LIVE, "Live scores", Notification.CATEGORY_STATUS, t[0], t[1], true);
    }

    private void postFinal(Context c, String id, JSONObject g, String focus) throws Exception {
        JSONObject home = g.getJSONObject("home"), away = g.getJSONObject("away");
        String[] t = NotifyText.fin(away.optString("abbr"), home.optString("abbr"), away.optString("nickname"), home.optString("nickname"),
                away.optInt("score"), home.optInt("score"), g.optBoolean("overtime"), focusAbbr(home, away, focus));
        notify(c, id, CHANNEL_FINAL, "Final scores", Notification.CATEGORY_EVENT, t[0], t[1], false);
    }

    private void postKick(Context c, String id, String title, String text) {
        notify(c, id, CHANNEL, "Game start alerts", Notification.CATEGORY_EVENT, title, text, false);
    }

    /** Sample notifications for the "Send a test" button in settings. */
    static void postSamples(Context c) {
        GameAlarmReceiver r = new GameAlarmReceiver();
        String[] k = NotifyText.kickoff("ARG", "MON", "Argiroupolis Silvers", "Montford Monarchs");
        r.notify(c, "TEST-K", CHANNEL, "Game start alerts", Notification.CATEGORY_EVENT, k[0], k[1], false);
        String[] l = NotifyText.live("ARG", "MON", "Silvers", "Monarchs", 14, 7, 2, "4:12", "");
        r.notify(c, "TEST-L", CHANNEL_LIVE, "Live scores", Notification.CATEGORY_STATUS, l[0], l[1], true);
        String[] f = NotifyText.fin("ARG", "MON", "Silvers", "Monarchs", 24, 17, false, "");
        r.notify(c, "TEST-F", CHANNEL_FINAL, "Final scores", Notification.CATEGORY_EVENT, f[0], f[1], false);
    }

    private void notify(Context c, String id, String channel, String channelName, String category, String title, String text, boolean quiet) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (!nm.areNotificationsEnabled()) return;
        int importance = quiet ? NotificationManager.IMPORTANCE_LOW : CHANNEL.equals(channel) ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_DEFAULT;
        nm.createNotificationChannel(new NotificationChannel(channel, channelName, importance));

        Intent open = new Intent(c, MainActivity.class)
                .putExtra("route", "#/game/" + id)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(c, id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent watchIntent = new Intent(c, MainActivity.class)
                .putExtra("route", "#/watch/" + id)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent watch = PendingIntent.getActivity(c, ("w:" + id).hashCode(), watchIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat_football)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(category)
                .setAutoCancel(!quiet)
                .setOnlyAlertOnce(true)
                .setContentIntent(tap)
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c, R.drawable.ic_stat_football), CHANNEL_FINAL.equals(channel) ? "Replay" : "Watch", watch).build());
        if (quiet) b.setOngoing(true).setShowWhen(false).setTimeoutAfter(GameAlarms.FOLLOW_MS);
        nm.notify(id.hashCode(), b.build());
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
