package com.casualtiesport.selfhost;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

public final class BrowserLoginApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private static final String UNITY_ACTIVITY = "com.casualtiesport.render.CuUnityActivity";
    private static final String WIKI_LOCALE = "WikiChinese";
    private boolean offeredSetup;

    // CuUnityActivity 在 Unity 创建图形设备前调用。沿用游戏的 setChoice 和 confirmBoot。
    public static String rendererArguments(android.content.Context context, String original,
                                           int choice, boolean supportsVulkan) {
        SharedPreferences prefs = context.getSharedPreferences("cu_renderer", MODE_PRIVATE);
        RendererPolicy policy = new RendererPolicy(choice, supportsVulkan, prefs.getBoolean("boot_pending", false));
        SharedPreferences.Editor editor = prefs.edit().putBoolean("boot_pending", policy.vulkan);
        if (policy.fellBack) {
            editor.putInt("choice", RendererPolicy.GLES).putBoolean("fell_back", true);
        }
        // 必须先写入启动标志，进程在初始化图形设备时退出也能在下次进入时恢复。
        if (!editor.commit() && policy.vulkan) {
            policy = new RendererPolicy(RendererPolicy.GLES, false, false);
        }
        GameDiagnostics.rendererSelected(policy.vulkan);
        Log.i("CuRenderer", policy.vulkan ? "Vulkan / direct" : "OpenGL ES / direct");
        return policy.arguments(original);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        PartnerBrowserActivity.migrateGameOrigin(this);
        SharedPreferences prefs = getSharedPreferences(getPackageName() + ".v2.playerprefs", MODE_PRIVATE);
        String origin = PartnerBrowserActivity.gameOrigin(this);
        if (origin != null || PartnerBrowserActivity.hasEditableGameOrigin(this)) {
            SharedPreferences.Editor edit = prefs.edit();
            if (origin == null || !origin.equals(prefs.getString("cu_browser_login_origin", ""))) {
                edit.remove("cu_auth_token").remove("cu_auth_userid").remove("cu_auth_username")
                        .remove("cu_browser_login_origin");
            }
            edit.putString("cu_accounts_url", origin).putString("cu_relay_http_url", origin).commit();
        }
        GamePresence.initialize(this);
        GameDiagnostics.initialize(this);
        try {
            RoomMusic.initialize(this);
            GameDiagnostics.openNativeJournal();
        } catch (UnsatisfiedLinkError error) {
            Log.w("CuRoomMusic", "无法初始化联机音频", error);
        }
        installBundledLanguages(prefs);
        PartnerBrowserActivity.installRelay(this, prefs);
        registerActivityLifecycleCallbacks(this);
    }

    private void installBundledLanguages(SharedPreferences prefs) {
        try {
            String[] languages = getAssets().list("cu-language");
            if (languages == null || languages.length == 0) return;
            File data = getExternalFilesDir(null);
            if (data == null) throw new IOException("Unity persistent files directory is unavailable");
            File directory = new File(data, "Lang");
            if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
                throw new IOException("Could not create the Lang directory");
            }
            for (String name : languages) {
                if (!name.endsWith(".json")) continue;
                boolean wiki = name.equals(WIKI_LOCALE + ".json");
                installBundledLanguage(directory, name, wiki || name.equals("zh-CN.json") || name.equals("EN.json"));
                if (wiki && prefs.getString("locale", "").isEmpty()) {
                    prefs.edit().putString("locale", WIKI_LOCALE).commit();
                }
            }
        } catch (IOException error) {
            Log.w("CuWebLogin", "Bundled language installation failed", error);
        }
    }

    private void installBundledLanguage(File directory, String name, boolean refresh) throws IOException {
        File target = new File(directory, name);
        String asset = "cu-language/" + name;
        if (target.isFile() && (!refresh || matchesBundledLanguage(target, asset))) return;
        File temporary = File.createTempFile("cu-language-", ".tmp", directory);
        try (InputStream language = getAssets().open(asset)) {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[8192];
                for (int count; (count = language.read(buffer)) != -1;) {
                    output.write(buffer, 0, count);
                }
            }
            if ((refresh || !target.exists()) && !temporary.renameTo(target)) {
                throw new IOException("Could not install the bundled language");
            }
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }

    private boolean matchesBundledLanguage(File target, String asset) throws IOException {
        byte[] expected = new byte[8192];
        byte[] actual = new byte[expected.length];
        try (InputStream language = getAssets().open(asset);
                DataInputStream installed = new DataInputStream(new FileInputStream(target))) {
            for (int count; (count = language.read(expected)) != -1;) {
                installed.readFully(actual, 0, count);
                for (int offset = 0; offset < count; offset++) {
                    if (expected[offset] != actual[offset]) return false;
                }
            }
            return installed.read() == -1;
        } catch (EOFException truncated) {
            return false;
        }
    }
    private static boolean isGame(Activity activity) {
        String name = activity.getClass().getName();
        return UNITY_ACTIVITY.equals(name) || "com.unity3d.player.UnityPlayerActivity".equals(name);
    }

    @Override
    public void onActivityResumed(Activity activity) {
        if (!isGame(activity)) return;
        GamePresence.setForeground(true);
        GameDiagnostics.setGameForeground(true);
        boolean editable = PartnerBrowserActivity.hasEditableGameOrigin(this);
        if (editable) profile.start(this);
        if (offeredSetup) return;
        offeredSetup = true;
        GameConnections.onLaunch(activity);
        Intent settings = new Intent(activity, PartnerBrowserActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .putExtra(PartnerBrowserActivity.EDIT_ORIGIN, true);
        AlertDialog notice = new AlertDialog.Builder(activity)
                .setTitle("版本公告")
                .setMessage(android.text.Html.fromHtml("本改版由 <b>朱翎</b> 制作。<br><br>获取后续版本请加入 QQ 群 <b>1137267117</b>。<br><br>登录后，主服会记录账号的登录时间、在线状态和游戏版本。"))
                .setPositiveButton("进入游戏", null)
                .setNegativeButton("网络检测", (window, choice) -> activity.startActivity(
                        new Intent(activity, PartnerBrowserActivity.class).setAction(PartnerBrowserActivity.OPEN_NETWORK_CHECK)))
                .setNeutralButton("复制群号", (window, choice) -> {
                    ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("QQ群", "1137267117"));
                        Toast.makeText(activity, "已复制 QQ 群号", Toast.LENGTH_SHORT).show();
                    }
                })
                .create();
        notice.setOnDismissListener(window -> {
            if (editable && PartnerBrowserActivity.gameOrigin(activity) == null && !activity.isFinishing())
                activity.startActivity(settings);
        });
        notice.show();
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    private final GameProfile profile = new GameProfile();

    @Override public void onActivityPaused(Activity activity) {
        if (isGame(activity)) {
            GamePresence.setForeground(false);
            GameDiagnostics.setGameForeground(false);
            profile.stop();
        }
    }
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
