package com.casualtiesport.selfhost;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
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
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.net.ssl.HttpsURLConnection;

public final class PartnerBrowserActivity extends Activity {
    static final String EDIT_ORIGIN = "cu_edit_game_origin";
    private static final String PARTNER_HOST = "192.238.143.158";
    private static final int PARTNER_PORT = 20807;
    private static final String PARTNER_HOME = "https://" + PARTNER_HOST + ":" + PARTNER_PORT + "/";
    private static final String ENTRY = PARTNER_HOME + "reception/partner/universal.html";
    private static final String WEBSITE_HOST = "universal-api-production-fde6f480.up.railway.app";
    private static final String SITE = "https://" + WEBSITE_HOST;
    private static final String RETURN_PATH = "/api/v1/auth/game/return";
    private static final String ASK_FOR_ORIGIN = "configure";
    private static final String SETTINGS = "cu-game-login-settings";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private TextView status;
    private String origin;
    private String verifier;
    private String requestId;
    private boolean closing;
    private boolean redeeming;
    private boolean clickedPartner;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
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
        LinearLayout toolbar = new LinearLayout(this);
        Button back = new Button(this);
        back.setText("返回游戏");
        back.setOnClickListener(view -> finish());
        toolbar.addView(back, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button home = new Button(this);
        home.setText("社区登录");
        home.setOnClickListener(view -> web.loadUrl(PARTNER_HOME + "reception/account/Login.html"));
        toolbar.addView(home, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button continueButton = new Button(this);
        continueButton.setText("进入 Universal API");
        continueButton.setOnClickListener(view -> web.loadUrl(ENTRY));
        toolbar.addView(continueButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2));
        if (editableOrigin) {
            Button server = new Button(this);
            server.setText("主服");
            server.setOnClickListener(view -> showGameOriginDialog());
            toolbar.addView(server, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        status = new TextView(this);
        status.setText("合作方网页登录");
        layout.addView(toolbar);
        layout.addView(status);
        web = new WebView(this);
        layout.addView(web, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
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
                status.setText(PARTNER_HOST.equals(Uri.parse(url).getHost()) ? "合作方网页登录" : "Universal API");
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (requestId == null || closing || !isTrustedPage(url)) return;
                if (ENTRY.equals(url) && !clickedPartner) {
                    clickedPartner = true;
                    view.evaluateJavascript("(function(){var b=document.getElementById('go');"
                            + "if(b){b.click();}})()", null);
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                status.setText("登录网站证书校验失败");
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) status.setText("登录页面加载失败，请返回后重试");
            }
        });
        if (origin == null) web.loadUrl(PARTNER_HOME);
        else {
            status.setText("正在建立游戏登录请求…");
            startGameLogin();
            ui.postDelayed(this::watchCommunityLogin, 900);
        }
    }

    private static String gameOriginSetting(Context context) {
        try (InputStream input = context.getAssets().open("cu-game-api.txt")) {
            return readText(input, 512).trim();
        } catch (IOException ignored) {
            return null;
        }
    }

    static boolean hasEditableGameOrigin(Context context) {
        return ASK_FOR_ORIGIN.equals(gameOriginSetting(context));
    }

