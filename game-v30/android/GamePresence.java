package com.casualtiesport.selfhost;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import java.net.URL;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class GamePresence {
    private static final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private static final String SESSION = UUID.randomUUID().toString();
    private static Application app;
    private static SharedPreferences account;
    private static volatile boolean started, foreground, inWorld;
    private static String version;
    private static int sequence;

    private static final SharedPreferences.OnSharedPreferenceChangeListener login = (prefs, key) -> {
        if ("cu_auth_token".equals(key) && started) worker.execute(GamePresence::send);
    };

    static void initialize(Application application) {
        app = application;
        account = app.getSharedPreferences(app.getPackageName() + ".v2.playerprefs", Context.MODE_PRIVATE);
        try {
            version = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            version = "0.0.0";
        }
        account.registerOnSharedPreferenceChangeListener(login);
        worker.scheduleWithFixedDelay(() -> { if (foreground) send(); }, 30, 30, TimeUnit.SECONDS);
    }

    static String version() { return version == null ? "0.0.0" : version; }
    static boolean inMenu() { return foreground && !inWorld; }

    static void setForeground(boolean active) {
        if (foreground == active) return;
        foreground = active;
        started = true;
        worker.execute(GamePresence::send);
    }

    // 调用来自 Unity 主线程，只有状态变化才排队发送。
    static void recordWorld(boolean active) {
        if (inWorld == active) return;
        inWorld = active;
        if (foreground) worker.execute(GamePresence::send);
    }

    private static void send() {
        String origin = PartnerBrowserActivity.gameOrigin(app);
        if (origin == null || !origin.equals(account.getString("cu_browser_login_origin", ""))) return;
        String token = account.getString("cu_auth_token", "");
        if (token.isEmpty()) return;
        try {
            String state = !foreground ? "background" : inWorld ? "playing" : "menu";
            byte[] body = new JSONObject().put("version", version()).put("session", SESSION)
                    .put("seq", ++sequence).put("state", state).toString().getBytes(StandardCharsets.UTF_8);
            HttpsURLConnection connection = (HttpsURLConnection)new URL(origin + "/api/game-presence").openConnection();
            try {
                connection.setRequestMethod("POST");
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(4000);
                connection.setReadTimeout(6500);
                connection.setDoOutput(true);
                connection.setRequestProperty("Authorization", token);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(body); }
                connection.getResponseCode();
            } finally {
                connection.disconnect();
            }
        } catch (java.io.IOException | org.json.JSONException ignored) {
            // 下一次心跳会提交当时的状态。
        }
    }
}
