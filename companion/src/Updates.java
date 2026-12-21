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
    if (awaitingPermission) {
      awaitingPermission = false;
      if (permitted()) install();
      else a.toast("未开启安装权限，可稍后从版本更新页安装。");
      return;
    }
    long elapsed = System.currentTimeMillis() - prefs.getLong("last", 0);
    if (prefs.getBoolean("auto", true) && (elapsed < 0 || elapsed >= 21600000L)) check(false);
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
    CheckBox auto = a.check("自动检查新版", prefs.getBoolean("auto", true));
    CheckBox download = a.check("非计费网络自动下载", prefs.getBoolean("download", true));
    download.setEnabled(auto.isChecked());
    auto.setOnCheckedChangeListener(
        (v, on) -> {
          prefs.edit().putBoolean("auto", on).apply();
          download.setEnabled(on);
        });
    download.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean("download", on).apply());
    a.hint("打开应用或返回前台时，每 6 小时检查一次 GitHub。安装前会校验包名、版本、文件摘要和签名。安装由你确认。");
    a.link("在 GitHub 查看发布记录", () -> a.external("https://github.com/" + REPO + "/releases"));
  }

  private void redraw() {
    if (showing()) page();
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
    status = "正在检查 GitHub…";
    redraw();
    io.execute(
        () -> {
          try {
            JSONObject found = latest();
            boolean available = found.getInt("code") > current.versionCode;
            if (!available) UpdateFile.apk(a).delete();
            prefs.edit().putLong("last", System.currentTimeMillis()).apply();
            boolean preload =
                available
                    && prefs.getBoolean("auto", true)
                    && prefs.getBoolean("download", true)
                    && !a.getSystemService(ConnectivityManager.class).isActiveNetworkMetered();
            if (preload) prepare(found);
            a.runOnUiThread(
                () -> {
                  if (a.isDestroyed()) return;
                  release = found;
                  busy = false;
                  status = !available ? "已是最新版本" : preload ? "安装包已就绪" : "有可用更新";
                  boolean visible = showing();
                  redraw();
                  if (!visible && available && a.hasWindowFocus() && !a.writing) {
                    a.confirm(
                        "发现新版本 " + found.optString("version"),
                        status + "，前往更新页查看？",
                        () -> a.go(this::page));
                  }
                });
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
                  if (!showing() || !a.hasWindowFocus()) return;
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
