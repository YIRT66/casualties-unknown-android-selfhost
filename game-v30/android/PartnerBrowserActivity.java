package com.casualtiesport.selfhost;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.text.InputType;
import android.webkit.SslErrorHandler;
import android.webkit.WebSettings;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.Toast;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;

public final class PartnerBrowserActivity extends Activity {
    static final String EDIT_ORIGIN = "cu_edit_game_origin";
    static final String OPEN_MIC_SETTINGS = "com.casualtiesport.selfhost.MIC_SETTINGS";
    static final String OPEN_DIAGNOSTICS = "com.casualtiesport.selfhost.DIAGNOSTICS";
    static final String OPEN_NETWORK_CHECK = "com.casualtiesport.selfhost.NETWORK_CHECK";
    private static final int EXPORT_DIAGNOSTICS = 420;
    private static final String WEBSITE_HOST = GameRoutePolicy.WEBSITE_HOST;
    private static final String SITE = GameRoutePolicy.WEBSITE;
    private static final String RETURN_PATH = "/api/v1/auth/game/return";
    private static final String ASK_FOR_ORIGIN = "configure";
    private static final String SETTINGS = "cu-game-login-settings";
    private static final String RELAY_HOST_KEY = "cu_relay_host";
    private static final String RELAY_PORT_KEY = "cu_relay_port";
    private static final String DEFAULT_RELAY_HOST = "103.39.66.4";
    private static final int DEFAULT_RELAY_PORT = 36028;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private TextView status;
    private android.widget.FrameLayout viewport;
    private LinearLayout recovery;
    private TextView recoveryText;
    private boolean showingError;
    private final Runnable pageTimeout = () -> {
        if (!this.closing && !this.redeeming && !this.starting && !showingError && web != null && recovery.getVisibility() == android.view.View.VISIBLE) {
            web.stopLoading();
            loginFailed("登录页面加载超时，请切换网络后重试");
        }
    };

    private void panel(String title, String detail, boolean error) {
        if (closing || recovery == null) return;
        showingError = error;
        recoveryText.setText(title + "\n\n" + detail);
        recovery.setVisibility(android.view.View.VISIBLE);
        recovery.findViewWithTag("retry").setVisibility(error ? android.view.View.VISIBLE : android.view.View.GONE);
        recovery.findViewWithTag("progress").setVisibility(error ? android.view.View.GONE : android.view.View.VISIBLE);
    }

    private JSONObject beginLogin(JSONObject body) throws Exception {
        for (int attempt=0; ; attempt++) {
            if (closing) throw new IOException("closed");
            try { return post(SITE + "/api/v1/auth/game/start", body, null, 8500); }
            catch (IOException e) {
                if (attempt >= 2 || e instanceof SSLException ||
                        (e instanceof HttpFailure && !GameRoutePolicy.transientStatus("", ((HttpFailure)e).status))) throw e;
                final int n=attempt+1;
                ui.post(() -> { if (!closing && starting) panel("连接暂时中断", "正在重试账号服务  " + n + " / 2", false); });
                Thread.sleep(850L * n);
            }
        }
    }

