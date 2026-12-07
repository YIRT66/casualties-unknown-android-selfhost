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
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

public final class BrowserLoginApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private static final String UNITY_ACTIVITY = "com.casualtiesport.render.CuUnityActivity";
    private boolean offeredSetup;

    @Override
    public void onCreate() {
        super.onCreate();
        installBundledLanguage();
        String origin = PartnerBrowserActivity.gameOrigin(this);
        if (origin != null || PartnerBrowserActivity.hasEditableGameOrigin(this)) {
            SharedPreferences prefs = getSharedPreferences(getPackageName() + ".v2.playerprefs", MODE_PRIVATE);
            SharedPreferences.Editor edit = prefs.edit();
            if (origin == null || !origin.equals(prefs.getString("cu_browser_login_origin", ""))) {
                edit.remove("cu_auth_token").remove("cu_auth_userid").remove("cu_auth_username");
            }
            edit.putString("cu_accounts_url", origin).putString("cu_relay_http_url", origin).commit();
        }
        if (Build.VERSION.SDK_INT >= 24 && PartnerBrowserActivity.hasEditableGameOrigin(this)) {
            registerActivityLifecycleCallbacks(this);
        }
    }

    private void installBundledLanguage() {
        File temporary = null;
        try (InputStream language = getAssets().open("cu-language/WikiChinese.json")) {
            File data = getExternalFilesDir(null);
            if (data == null) throw new IOException("Unity persistent files directory is unavailable");
            File directory = new File(data, "Lang");
            if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
                throw new IOException("Could not create the Lang directory");
            }
            File target = new File(directory, "WikiChinese.json");
            if (target.isFile()) return;
            temporary = File.createTempFile("WikiChinese-", ".tmp", directory);
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[8192];
                for (int count; (count = language.read(buffer)) != -1;) {
                    output.write(buffer, 0, count);
                }
            }
            if (!target.exists() && !temporary.renameTo(target)) {
                throw new IOException("Could not install the bundled language");
            }
        } catch (FileNotFoundException ignored) {
            // The language asset is optional.
        } catch (IOException error) {
            Log.w("CuWebLogin", "Bundled language installation failed", error);
        } finally {
            if (temporary != null && temporary.exists()) temporary.delete();
        }
    }

    @Override
    public void onActivityResumed(Activity activity) {
        if (!UNITY_ACTIVITY.equals(activity.getClass().getName())) return;
        if (offeredSetup) return;
        offeredSetup = true;
        Intent settings = new Intent(activity, PartnerBrowserActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .putExtra(PartnerBrowserActivity.EDIT_ORIGIN, true);
        if (Build.VERSION.SDK_INT >= 25) {
            ShortcutManager manager = getSystemService(ShortcutManager.class);
            if (manager != null) {
                ShortcutInfo shortcut = new ShortcutInfo.Builder(this, "cu-game-server")
                        .setShortLabel("主服设置")
                        .setLongLabel("设置游戏主服地址")
                        .setIntent(settings)
                        .build();
                try {
                    manager.addDynamicShortcuts(Collections.singletonList(shortcut));
                } catch (IllegalArgumentException | IllegalStateException error) {
                    android.util.Log.w("CuWebLogin", "此启动器暂时无法添加主服设置快捷方式", error);
                }
            }
        }
        if (PartnerBrowserActivity.gameOrigin(activity) == null) activity.startActivity(settings);
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
