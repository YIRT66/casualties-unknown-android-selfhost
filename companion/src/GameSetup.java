package com.yirt66.cu.furuwu;

import android.content.*;
import android.content.pm.*;
import android.content.res.AssetManager;
import android.widget.*;
import java.nio.charset.StandardCharsets;

/** 游戏和桌面共用系统启动入口，设置页只接收固定动作。 */
final class GameSetup {
  static final String GAME = "com.Orsoniks.CasualtiesUnknown.furuwu";
  static final String SETTINGS = "com.casualtiesport.selfhost.AccountEntry";
  final MainActivity a;
  String origin = "https://furuwu.xyz", relay = "103.39.66.4:36028";

  GameSetup(MainActivity activity) {
    a = activity;
  }

  String read(AssetManager assets, String name) throws Exception {
    return new String(Api.bytes(assets.open(name), 512), StandardCharsets.UTF_8).trim();
  }

  void open(boolean launch) {
    a.page("游戏主服");
    PackageManager pm = a.getPackageManager();
    String version = "";
    boolean bundled = false;
    try {
      PackageInfo info = pm.getPackageInfo(GAME, 0);
      version = info.versionName + "  ·  " + info.versionCode;
      AssetManager assets = pm.getResourcesForApplication(GAME).getAssets();
      String site = read(assets, "cu-game-api.txt"), endpoint = read(assets, "cu-game-relay.txt");
      android.net.Uri parsed = android.net.Uri.parse(site);
      int split = endpoint.lastIndexOf(':');
      if (site.matches("https://[a-zA-Z0-9.-]+(:[0-9]{1,5})?/?")
          && parsed.getHost() != null
          && endpoint.matches("[a-zA-Z0-9.-]+:[0-9]{1,5}")
          && Integer.parseInt(endpoint.substring(split + 1)) <= 65535
          && Integer.parseInt(endpoint.substring(split + 1)) > 0) {
        origin = site;
        relay = endpoint;
        bundled = true;
      }
    } catch (Exception ignored) {
    }
    a.section(version.isEmpty() ? "未找到联机版游戏" : "联机版 " + version);
    a.hint(bundled ? "已读取已安装游戏内置的默认配置。" : "下方为第 30 版默认配置。");
    LinearLayout c = a.card();
    a.line(c, "账号服务  ·  HTTPS", 13, a.MUTED);
    a.copyable(c, origin);
    LinearLayout r = a.card();
    a.line(r, "联机中继  ·  UDP", 13, a.MUTED);
    a.copyable(r, relay);
    a.hint("打开游戏设置后，请核对两项地址再保存。第 30 版的 UDP 地址留空可恢复默认值。");
    if (!version.isEmpty()) a.primary("打开主服设置", this::configure);
    a.link("下载最新联机版", () -> a.go(a::downloads));
    if (launch && !version.isEmpty()) configure();
  }

  void configure() { enter(true); }

  int gameVersion() {
    try { return a.getPackageManager().getPackageInfo(GAME, 0).versionCode; }
    catch (PackageManager.NameNotFoundException | SecurityException e) { return 0; }
  }

  boolean installed() { return gameVersion() >= 30; }

  String buttonText() {
    int version = gameVersion();
    return version >= 30 ? "启动游戏" : version > 0 ? "更新游戏 · v30" : "安装游戏 · v30";
  }

  void enter(boolean settings) {
    if (!installed()) {
      a.go(a::downloads);
      return;
    }
    try {
      Intent intent = settings
          ? new Intent("com.yirt66.cu.SETTINGS").setClassName(GAME, SETTINGS)
          : a.getPackageManager().getLaunchIntentForPackage(GAME);
      if (intent == null || intent.getComponent() == null ||
          !GAME.equals(intent.getComponent().getPackageName())) {
        a.show("未找到游戏入口", "请检查游戏是否已启用，或重新安装 v30 及以上版本。");
        return;
      }
      a.startActivity(intent);
    } catch (RuntimeException e) {
      a.show("无法打开游戏", "请从桌面打开游戏，并检查两个应用是否在同一用户空间。");
    }
  }
}