    private String accountError(Exception e) {
        if (e instanceof HttpFailure) {
            int c=((HttpFailure)e).status;
            if (c==429) return "请求过于频繁，请等候一分钟再试（HTTP 429）";
            if (c==403 || c==401) return "账号服务拒绝了请求，请核对账号状态（HTTP " + c + "）";
            return "账号服务返回 HTTP " + c + "，请稍后再试";
        }
        if (e instanceof SSLException) return "网站证书校验失败，请检查系统时间";
        if (e instanceof UnknownHostException) return "无法解析 furuwu.xyz，请检查网络和 DNS";
        if (e instanceof SocketTimeoutException) return "账号服务连接超时，请切换网络";
        if (e instanceof JSONException || "invalid game request".equals(e.getMessage())) return "登录响应格式异常，请确认网络没有跳转到认证页";
        return "无法连接账号服务，请检查网络或切换线路";
    }
    private Button continueButton;
    private volatile String origin;
    private boolean switchingRoute;
    private String verifier;
    private String requestId;
    private volatile boolean closing;
    private boolean starting;
    private boolean redeeming;
    private boolean retryExchange;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (OPEN_NETWORK_CHECK.equals(getIntent().getAction())) {
            showNetworkCheck();
            return;
        }
        if (OPEN_DIAGNOSTICS.equals(getIntent().getAction())) {
            showDiagnostics();
            return;
        }
        if (OPEN_MIC_SETTINGS.equals(getIntent().getAction())) {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
            finish();
            return;
        }
        if (android.os.Build.VERSION.SDK_INT < 24) {
            finish();
            return;
        }
        origin = gameOrigin(this);
        boolean editableOrigin = hasEditableGameOrigin(this);
        if (editableOrigin && (origin == null || getIntent().getBooleanExtra(EDIT_ORIGIN, false))) {
            showGameOriginDialog();
            return;
        }
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            layout.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        LinearLayout toolbar = new LinearLayout(this);
        Button back = new Button(this);
        back.setText("返回游戏");
        back.setOnClickListener(view -> closeLogin());
        toolbar.addView(back, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        continueButton = new Button(this);
        continueButton.setText("重新登录");
        continueButton.setOnClickListener(view -> {
            if (starting || redeeming) return;
            if (retryExchange) redeem();
            else startGameLogin();
        });
        toolbar.addView(continueButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2));
        if (editableOrigin) {
            Button server = new Button(this);
            server.setText("主服");
            server.setOnClickListener(view -> showGameOriginDialog());
            toolbar.addView(server, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        status = new TextView(this);
        status.setText("游戏账号登录");
        web = new WebView(this);
        viewport = new android.widget.FrameLayout(this);
        viewport.addView(web);
        recovery = new LinearLayout(this);
        recovery.setGravity(android.view.Gravity.CENTER);
        recovery.setOrientation(LinearLayout.VERTICAL);
        recovery.setPadding(48,32,48,32);
        recovery.setBackgroundColor(0xfff7f7f8);
        recovery.setClickable(true);
        android.widget.ProgressBar progress = new android.widget.ProgressBar(this);
        progress.setTag("progress");
        recovery.addView(progress);
        recoveryText = new TextView(this);
        recoveryText.setGravity(android.view.Gravity.CENTER);
        recoveryText.setTextSize(17);
        recoveryText.setTextColor(0xff202124);
        recoveryText.setPadding(0,32,0,32);
        recovery.addView(recoveryText);
        Button retry = new Button(this);
        retry.setTag("retry");
        retry.setText("重新连接");
        retry.setOnClickListener(v -> continueButton.performClick());
        recovery.addView(retry);
        viewport.addView(recovery);
        layout.addView(viewport, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        int padding = Math.round(8 * getResources().getDisplayMetrics().density);
        status.setPadding(padding, padding / 2, padding, 0);
        toolbar.setPadding(padding / 2, 0, padding / 2, padding / 2);
        layout.addView(status);
        layout.addView(toolbar);
        setContentView(layout);

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (request.isForMainFrame() && isGameReturn(url)) {
                    redeem();
                    return true;
                }
                return !isTrustedPage(url);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (isTrustedPage(request.getUrl().toString())) return null;
                return new WebResourceResponse("text/plain", "UTF-8",
                        new java.io.ByteArrayInputStream(new byte[0]));
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                if (closing) return;
                if (!isTrustedPage(url)) {
                    view.stopLoading();
                    status.setText("已拦截未知登录地址");
                    return;
                }
                if (isGameReturn(url)) {
                    view.stopLoading();
                    redeem();
                    return;
                }
                if (!starting && !redeeming && !retryExchange) {
                    status.setText("游戏账号登录");
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (closing || starting || showingError || redeeming || !isTrustedPage(url)) return;
                ui.removeCallbacks(pageTimeout);
                recovery.setVisibility(android.view.View.GONE);
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                loginFailed("登录网站证书校验失败，请检查系统时间");
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!closing && !starting && !showingError && !redeeming && request.isForMainFrame()) {
                    loginFailed("登录页面加载失败");
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (!closing && !starting && !showingError && !redeeming && request.isForMainFrame()) {
                    loginFailed("登录页面返回 HTTP " + response.getStatusCode());
                }
            }
        });
        startGameLogin();
    }

