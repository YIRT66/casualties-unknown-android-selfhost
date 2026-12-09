package com.casualtiesport.selfhost;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

public final class BrowserLoginApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private static final String UNITY_ACTIVITY = "com.casualtiesport.render.CuUnityActivity";
    private static final String WIKI_LOCALE = "WikiChinese";
    private boolean offeredSetup;

    @Override
    public void onCreate() {
        super.onCreate();
        SharedPreferences prefs = getSharedPreferences(getPackageName() + ".v2.playerprefs", MODE_PRIVATE);
        installBundledLanguages(prefs);
        String origin = PartnerBrowserActivity.gameOrigin(this);
        boolean editableOrigin = PartnerBrowserActivity.hasEditableGameOrigin(this);
        if (origin != null || editableOrigin) {
            SharedPreferences.Editor edit = prefs.edit();
            if (origin == null || !origin.equals(prefs.getString("cu_browser_login_origin", ""))) {
                edit.remove("cu_auth_token").remove("cu_auth_userid").remove("cu_auth_username");
            }
            if (!editableOrigin) PartnerBrowserActivity.applyBundledRelay(this, edit);
            edit.putString("cu_accounts_url", origin).putString("cu_relay_http_url", origin).commit();
        }
        if (Build.VERSION.SDK_INT >= 24 && (origin != null || editableOrigin)) {
            registerActivityLifecycleCallbacks(this);
        }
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

    @Override
    public void onActivityResumed(Activity activity) {
        if (!UNITY_ACTIVITY.equals(activity.getClass().getName())) return;
        if (offeredSetup) return;
        offeredSetup = true;
        boolean editableOrigin = PartnerBrowserActivity.hasEditableGameOrigin(activity);
        Intent login = new Intent(activity, PartnerBrowserActivity.class).setAction(Intent.ACTION_VIEW);
        Intent settings = new Intent(login).putExtra(PartnerBrowserActivity.EDIT_ORIGIN, true);
        if (Build.VERSION.SDK_INT >= 25) {
            ShortcutManager manager = getSystemService(ShortcutManager.class);
            if (manager != null) {
                ShortcutInfo shortcut = new ShortcutInfo.Builder(this, "cu-game-server")
                        .setShortLabel("主服设置")
                        .setLongLabel("设置游戏主服地址")
                        .setIntent(settings)
                        .build();
                try {
                    manager.removeDynamicShortcuts(Collections.singletonList("cu-player-name"));
                    manager.disableShortcuts(Collections.singletonList("cu-player-name"));
                    if (editableOrigin) {
                        manager.addDynamicShortcuts(Collections.singletonList(shortcut));
                    } else {
                        manager.removeDynamicShortcuts(Collections.singletonList("cu-game-server"));
                        manager.disableShortcuts(Collections.singletonList("cu-game-server"));
                    }
                } catch (IllegalArgumentException | IllegalStateException error) {
                    android.util.Log.w("CuWebLogin", "此启动器暂时无法添加主服设置快捷方式", error);
                }
            }
        }
        if (editableOrigin && PartnerBrowserActivity.gameOrigin(activity) == null) {
            activity.startActivity(settings);
        } else if (PartnerBrowserActivity.shouldShowServerCredits(activity, editableOrigin)) {
            activity.startActivity(login);
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
