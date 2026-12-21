package com.yirt66.cu.account;

import android.content.*;
import android.content.pm.*;
import android.net.*;
import android.os.Build;
import android.provider.Settings;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class Updates {
  static final String REPO = "YIRT66/casualties-unknown-android-selfhost";
  private static final String RAW = "https://raw.githubusercontent.com/" + REPO + "/";
  private static final ExecutorService io = Executors.newSingleThreadExecutor();
  private final MainActivity a;
  private final SharedPreferences prefs;
  private final PackageInfo current;
  private boolean busy, awaitingPermission;
  private String status = "";
  private JSONObject release;
  private int view = -1;
  private android.app.AlertDialog gate;
  private long lastStarted;
  private boolean active;
  private final android.os.Handler handler =
      new android.os.Handler(android.os.Looper.getMainLooper());
  private final Runnable poll =
      new Runnable() {
        public void run() {
          if (!active || a.isDestroyed()) return;
          if (!busy && !newer()) check(false);
          handler.postDelayed(this, 300000);
        }
      };

  void background() {
    active = false;
    handler.removeCallbacks(poll);
  }

  private void lock() {
    if (!newer() || !active || a.isFinishing() || a.isDestroyed()) return;
    if (gate == null) {
      gate =
          new android.app.AlertDialog.Builder(a)
              .setTitle("需要更新账号 App")
              .setCancelable(false)
              .setMessage("正在准备更新")
              .setPositiveButton("立即更新", null)
              .setNeutralButton("GitHub", null)
              .setNegativeButton("退出", (d, i) -> a.finishAndRemoveTask())
              .create();
      gate.setCanceledOnTouchOutside(false);
    }
    if (!gate.isShowing()) gate.show();
    gate.setMessage(
        "v"
            + version()
            + "  →  v"
            + release.optString("version")
            + "\n"
            + release.optString("notes")
            + "\n\n"
            + status
            + "。请安装新版后继续使用。");
    android.widget.Button installButton = gate.getButton(-1);
    installButton.setEnabled(!busy);
    installButton.setOnClickListener(v -> install());
    gate.getButton(-3)
        .setOnClickListener(
            v ->
                a.external(
                    "https://github.com/"
                        + REPO
                        + "/releases/tag/account-android-v"
                        + release.optString("version")));
  }

  Updates(MainActivity a) {
    this.a = a;
    prefs = a.getSharedPreferences("updates", 0);
    try {
      current =
          a.getPackageManager().getPackageInfo(a.getPackageName(), PackageManager.GET_SIGNATURES);
    } catch (PackageManager.NameNotFoundException e) {
      throw new IllegalStateException(e);
    }
  }

  String version() {
    return current.versionName;
  }

  void foreground() {
    active = true;
    handler.removeCallbacks(poll);
    handler.postDelayed(poll, 300000);
    if (release == null) {
      try {
        release = new JSONObject(prefs.getString("required", "{}"));
      } catch (Exception ignored) {
      }
    }
    lock();
    if (awaitingPermission) {
      awaitingPermission = false;
      if (permitted()) install();
      else a.toast("未开启安装权限，可稍后从版本更新页安装。");
      return;
    }
    if (!busy
        && (lastStarted == 0 || android.os.SystemClock.elapsedRealtime() - lastStarted > 30000))
      check(false);
  }

  private boolean newer() {
    return release != null && release.optInt("code") > current.versionCode;
  }

  private boolean showing() {
    return view == a.generation;
  }

  void page() {
    a.page("版本更新");
    view = a.generation;
    LinearLayout card = a.card();
    a.line(card, "未知伤亡账号", 15, a.LILAC);
    a.line(card, "v" + version(), 26, a.WHITE);
    long last = prefs.getLong("last", 0);
    a.line(
        card,
        last == 0
            ? "尚未检查"
            : "上次检查  " + android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", last),
        13,
        a.MUTED);
    if (!status.isEmpty()) a.line(card, status, 14, a.MINT);
    if (newer()) {
      a.section("新版本  " + release.optString("version"));
      a.hint(release.optString("notes"));
      if (!busy) a.primary("下载并安装", this::install);
    } else if (!busy) a.primary("检查更新", () -> check(true));
    if (busy) {
      ProgressBar p = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
      p.setIndeterminate(true);
      a.add(a.body, p, 12);
    }
    a.section("更新偏好");
    CheckBox download = a.check("非计费网络自动下载", prefs.getBoolean("download", true));
    download.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean("download", on).apply());
    a.hint("启动、返回前台及使用期间自动检查 GitHub。发现新版本后需更新才能继续使用。安装前校验包名、版本、摘要和签名。");
    a.link("在 GitHub 查看发布记录", () -> a.external("https://github.com/" + REPO + "/releases"));
  }

  private void redraw() {
    if (showing()) page();
    lock();
  }

  private byte[] read(String relative, int max) throws Exception {
    HttpURLConnection connection = (HttpURLConnection) new URL(RAW + relative).openConnection();
    try {
      connection.setUseCaches(false);
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(10000);
      connection.setReadTimeout(25000);
      connection.setRequestProperty("User-Agent", "CU-Account-Android/" + version());
      if (connection.getResponseCode() != 200 || connection.getContentLengthLong() > max)
        throw new IOException();
      return Api.bytes(connection.getInputStream(), max);
    } finally {
      connection.disconnect();
    }
  }

  private JSONObject latest() throws Exception {
    JSONObject info = new JSONObject(new String(read("account-apk/update.json", 16384), "UTF-8"));
    if (!a.getPackageName().equals(info.getString("package"))
        || !info.getString("commit").matches("[a-f0-9]{40}")
        || !info.getString("version").matches("[0-9]+[.][0-9]+[.][0-9]+")
        || !info.getString("sha256").matches("[a-f0-9]{64}")
        || info.getInt("code") <= 0
        || info.getInt("size") <= 0
        || info.getInt("size") > 33554432) throw new IOException();
    return info;
  }

  private static String digest(byte[] bytes) throws Exception {
    StringBuilder result = new StringBuilder();
    for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes))
      result.append(String.format(Locale.ROOT, "%02x", b & 255));
    return result.toString();
  }

  private void verify(File apk, JSONObject info) throws Exception {
    if (apk.length() != info.getInt("size")
        || !digest(Api.bytes(new FileInputStream(apk), info.getInt("size")))
            .equals(info.getString("sha256"))) throw new SecurityException();
    PackageInfo next =
        a.getPackageManager().getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
    if (next == null
        || !current.packageName.equals(next.packageName)
        || !info.getString("version").equals(next.versionName)
        || next.versionCode <= current.versionCode
        || next.versionCode != info.getInt("code")
        || current.signatures == null
        || current.signatures.length != 1
        || !Arrays.equals(current.signatures, next.signatures)
        || (Build.VERSION.SDK_INT >= 28 && next.getLongVersionCode() != info.getInt("code")))
      throw new SecurityException();
  }

  private void prepare(JSONObject info) throws Exception {
    File file = UpdateFile.apk(a);
    if (file.exists()) {
      try {
        verify(file, info);
        return;
      } catch (Exception bad) {
        file.delete();
      }
    }
    byte[] data =
        read(
            info.getString("commit") + "/CU-Account-" + info.getString("version") + ".apk",
            info.getInt("size"));
    File temp = new File(a.getCacheDir(), "cu-pending.apk");
    try {
      try (FileOutputStream out = new FileOutputStream(temp)) {
        out.write(data);
      }
      verify(temp, info);
      if (!temp.renameTo(file)) throw new IOException();
    } finally {
      temp.delete();
    }
  }

  private void check(boolean manual) {
    if (busy) return;
    busy = true;
    lastStarted = android.os.SystemClock.elapsedRealtime();
    status = "正在检查 GitHub…";
    redraw();
    io.execute(
        () -> {
          try {
            JSONObject found = latest();
            boolean available = found.getInt("code") > current.versionCode;
            if (!available) UpdateFile.apk(a).delete();
            prefs
                .edit()
                .putLong("last", System.currentTimeMillis())
                .putString("required", available ? found.toString() : "{}")
                .apply();
            boolean preload =
                available
                    && prefs.getBoolean("download", true)
                    && !a.getSystemService(ConnectivityManager.class).isActiveNetworkMetered();
            a.runOnUiThread(
                () -> {
                  if (a.isDestroyed()) return;
                  release = found;
                  busy = preload;
                  status = !available ? "已是最新版本" : preload ? "正在下载新版" : "有可用更新";
                  if (!available && gate != null) gate.dismiss();
                  redraw();
                });
            if (preload) {
              prepare(found);
              a.runOnUiThread(
                  () -> {
                    if (!a.isDestroyed()) {
                      busy = false;
                      status = "安装包已就绪";
                      redraw();
                    }
                  });
            }
          } catch (Exception e) {
            failed(e, manual);
          }
        });
  }

  private void failed(Exception e, boolean notify) {
    a.runOnUiThread(
        () -> {
          if (a.isDestroyed()) return;
          busy = false;
          status = e instanceof SecurityException ? "更新包校验失败，已停止安装" : "无法获取更新，请检查网络后重试";
          redraw();
          if (notify && !showing()) a.toast(status);
        });
  }

  private boolean permitted() {
    return Build.VERSION.SDK_INT < 26 || a.getPackageManager().canRequestPackageInstalls();
  }

  private void install() {
    if (busy || !newer()) return;
    busy = true;
    status = "正在准备并校验安装包…";
    redraw();
    JSONObject info = release;
    io.execute(
        () -> {
          try {
            prepare(info);
            a.runOnUiThread(
                () -> {
                  if (a.isDestroyed()) return;
                  busy = false;
                  status = "安装包已就绪";
                  redraw();
                  if (!active || !newer()) return;
                  if (!permitted()) {
                    a.confirm(
                        "允许应用更新",
                        "在系统设置中允许此应用安装更新，返回后继续。",
                        () -> {
                          try {
                            awaitingPermission = true;
                            a.startActivity(
                                new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + a.getPackageName())));
                          } catch (ActivityNotFoundException e) {
                            awaitingPermission = false;
                            a.toast("请在系统设置中允许安装应用");
                          }
                        });
                    return;
                  }
                  try {
                    a.startActivity(
                        new Intent(Intent.ACTION_VIEW)
                            .setDataAndType(UpdateFile.URI, UpdateFile.TYPE)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                  } catch (RuntimeException e) {
                    a.toast("系统无法打开安装程序，可从 GitHub 手动下载。");
                  }
                });
          } catch (Exception e) {
            failed(e, true);
          }
        });
  }
}