    private static String gameOriginSetting(Context context) {
        try (InputStream input = context.getAssets().open("cu-game-api.txt")) {
            return readText(input, 512).trim();
        } catch (IOException ignored) {
            return null;
        }
    }

    private void showNetworkCheck() {
        String server = gameOrigin(this);
        if (server == null) {
            Toast.makeText(this, "请先设置有效的 HTTPS 主服地址", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        try (InputStream input = getAssets().open("network-check.html")) {
            String page = readText(input, 131072).replace("<html lang=\"zh-CN\">", "<html lang=\"zh-CN\" data-app>");
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            if (Build.VERSION.SDK_INT >= 30) {
                getWindow().setDecorFitsSystemWindows(false);
                layout.setOnApplyWindowInsetsListener((view, insets) -> {
                    android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                            | WindowInsets.Type.displayCutout());
                    view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                    return WindowInsets.CONSUMED;
                });
            }
            web = new WebView(this);
            WebSettings settings = web.getSettings();
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            settings.setJavaScriptEnabled(true);
            Uri target = Uri.parse(server);
            web.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    if (request.isForMainFrame()) handleNetworkAction(server, request.getUrl().toString());
                    return true;
                }
                @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                    handleNetworkAction(server, url);
                    return true;
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    Uri url = request.getUrl();
                    String path = url.getEncodedPath();
                    if (!request.isForMainFrame() && "data".equals(url.getScheme())
                            && url.toString().startsWith("data:font/woff2;base64,")) return null;
                    if (!request.isForMainFrame() && "GET".equals(request.getMethod())
                            && "https".equals(url.getScheme()) && target.getHost().equalsIgnoreCase(url.getHost())
                            && url.getUserInfo() == null && effectivePort(target) == effectivePort(url)
                            && ("/api/status".equals(path) || "/api/lobbies".equals(path))) return null;
                    return new WebResourceResponse("text/plain", "UTF-8", new java.io.ByteArrayInputStream(new byte[0]));
                }
            });
            viewport = new android.widget.FrameLayout(this);
        viewport.addView(web);
        recovery = new LinearLayout(this);
        recovery.setGravity(android.view.Gravity.CENTER);
        recovery.setOrientation(LinearLayout.VERTICAL);
        recovery.setPadding(48,32,48,32);
        recovery.setBackgroundColor(0xfff7f7f8);
        recovery.setClickable(true);
        android.widget.ProgressBar progress = new android.widget.ProgressBar(this);
        progress.setTag("progress");
        recovery.addView(progress);
        recoveryText = new TextView(this);
        recoveryText.setGravity(android.view.Gravity.CENTER);
        recoveryText.setTextSize(17);
        recoveryText.setTextColor(0xff202124);
        recoveryText.setPadding(0,32,0,32);
        recovery.addView(recoveryText);
        Button retry = new Button(this);
        retry.setTag("retry");
        retry.setText("重新连接");
        retry.setOnClickListener(v -> continueButton.performClick());
        recovery.addView(retry);
        viewport.addView(recovery);
        layout.addView(viewport, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
            setContentView(layout);
            // 检测页随安装包提供，网络不可达时也能看到检测结果。请求不携带登录凭据。
            web.loadDataWithBaseURL(server + "/network-check", page, "text/html", "UTF-8", null);
        } catch (IOException | RuntimeException error) {
            new AlertDialog.Builder(this).setTitle("无法打开内置检测页")
                    .setMessage("请用系统浏览器访问 " + server + "/api/status")
                    .setPositiveButton("返回", null).setOnDismissListener(dialog -> finish()).show();
        }
    }

    private void handleNetworkAction(String server, String url) {
        if ("cu-network:back".equals(url)) { finish(); return; }
        if (!"cu-network:switch".equals(url) || switchingRoute || GameRoutePolicy.other(server) == null) return;
        boolean backup = GameRoutePolicy.WEBSITE.equals(server);
        new AlertDialog.Builder(this)
                .setTitle(backup ? "切换到备用直连" : "切回主线路")
                .setMessage("会先验证新线路，检测通过后重启游戏。请先保存进度。账号、房间和 UDP 中继保持不变。")
                .setNegativeButton("取消", null)
                .setPositiveButton("检测并切换", (dialog, which) -> {
                    switchingRoute = true;
                    Toast.makeText(this, "正在检测另一条线路…", Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        String target = GameRoutePolicy.replacement(server, false, GameConnections::probe);
                        ui.post(() -> {
                            if (closing || isFinishing() || isDestroyed()) return;
                            switchingRoute = false;
                            if (GameConnections.select(this, server, target)) restartGame();
                            else Toast.makeText(this, "另一条线路未通过检测，已保留当前设置", Toast.LENGTH_LONG).show();
                        });
                    }, "CuRoute-manual").start();
                }).show();
    }

    private static int effectivePort(Uri uri) {
        return uri.getPort() < 0 ? 443 : uri.getPort();
    }

    private void showDiagnostics() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        TextView description = new TextView(this);
        description.setText("游戏默认自动保存和提交诊断。发生闪退时，重新打开游戏并连接主服即可补传。手机保留最近 7 天、最多 5000 条，可在下面查看或导出。");
        layout.addView(description);
        Button network = new Button(this);
        network.setText("网络检测");
        network.setOnClickListener(view -> startActivity(
                new Intent(this, PartnerBrowserActivity.class).setAction(OPEN_NETWORK_CHECK)));
        layout.addView(network);
        android.widget.RadioGroup choices = new android.widget.RadioGroup(this);
        String[] labels = { "关闭", "仅保存到手机", "保存到手机并自动上传" };
        for (int i = 0; i < labels.length; i++) {
            android.widget.RadioButton choice = new android.widget.RadioButton(this);
            choice.setId(i + 1);
            choice.setText(labels[i]);
            choices.addView(choice);
        }
        choices.check(GameDiagnostics.mode() + 1);
        layout.addView(choices);
        Button preview = new Button(this);
        preview.setText("查看本地日志");
        preview.setOnClickListener(view -> GameDiagnostics.preview(lines -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            TextView text = new TextView(this);
            text.setPadding(padding, padding, padding, padding);
            text.setTextIsSelectable(true);
            text.setText(lines);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(text);
            new AlertDialog.Builder(this).setTitle("最近的运行记录").setView(scroll)
                    .setPositiveButton("关闭", null).show();
        })));
        layout.addView(preview);
        Button export = new Button(this);
        export.setText("导出本地日志");
        export.setOnClickListener(view -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/x-ndjson")
                .putExtra(Intent.EXTRA_TITLE, "游戏运行日志.jsonl"), EXPORT_DIAGNOSTICS));
        layout.addView(export);
        Button save = new Button(this);
        save.setText("保存并返回游戏");
        save.setOnClickListener(view -> {
            GameDiagnostics.setMode(choices.getCheckedRadioButtonId() - 1);
            finish();
        });
        layout.addView(save);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);
        setContentView(scroll);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != EXPORT_DIAGNOSTICS || resultCode != RESULT_OK || data == null || data.getData() == null)
            return;
        GameDiagnostics.export(data.getData(), (ok, count) -> runOnUiThread(() ->
                Toast.makeText(this, ok ? "已导出 " + count + " 条运行记录" : "无法导出本地运行记录",
                        Toast.LENGTH_SHORT).show()));
    }

    static boolean hasEditableGameOrigin(Context context) {
        return gameOriginSetting(context) != null;
    }

    static void migrateGameOrigin(Context context) {
        SharedPreferences settings = context.getSharedPreferences(SETTINGS, MODE_PRIVATE);
        // 同为第 28 版，按目标站点做一次迁移。之后玩家主动选的直连仍可保存。
        String bundled = normalizedHttpsOrigin(gameOriginSetting(context));
        if (!GameRoutePolicy.WEBSITE.equals(bundled)
                || bundled.equals(settings.getString("migrated_game_site", ""))) return;
        String saved = normalizedHttpsOrigin(settings.getString("game_origin", null));
        boolean previous = saved != null && GameOriginMigration.isPreviousDefault(URI.create(saved));
        SharedPreferences prefs = context.getSharedPreferences(context.getPackageName()
                + ".v2.playerprefs", MODE_PRIVATE);
        SharedPreferences.Editor edit = prefs.edit().remove(GameRoutePolicy.KEY);
        if (saved == null || previous || bundled.equals(saved)) {
            // 新网站与直连已核对为同一主服。只迁移可信直连的会话，其他来源重新登录。
            if (GameRoutePolicy.DIRECT.equals(prefs.getString("cu_browser_login_origin", "")))
                edit.putString("cu_browser_login_origin", bundled);
        }
        if (!edit.commit()) return;
        SharedPreferences.Editor migration = settings.edit().putString("migrated_game_site", bundled);
        if (previous) migration.remove("game_origin");
        migration.commit();
    }

    static String gameOrigin(Context context) {
        String configured = gameOriginSetting(context);
        String fallback = ASK_FOR_ORIGIN.equals(configured) ? "" : configured;
        String selected = normalizedHttpsOrigin(context.getSharedPreferences(SETTINGS, MODE_PRIVATE)
                .getString("game_origin", fallback));
        return GameRoutePolicy.active(selected, context.getSharedPreferences(context.getPackageName()
                + ".v2.playerprefs", MODE_PRIVATE).getString(GameRoutePolicy.KEY, null));
    }

    static void installRelay(Context context, SharedPreferences prefs) {
        if (prefs.contains(RELAY_HOST_KEY) && prefs.contains(RELAY_PORT_KEY)) return;
        try (InputStream input = context.getAssets().open("cu-game-relay.txt")) {
            URI relay = relayAddress(readText(input, 512).trim());
            if (relay != null) prefs.edit().putString(RELAY_HOST_KEY, relay.getHost())
                    .putInt(RELAY_PORT_KEY, relay.getPort()).commit();
        } catch (IOException ignored) {
            // 旧包没有独立的中继配置文件。
        }
    }

    static boolean validName(String name) {
        return !name.trim().isEmpty() && name.codePointCount(0, name.length()) <= 32
                && !name.matches("(?s).*[<>\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}].*");
    }

    static String normalizedHttpsOrigin(String value) {
        if (value == null || value.length() > 255) return null;
        try {
            URI candidate = new URI(value.trim());
            int port = candidate.getPort();
            String path = candidate.getRawPath();
            if (!"https".equals(candidate.getScheme()) || candidate.getHost() == null ||
                    candidate.getUserInfo() != null || candidate.getRawQuery() != null ||
                    candidate.getRawFragment() != null || port == 0 || port > 65535 ||
                    (!path.isEmpty() && !"/".equals(path))) return null;
            return "https://" + candidate.getRawAuthority();
        } catch (URISyntaxException error) {
            return null;
        }
    }

    private static URI relayAddress(String value) {
        try {
            URI address = new URI("udp://" + value);
            if (address.getHost() == null || address.getPort() < 1 || address.getPort() > 65535 ||
                    address.getUserInfo() != null || !address.getRawPath().isEmpty() ||
                    address.getRawQuery() != null || address.getRawFragment() != null) return null;
            return address;
        } catch (URISyntaxException error) {
            return null;
        }
    }

    private void showGameOriginDialog() {
        SharedPreferences gamePrefs = getSharedPreferences(getPackageName() + ".v2.playerprefs", MODE_PRIVATE);
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine();
        String bundled = normalizedHttpsOrigin(gameOriginSetting(this));
        input.setHint(bundled == null ? "https://game.example.com" : bundled);
        if (origin != null) input.setText(origin);

        EditText relayInput = new EditText(this);
        relayInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        relayInput.setSingleLine();
        relayInput.setHint("联机 UDP 中继（主机:端口）");
        String relayHost = gamePrefs.getString(RELAY_HOST_KEY, DEFAULT_RELAY_HOST);
        if (relayHost.indexOf(':') >= 0 && !relayHost.startsWith("[")) relayHost = "[" + relayHost + "]";
        relayInput.setText(relayHost + ":" + gamePrefs.getInt(RELAY_PORT_KEY, DEFAULT_RELAY_PORT));
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        TextView originLabel = new TextView(this);
        originLabel.setText("账号服务 HTTPS 地址");
        fields.addView(originLabel);
        fields.addView(input);
        TextView relayLabel = new TextView(this);
        relayLabel.setText("联机中继 UDP 地址");
        fields.addView(relayLabel);
        fields.addView(relayInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("游戏主服设置")
                .setMessage("账号服务与 UDP 中继应指向同一套主服。UDP 地址留空会还原默认中继。")
                .setView(fields)
                .setNegativeButton("取消", (window, value) -> { if (web == null) closeLogin(); })
                .setNeutralButton("运行诊断", (window, value) -> {
                    startActivity(new Intent(this, PartnerBrowserActivity.class).setAction(OPEN_DIAGNOSTICS));
                    if (web == null) finish();
                })
                .setPositiveButton("设置并登录", null)
                .create();
        dialog.setOnCancelListener(window -> { if (web == null) closeLogin(); });
        dialog.setOnShowListener(window -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String address = normalizedHttpsOrigin(input.getText().toString());
            if (address == null) {
                input.setError("请输入 HTTPS 域名或 IP，可附端口");
                return;
            }
            String relayText = relayInput.getText().toString().trim();
            URI relay = relayText.isEmpty() ? null : relayAddress(relayText);
            if (!relayText.isEmpty() && relay == null) {
                relayInput.setError("请输入主机和 UDP 端口，例如 relay.example.com:36028");
                return;
            }
            SharedPreferences.Editor prefs = gamePrefs.edit();
            if (relay == null) {
                prefs.remove(RELAY_HOST_KEY).remove(RELAY_PORT_KEY);
            } else {
                String host = relay.getHost();
                if (host.startsWith("[")) host = host.substring(1, host.length() - 1);
                prefs.putString(RELAY_HOST_KEY, host).putInt(RELAY_PORT_KEY, relay.getPort());
            }
            if (!address.equals(origin)) {
                prefs.remove("cu_auth_token").remove("cu_auth_userid").remove("cu_auth_username")
                        .remove("cu_browser_login_origin");
            }
            boolean saved = prefs.remove(GameRoutePolicy.KEY).putString("cu_accounts_url", address)
                    .putString("cu_relay_http_url", address).commit()
                    && getSharedPreferences(SETTINGS, MODE_PRIVATE).edit().putString("game_origin", address).commit();
            if (!saved) {
                input.setError("保存失败，请重试");
                return;
            }
            GameDiagnostics.originUpdated();
            dialog.dismiss();
            getIntent().removeExtra(EDIT_ORIGIN);
            closing = true;
            recreate();
        }));
        dialog.show();
    }

    private void startGameLogin() {
        if (starting || redeeming || closing) return;
        starting = true;
        retryExchange = false;
        continueButton.setText("重新登录");
        requestId = null;
        verifier = null;
        ui.removeCallbacks(pageTimeout);
        web.stopLoading();
        panel("正在连接", "检查游戏主服和账号服务…", false);
        status.setText("正在检查主服连接…");
        final String serverOrigin = origin;
        new Thread(() -> {
            try {
                checkGameServer(serverOrigin);
            } catch (IOException | JSONException error) {
                if (!recoverRoute(serverOrigin, error)) {
                    ui.post(() -> loginFailed("主服检查失败：" + connectionMessage(error)));
                    return;
                }
            }
            try {
                ui.post(() -> { if (!closing && starting) status.setText("正在建立游戏登录请求…"); });
                byte[] random = new byte[32];
                new SecureRandom().nextBytes(random);
                String secret = encode(random);
                String challenge = encode(MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.US_ASCII)));
                JSONObject result = beginLogin(new JSONObject().put("challenge", challenge));
                String id = result.getString("requestId");
                if (!id.matches("[A-Za-z0-9_-]{43}")) throw new IOException("invalid game request");
                ui.post(() -> {
                    if (closing) return;
                    starting = false;
                    verifier = secret;
                    requestId = id;
                    panel("正在登录", "加载 furuwu.xyz 安全登录页…", false);
                    ui.postDelayed(pageTimeout, 22000);
                    web.loadUrl(SITE + "/api/v1/auth/game/browser/" + requestId);
                });
            } catch (Exception error) {
                ui.post(() -> {
                    if (closing) return;
                    starting = false;
                    loginFailed(accountError(error));
                });
            }
        }, "CuWebLogin-start").start();
    }

    private boolean isGameReturn(String url) {
        Uri parsed = Uri.parse(url);
        return origin != null && isTrustedPage(url)
                && WEBSITE_HOST.equals(parsed.getHost()) && RETURN_PATH.equals(parsed.getPath());
    }

    private void redeem() {
        if (redeeming || closing) return;
        if (requestId == null || verifier == null) {
            if (!starting) status.setText("游戏登录请求已失效，点「重新登录」重试");
            return;
        }
        redeeming = true;
        retryExchange = false;
        status.setText("正在领取游戏会话…");
        final String id = requestId;
        final String secret = verifier;
        new Thread(() -> {
            try {
                JSONObject session = claimSession(new JSONObject().put("requestId", id).put("verifier", secret)
                        .put("version", GamePresence.version()));
                JSONObject record = session.getJSONObject("record");
                String account = record.getString("id");
                String displayName = session.optString("displayName", "");
                String username = validName(displayName) ? displayName : record.getString("username");
                String token = session.getString("token");
                if (!account.matches("[a-z0-9]{15}") || !validName(username)
                        || !token.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"))
                    throw new JSONException("invalid game session");
                ui.post(() -> {
                    if (closing) return;
                    boolean saved = getSharedPreferences(getPackageName() + ".v2.playerprefs", MODE_PRIVATE).edit()
                            .putString("cu_auth_token", token)
                            .putString("cu_auth_userid", account)
                            .putString("cu_auth_username", username)
                            .putString("cu_browser_login_origin", origin)
                            .putString("cu_accounts_url", origin)
                            .putString("cu_relay_http_url", origin)
                            .commit();
                    if (!saved) {
                        loginFailed("无法保存游戏会话");
                        return;
                    }
                    restartGame();
                });
            } catch (HttpFailure error) {
                ui.post(() -> {
                    if (error.status == 409) loginFailed("账号还在联机房间中，请退出房间");
                    else if (error.status == 401) loginFailed("领取授权已失效或被主服拒绝");
                    else if (retryable(error)) exchangeUnavailable("主服暂时无法签发会话（HTTP " + error.status + "）");
                    else loginFailed("游戏主服返回 HTTP " + error.status);
                });
            } catch (JSONException error) {
                ui.post(() -> loginFailed("游戏主服返回的会话格式错误"));
            } catch (IOException error) {
                ui.post(() -> exchangeUnavailable(connectionMessage(error)));
            }
        }, "CuWebLogin-exchange").start();
    }

    private void restartGame() {
        Intent restart = new Intent().setClassName(this, "com.casualtiesport.render.CuRestartActivity");
        restart.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        restart.putExtra("cu_main_pid", android.os.Process.myPid());
        startActivity(restart);
        closeLogin();
    }

    private void loginFailed(String message) {
        if (closing) return;
        starting = false;
        ui.removeCallbacks(pageTimeout);
        panel("暂时无法登录", message, true);
        redeeming = false;
        retryExchange = false;
        requestId = null;
        verifier = null;
        continueButton.setText("重新登录");
        status.setText(message + "，点「重新登录」重试");
    }

    private void exchangeUnavailable(String message) {
        if (closing) return;
        redeeming = false;
        retryExchange = true;
        continueButton.setText("重试领取");
        status.setText(message + "，点「重试领取」继续");
    }

    private static String connectionMessage(Exception error) {
        if (error instanceof ServerClosed) return "主服暂未开放联机";
        if (error instanceof HttpFailure) return "主服返回 HTTP " + ((HttpFailure) error).status;
        if (error instanceof UnknownHostException) return "无法解析主服域名，请检查「主服」地址和网络";
        if (error instanceof SSLException) return "主服 HTTPS 校验失败，请检查主服地址和系统时间";
        if (error instanceof SocketTimeoutException) return "主服连接或响应超时";
        if (error instanceof JSONException) return "地址没有返回游戏主服状态，请检查「主服」设置";
        return "与主服的连接中断，请检查「主服」地址和网络";
    }

    private static void checkGameServer(String origin) throws IOException, JSONException {
        if (origin == null) throw new UnknownHostException();
        HttpsURLConnection connection = (HttpsURLConnection) new URL(origin + "/api/status").openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            int status = connection.getResponseCode();
            // 较早的兼容主服可能只有兑换端点。
            if ((status == 404 || status == 405) && GameRoutePolicy.other(origin) == null) return;
            if (status != 200) throw new HttpFailure(status);
            if (!GameRoutePolicy.validGateway(origin, connection.getHeaderField("X-Cu-Game-Origin")))
                throw new IOException("wrong game gateway");
            try (InputStream response = connection.getInputStream()) {
                JSONObject report = new JSONObject(readText(response, 8192));
                if (!report.optBoolean("online") || report.optBoolean("closed")) throw new ServerClosed();
                if (report.has("profileSync") && !report.optBoolean("profileSync")) throw new HttpFailure(403);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static final class ServerClosed extends IOException {}

    static final class HttpFailure extends IOException {
        final int status;

        HttpFailure(int status) {
            super("HTTP " + status);
            this.status = status;
        }
    }

    private static boolean retryable(IOException error) {
        if (error instanceof HttpFailure) {
            int status = ((HttpFailure) error).status;
            return status == 502 || status == 503 || status == 504 || status == 522 || status == 524;
        }
        return !(error instanceof UnknownHostException) && !(error instanceof SSLException);
    }

    private boolean recoverRoute(String current, Exception failure) {
        if (failure instanceof ServerClosed) return false;
        if (failure instanceof HttpFailure && !GameRoutePolicy.transientStatus(current, ((HttpFailure)failure).status)) return false;
        if (GameRoutePolicy.other(current) == null || closing) return false;
        ui.post(() -> { if (!closing) status.setText("当前线路连接失败，正在检测另一条线路…"); });
        String target = GameRoutePolicy.replacement(current, false, GameConnections::probe);
        if (closing || !GameConnections.select(this, current, target)) return false;
        origin = target;
        return true;
    }

    private JSONObject claimSession(JSONObject input) throws IOException, JSONException {
        final String current = origin;
        final String path = "/api/browser-login/exchange";
        try {
            return post(current + path, input, null, 20000);
        } catch (IOException error) {
            // 主服按 requestId 和 verifier 合并重复领取。切换时继续用同一次网页授权。
            if (recoverRoute(current, error)) return post(origin + path, input, null, 20000);
            if (!retryable(error)) throw error;
            android.os.SystemClock.sleep(750);
            return post(current + path, input, null, 20000);
        }
    }

    private static JSONObject post(String url, JSONObject input) throws IOException, JSONException {
        return post(url, input, null);
    }

    static JSONObject post(String url, JSONObject input, String token) throws IOException, JSONException {
        return post(url, input, token, 12000);
    }

    private static JSONObject post(String url, JSONObject input, String token, int readTimeout)
            throws IOException, JSONException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(readTimeout);
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setDoOutput(true);
        byte[] body = input.toString().getBytes(StandardCharsets.UTF_8);
        connection.setFixedLengthStreamingMode(body.length);
        try {
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            int responseStatus = connection.getResponseCode();
            if (responseStatus != 200) throw new HttpFailure(responseStatus);
            try (InputStream response = connection.getInputStream()) {
                return new JSONObject(readText(response, 32768));
            }
        } finally {
            connection.disconnect();
        }
    }

    static String readText(InputStream input, int maxBytes) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        for (int size; (size = input.read(buffer)) != -1;) {
            if (data.size() + size > maxBytes) throw new IOException("response too large");
            data.write(buffer, 0, size);
        }
        return data.toString("UTF-8");
    }

    private static String encode(byte[] value) {
        return Base64.encodeToString(value, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    static boolean isTrustedPage(String url) {
        try {
            URI target = new URI(url);
            if (!"https".equals(target.getScheme()) || target.getUserInfo() != null) return false;
            String host = target.getHost();
            int port = target.getPort();
            return WEBSITE_HOST.equalsIgnoreCase(host) && (port == -1 || port == 443);
        } catch (URISyntaxException | NullPointerException error) {
            return false;
        }
    }

    @Override
    public void onBackPressed() {
        if (!starting && !redeeming && web != null && web.canGoBack()) web.goBack();
        else closeLogin();
    }

    private void closeLogin() {
        closing = true;
        finish();
    }

    @Override
    protected void onDestroy() {
        closing = true;
        ui.removeCallbacksAndMessages(null);
        if (web != null) {
            android.view.ViewGroup holder = (android.view.ViewGroup) web.getParent();
            if (holder != null) holder.removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }
}

