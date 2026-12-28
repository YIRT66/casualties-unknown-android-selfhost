package com.yirt66.cu.furuwu;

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
  private static final String MIRROR = Api.HOST + "/downloads/account/";
  private static final ExecutorService io = Executors.newSingleThreadExecutor();
  private final MainActivity a;
  private final SharedPreferences prefs;
  private final PackageInfo current;
  private boolean busy, awaitingPermission;
  private String status = "";
  private JSONObject release;
  private android.app.Dialog gate;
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

private android.webkit.WebView sheet;
  private boolean loaded, failed, ready, allowInstall;
  private int received = -1, total;
  private String source = "官网";

  private void lock() {
    if (newer() && active && !a.isFinishing() && !a.isDestroyed()) present();
  }

  void destroy() {
    handler.removeCallbacks(poll);
    if (gate != null) gate.dismiss();
  }

  private void present() {
    if (showing()) { render(); return; }
    if (a.isFinishing() || a.isDestroyed()) return;
    try {
      final String html = new String(Api.bytes(a.getResources().openRawResource(R.raw.update_center), 96000), "UTF-8");
      final android.app.Dialog dialog = new android.app.Dialog(a, android.R.style.Theme_Material_NoActionBar);
      final android.webkit.WebView w = new android.webkit.WebView(a);
      gate = dialog;
      sheet = w;
      loaded = false;
      dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
      android.view.Window win = dialog.getWindow();
      win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
      win.setDimAmount(.42f);
      win.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      win.setStatusBarColor(0);
      win.setNavigationBarColor(a.PANEL);
      w.setBackgroundColor(0);
      w.setVerticalScrollBarEnabled(false);
      w.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
      android.webkit.WebSettings cfg = w.getSettings();
      cfg.setAllowFileAccess(false);
      cfg.setAllowContentAccess(false);
      cfg.setBlockNetworkLoads(true);
      cfg.setJavaScriptEnabled(true);
      cfg.setDomStorageEnabled(false);
      cfg.setSupportMultipleWindows(false);
      w.setWebViewClient(new android.webkit.WebViewClient() {
        @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView web, android.webkit.WebResourceRequest req) {
          if (web == sheet && req.isForMainFrame() && "cuupdate".equals(req.getUrl().getScheme())
              && "local".equals(req.getUrl().getHost())) {
            String op = req.getUrl().getPath();
            a.runOnUiThread(() -> { if (sheet == web) command(op); });
          }
          return true;
        }
        @Override public void onPageFinished(android.webkit.WebView web, String url) {
          if (sheet == web && !a.isDestroyed()) {
            loaded = true;
            render();
            web.evaluateJavascript("typeof render==='function'", value -> {
              if (!"true".equals(value) && sheet==web) fallback();
            });
          }
        }
      });
      dialog.setContentView(w);
      dialog.setCancelable(!newer());
      dialog.setCanceledOnTouchOutside(false);
      dialog.setOnDismissListener(d -> {
        if (gate == dialog) { gate = null; sheet = null; loaded = false; }
        if (w.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup)w.getParent()).removeView(w);
        w.destroy();
      });
      dialog.show();
      win.setLayout(-1,-1);
      if (Build.VERSION.SDK_INT >= 30) {
        win.setDecorFitsSystemWindows(false);
        w.setOnApplyWindowInsetsListener((v,insets) -> {
          android.graphics.Insets b=insets.getInsets(android.view.WindowInsets.Type.systemBars() |
              android.view.WindowInsets.Type.displayCutout());
          v.setPadding(b.left,b.top,b.right,b.bottom);
          return android.view.WindowInsets.CONSUMED;
        });
        w.requestApplyInsets();
      }
      w.loadDataWithBaseURL("https://update.invalid/",html,"text/html","UTF-8",null);
    } catch (Exception | LinkageError unavailable) { fallback(); }
  }

  private void fallback() {
    if (gate != null) gate.dismiss();
    sheet = null;
    loaded = false;
    if (a.isDestroyed() || a.isFinishing()) return;
    android.app.Dialog d = new android.app.Dialog(a);
    d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
    LinearLayout box=a.box(false);
    box.setBackground(a.shape(a.PANEL,24));
    int pad=a.dp(22);
    box.setPadding(pad,pad,pad,pad);
    a.line(box,"账号 App · "+version(),20,a.WHITE);
    a.line(box,"当前设备无法载入更新中心，请到官网下载并安装新版。",14,a.MUTED);
    a.add(box,a.button("官网下载",a.LILAC,()->a.external(Api.HOST+"/app/")),18);
    a.add(box,a.button(newer()?"退出应用":"返回",a.WHITE,()->{d.dismiss();if(newer())a.finishAndRemoveTask();}),8);
    d.setContentView(box);
    d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    d.setCancelable(!newer());
    gate=d;
    d.show();
  }

  private void command(String op) {
    if (op == null || !showing()) return;
    switch(op) {
      case "/close": if (!newer()) gate.dismiss(); break;
      case "/leave": if (newer()) a.finishAndRemoveTask(); break;
      case "/toggle":
        prefs.edit().putBoolean("download",!prefs.getBoolean("download",true)).apply();
        render(); break;
      case "/action":
        if (busy) break;
        if (allowInstall && !permitted()) {
          try {
            awaitingPermission=true;
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));
          } catch (RuntimeException ex) { awaitingPermission=false; a.toast("请在系统设置中允许此应用安装更新"); }
        } else if (newer()) install(); else check(true);
        break;
      case "/official": a.external(Api.HOST+"/app/"); break;
      case "/backup":
        a.external(newer()? RAW+release.optString("commit")+"/CU-Account-"+release.optString("version")+".apk"
            : "https://github.com/"+REPO+"/tree/account-v3-apk");
        break;
    }
  }

  private void render() {
    if (!showing()) return;
    gate.setCancelable(!newer());
    if (!loaded || sheet==null) return;
    long last=prefs.getLong("last",0);
    JSONObject s=Api.json("dark",!a.light,"reduce",!Motion.enabled(),"current",version(),
        "checked",last==0?"":android.text.format.DateFormat.format("MM-dd HH:mm",last).toString(),
        "version",newer()?release.optString("version"):version(),"notes",newer()?release.optString("notes"):"",
        "size",newer()?release.optInt("size"):0,"auto",prefs.getBoolean("download",true),
        "required",newer(),"error",failed,"ready",ready&&newer()&&!busy,"busy",busy,
        "permission",allowInstall&&newer()&&!permitted(),"got",received,"total",total,"origin",source,"status",status);
    sheet.evaluateJavascript("render("+s.toString().replace("\u2028","\\u2028").replace("\u2029","\\u2029")+")",null);
  }

  private void progress(int got, int size, String origin) {
    handler.post(()->{
      if (!busy || a.isDestroyed()) return;
      received=got; total=size; source=origin;
      if (got==size) { received=-1; status="正在校验安装包…"; }
      render();
    });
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
    if (showing()) render();
    if (awaitingPermission) {
      awaitingPermission = false;
      if (permitted()) { allowInstall=false; install(); }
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

  private boolean showing() { return gate != null && gate.isShowing(); }

  void page() {
    present();
    if (!busy && !newer() && (lastStarted == 0 || android.os.SystemClock.elapsedRealtime() - lastStarted > 30000))
      check(false);
  }

  private void redraw() {
    if (showing()) render(); else lock();
  }

  private byte[] read(String address, int max) throws Exception {
    HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
    try {
      connection.setUseCaches(false);
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(10000);
      connection.setReadTimeout(25000);
      connection.setRequestProperty("User-Agent", "CU-Account-Android/" + version());
      if (connection.getResponseCode() != 200 || connection.getContentLengthLong() > max)
        throw new IOException();
      if (!address.endsWith(".apk")) return Api.bytes(connection.getInputStream(), max);
      String origin=address.startsWith(MIRROR)?"官网":"GitHub 备用线路";
      progress(0,max,origin);
      try(InputStream in=connection.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream(max)) {
        byte[] buf=new byte[16384];
        long last=0;
        for(int n;(n=in.read(buf))!=-1;) {
          if(out.size()+n>max)throw new IOException("安装包过大");
          out.write(buf,0,n);
          long now=android.os.SystemClock.elapsedRealtime();
          if(now-last>=85 || out.size()==max){ progress(out.size(),max,origin); last=now; }
        }
        if(out.size()!=max)throw new IOException("下载中断");
        return out.toByteArray();
      }
    } finally {
      connection.disconnect();
    }
  }

  private JSONObject latest() throws Exception {
    try { return metadata(MIRROR + "update.json"); }
    catch (Exception unavailable) { return metadata(RAW + "account-v3-apk/update.json"); }
  }

  private JSONObject metadata(String url) throws Exception {
    JSONObject info = new JSONObject(new String(read(url, 16384), "UTF-8"));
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
    String name = "CU-Account-" + info.getString("version") + ".apk";
    try { download(MIRROR + name, file, info); }
    catch (Exception unavailable) { download(RAW + info.getString("commit") + "/" + name, file, info); }
  }

  private void download(String url, File file, JSONObject info) throws Exception {
    byte[] data = read(url, info.getInt("size"));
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
    failed=false; ready=false; received=-1; allowInstall=false;
    lastStarted = android.os.SystemClock.elapsedRealtime();
    status = "正在检查更新…";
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
                  if (!available && gate != null && sheet == null) gate.dismiss();
                  redraw();
                });
            if (preload) {
              prepare(found);
              a.runOnUiThread(
                  () -> {
                    if (!a.isDestroyed()) {
                      busy = false;
                      ready = true; status = "安装包已就绪";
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
          failed=true; ready=false; received=-1;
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
    failed=false; ready=false; received=-1; allowInstall=false;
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
                  ready = true; status = "安装包已就绪";
                  redraw();
                  if (!active || !newer()) return;
                  if (!permitted()) {
                    allowInstall=true;
                    render();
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