    static String gameOrigin(Context context) {
        String configured = gameOriginSetting(context);
        if (ASK_FOR_ORIGIN.equals(configured)) {
            configured = context.getSharedPreferences(SETTINGS, MODE_PRIVATE).getString("game_origin", "");
        }
        return normalizedHttpsOrigin(configured);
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

    private void showGameOriginDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine();
        input.setHint("https://game.example.com");
        if (origin != null) input.setText(origin);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("游戏主服地址")
                .setMessage("填写 Windows 游戏主服的公网 HTTPS 地址。")
                .setView(input)
                .setNegativeButton("取消", (window, value) -> { if (web == null) finish(); })
                .setPositiveButton("设置并登录", null)
                .create();
        dialog.setOnCancelListener(window -> { if (web == null) finish(); });
        dialog.setOnShowListener(window -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String address = normalizedHttpsOrigin(input.getText().toString());
            if (address == null) {
                input.setError("请输入 HTTPS 域名或 IP，可附端口");
                return;
            }
            SharedPreferences.Editor prefs = getSharedPreferences(getPackageName() + ".v2.playerprefs", MODE_PRIVATE).edit();
            if (!address.equals(origin)) {
                prefs.remove("cu_auth_token").remove("cu_auth_userid").remove("cu_auth_username")
                        .remove("cu_browser_login_origin");
            }
            boolean saved = prefs.putString("cu_accounts_url", address).putString("cu_relay_http_url", address).commit()
                    && getSharedPreferences(SETTINGS, MODE_PRIVATE).edit().putString("game_origin", address).commit();
            if (!saved) {
                input.setError("保存失败，请重试");
                return;
            }
            dialog.dismiss();
            getIntent().removeExtra(EDIT_ORIGIN);
            recreate();
        }));
        dialog.show();
    }

    private void startGameLogin() {
        new Thread(() -> {
            try {
                byte[] random = new byte[32];
                new SecureRandom().nextBytes(random);
                String secret = encode(random);
                String challenge = encode(MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.US_ASCII)));
                JSONObject result = post(SITE + "/api/v1/auth/game/start", new JSONObject().put("challenge", challenge));
                String id = result.getString("requestId");
                if (!id.matches("[A-Za-z0-9_-]{43}")) throw new IOException("invalid game request");
                ui.post(() -> {
                    if (closing) return;
                    verifier = secret;
                    requestId = id;
                    web.loadUrl(SITE + "/api/v1/auth/game/browser/" + requestId);
                });
            } catch (Exception error) {
                ui.post(() -> { if (!closing) status.setText("游戏登录接口暂不可用，请返回后重试"); });
            }
        }, "CuWebLogin-start").start();
    }

    private void watchCommunityLogin() {
        if (closing || redeeming) return;
        String url = web.getUrl();
        if (requestId != null && url != null && isTrustedPage(url) && PARTNER_HOST.equals(Uri.parse(url).getHost())
                && !ENTRY.equals(url) && !clickedPartner) {
            web.evaluateJavascript("(function(){try{var a=JSON.parse(localStorage.getItem('auth_user')||'null');"
                    + "return Boolean(a&&a.uid)}catch(e){return false}})()", value -> {
                if (!closing && "true".equals(value) && url.equals(web.getUrl())) web.loadUrl(ENTRY);
            });
        }
        ui.postDelayed(this::watchCommunityLogin, 900);
    }

    private boolean isGameReturn(String url) {
        Uri parsed = Uri.parse(url);
        return requestId != null && isTrustedPage(url)
                && WEBSITE_HOST.equals(parsed.getHost()) && RETURN_PATH.equals(parsed.getPath());
    }

    private void redeem() {
        if (redeeming || closing) return;
        redeeming = true;
        status.setText("正在领取游戏会话…");
        final String id = requestId;
        final String secret = verifier;
        new Thread(() -> {
            try {
                JSONObject session = post(origin + "/api/browser-login/exchange",
                        new JSONObject().put("requestId", id).put("verifier", secret));
                JSONObject record = session.getJSONObject("record");
                String account = record.getString("id");
                String username = record.getString("username");
                String token = session.getString("token");
                if (!account.matches("[a-z0-9]{15}") || !username.matches("[A-Za-z0-9_]{3,20}")
                        || !token.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"))
                    throw new IOException("invalid game session");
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
                        status.setText("无法保存游戏会话，请重新登录");
                        return;
                    }
                    Intent restart = new Intent().setClassName(this,
                            "com.casualtiesport.render.CuRestartActivity");
                    restart.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    restart.putExtra("cu_main_pid", android.os.Process.myPid());
                    startActivity(restart);
                    finish();
                });
            } catch (Exception error) {
                ui.post(() -> { if (!closing) status.setText("游戏主服未签发会话，请返回后重新登录"); });
            }
        }, "CuWebLogin-exchange").start();
    }

    private static JSONObject post(String url, JSONObject input) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setDoOutput(true);
        try {
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write(input.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (connection.getResponseCode() != 200) throw new IOException("game login request failed");
            try (InputStream response = connection.getInputStream()) {
                return new JSONObject(readText(response, 32768));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String readText(InputStream input, int maxBytes) throws IOException {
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
            return (PARTNER_HOST.equals(host) && port == PARTNER_PORT)
                    || (WEBSITE_HOST.equalsIgnoreCase(host) && (port == -1 || port == 443));
        } catch (URISyntaxException | NullPointerException error) {
            return false;
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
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
