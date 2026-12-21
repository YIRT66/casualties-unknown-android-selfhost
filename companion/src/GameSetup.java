package com.yirt66.cu.account;

import android.content.*;
import android.content.pm.*;
import android.content.res.AssetManager;
import android.widget.*;
import java.nio.charset.StandardCharsets;

/** Existing releases expose only the settings action. Never write another package's preferences. */
final class GameSetup {
  static final String GAME = "com.Orsoniks.CasualtiesUnknown.dualrender";
  static final String SETTINGS = "com.casualtiesport.selfhost.PartnerBrowserActivity";
  final MainActivity a;
  String origin = "https://game.tyxowo.top", relay = "103.39.66.4:36028";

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
    a.hint(bundled ? "已读取已安装游戏内置的默认配置。" : "下方为第 28 版默认配置。");
    LinearLayout c = a.card();
    a.line(c, "账号服务  ·  HTTPS", 13, a.MUTED);
    a.copyable(c, origin);
    LinearLayout r = a.card();
    a.line(r, "联机中继  ·  UDP", 13, a.MUTED);
    a.copyable(r, relay);
    a.hint("打开游戏设置后，请核对两项地址再保存。第 28 版的 UDP 地址留空可恢复默认值。");
    if (!version.isEmpty()) a.primary("复制主服地址并打开设置", this::configure);
    a.link("下载最新联机版", () -> a.external(Api.HOST + "/downloads/android"));
    if (launch && !version.isEmpty()) configure();
  }

  void configure() {
    try {
      a.getSystemService(ClipboardManager.class)
          .setPrimaryClip(ClipData.newPlainText("主服 HTTPS", origin));
      Intent intent =
          new Intent(Intent.ACTION_VIEW)
              .setClassName(GAME, SETTINGS)
              .putExtra("cu_edit_game_origin", true);
      a.toast("已复制 HTTPS 地址，请在游戏中核对并保存");
      a.startActivity(intent);
    } catch (ActivityNotFoundException | SecurityException e) {
      a.toast("请长按游戏图标，选择「主服设置」");
    }
  }
}
