package com.casualtiesport.selfhost;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;

/** 仅在游戏前台读取当前登录账号，避免晚到的旧响应写入新账号。 */
final class GameProfile {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int generation;
    private SharedPreferences prefs;
    private Application app;
    private int delay;

    void start(Application application) {
        stop();
        app = application;
        prefs = app.getSharedPreferences(app.getPackageName() + ".v2.playerprefs", 0);
        delay = 10000;
        ui.post(this::poll);
    }

    void stop() {
        generation++;
        ui.removeCallbacksAndMessages(null);
    }

    private boolean matches(String origin, String id, String token) {
        return origin != null && origin.equals(PartnerBrowserActivity.gameOrigin(app))
                && origin.equals(prefs.getString("cu_browser_login_origin", ""))
                && id.equals(prefs.getString("cu_auth_userid", ""))
                && token.equals(prefs.getString("cu_auth_token", ""));
    }

    private void poll() {
        final String origin = PartnerBrowserActivity.gameOrigin(app);
        final String id = prefs.getString("cu_auth_userid", "");
        final String token = prefs.getString("cu_auth_token", "");
        if (token.isEmpty() || !id.matches("[a-z0-9]{15}") || !matches(origin, id, token)) return;
        final int current = generation;
        new Thread(() -> {
            String username = null;
            try {
                JSONObject profile = PartnerBrowserActivity.post(origin + "/api/browser-login/profile",
                        new JSONObject(), token);
                String name = profile.getString("username");
                if (id.equals(profile.getString("id")) && PartnerBrowserActivity.validName(name)) username = name;
            } catch (Exception ignored) {
                // 断网或主服尚未升级时保留原登录信息，延长下次重试间隔。
            }
            final String result = username;
            ui.post(() -> {
                if (current != generation) return;
                if (result != null && matches(origin, id, token)
                        && !result.equals(prefs.getString("cu_auth_username", ""))) {
                    prefs.edit().putString("cu_auth_username", result).apply();
                }
                delay = result == null ? Math.min(120000, delay * 2) : 10000;
                ui.postDelayed(this::poll, delay);
            });
        }, "CuProfile").start();
    }
}
