package com.casualtiesport.selfhost;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONException;
import org.json.JSONObject;
import com.casualtiesport.selfhost.GameRoutePolicy.Result;

final class GameConnections {
    private GameConnections() {}

    static Result probe(String server, boolean lobby) {
        if (GameRoutePolicy.other(server) == null) return Result.REFUSED;
        HttpsURLConnection conn = null;
        try {
            String path = lobby ? "/api/lobbies" : "/api/status";
            conn = (HttpsURLConnection)new URL(server + path).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("Accept", "application/json");
            int status = conn.getResponseCode();
            if (status != 200)
                return GameRoutePolicy.transientStatus(server, status) ? Result.UNREACHABLE : Result.REFUSED;
            if (!lobby && !GameRoutePolicy.validGateway(server, conn.getHeaderField("X-Cu-Game-Origin"))) return Result.REFUSED;
            if (conn.getContentType() == null || !conn.getContentType().startsWith("application/json"))
                return Result.UNREACHABLE;
            try (InputStream response = conn.getInputStream()) {
                JSONObject data = new JSONObject(PartnerBrowserActivity.readText(response, 32768));
                if (data.getBoolean("closed")) return Result.REFUSED;
                if (lobby) return data.optJSONArray("lobbies") != null ? Result.READY : Result.UNREACHABLE;
                return data.getBoolean("online") && data.optBoolean("profileSync", false) ? Result.READY : Result.REFUSED;
            }
        } catch (IOException | JSONException | SecurityException failure) {
            return Result.UNREACHABLE;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    // 同一次提交切换 Unity 的两个 HTTP 地址和会话归属，绝不把自建服的凭证带到另一台服务器。
    static synchronized boolean select(Context context, String from, String to) {
        if (to == null || !to.equals(GameRoutePolicy.other(from))) return false;
        String active = PartnerBrowserActivity.gameOrigin(context);
        if (to.equals(active)) return true;
        if (!from.equals(active)) return false;
        SharedPreferences prefs = context.getSharedPreferences(context.getPackageName() + ".v2.playerprefs", 0);
        SharedPreferences.Editor edit = prefs.edit().putString(GameRoutePolicy.KEY, to)
                .putString("cu_accounts_url", to).putString("cu_relay_http_url", to);
        String owner = prefs.getString("cu_browser_login_origin", "");
        if (from.equals(owner)) edit.putString("cu_browser_login_origin", to);
        else if (!to.equals(owner)) edit.remove("cu_auth_token").remove("cu_auth_userid")
                .remove("cu_auth_username").remove("cu_browser_login_origin");
        if (!edit.commit()) return false;
        GameDiagnostics.originUpdated();
        return true;
    }

    static void onLaunch(Activity game) {
        String current = PartnerBrowserActivity.gameOrigin(game);
        if (GameRoutePolicy.other(current) == null) return;
        new Thread(() -> {
            String target = GameRoutePolicy.replacement(current, true, GameConnections::probe);
            if (target == null) return;
            game.runOnUiThread(() -> {
                if (game.isFinishing() || game.isDestroyed() || !GamePresence.inMenu()
                        || !current.equals(PartnerBrowserActivity.gameOrigin(game))) return;
                if (select(game, current, target)) Toast.makeText(game,
                        GameRoutePolicy.WEBSITE.equals(target) ? "直连未通，已切回主线路" : "主线路未通，已切换到备用直连",
                        Toast.LENGTH_LONG).show();
            });
        }, "CuRoute-launch").start();
    }
}
