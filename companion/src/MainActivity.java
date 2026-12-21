package com.yirt66.cu.account;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.Toast;
import java.net.URI;

public final class MainActivity extends Activity {
    static final String HOST = "universal-api-production-fde6f480.up.railway.app";
    static final String SITE = "https://" + HOST;
    private static final int PICK = 21;
    private WebView web;
    private ProgressBar progress;
    private Button retry;
    private ValueCallback<Uri[]> picker;
    private String retryUrl = SITE + "/";
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff13121b);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, wi) -> {
                android.graphics.Insets safe = wi.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(progress, -1, dp(3));
        retry = new Button(this);
        retry.setText(getString(R.string.offline) + " " + getString(R.string.retry));
        retry.setOnClickListener(v -> web.loadUrl(retryUrl));
        retry.setVisibility(View.GONE);
        root.addView(retry, -1, -2);
        web = new WebView(this);
        web.setBackgroundColor(0xff13121b);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        addTab(bar, R.string.home, R.drawable.home, v -> open("/"));
        addTab(bar, R.string.account, R.drawable.account, v -> open("/dashboard"));
        addTab(bar, R.string.auth, R.drawable.game, v -> open("/game-authorization"));
        addTab(bar, R.string.more, R.drawable.menu, this::menu);
        root.addView(bar, -1, -2);
        setContentView(root);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, false);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= 26) settings.setSafeBrowsingEnabled(true);
        settings.setUserAgentString(settings.getUserAgentString() + " CUAccount/1.0");
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int percent) {
                progress.setProgress(percent);
                progress.setVisibility(percent == 100 ? View.INVISIBLE : View.VISIBLE);
            }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (!trusted(view.getUrl()) || picker != null) return false;
                picker = callback;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
                String[] types = params.getAcceptTypes();
                boolean image = types.length > 0 && types[0].startsWith("image/");
                pick.setType(image ? "image/*" : "*/*");
                try { startActivityForResult(pick, PICK); }
                catch (ActivityNotFoundException e) { finishPick(null); unavailable(); }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                if (!req.isForMainFrame()) return false;
                Uri uri = req.getUrl();
                if (trusted(uri.toString()) && !uri.getPath().startsWith("/downloads/")) return false;
                if (req.hasGesture() || trusted(uri.toString())) external(uri);
                return true;
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap icon) {
                if (!trusted(url)) { v.stopLoading(); return; }
                retryUrl = url;
                retry.setVisibility(View.GONE);
            }
            @Override public void onReceivedSslError(WebView v, SslErrorHandler handler, SslError error) {
                handler.cancel();
                retry.setVisibility(View.VISIBLE);
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) retry.setVisibility(View.VISIBLE);
            }
        });
        web.setDownloadListener((url, agent, disposition, type, size) -> {
            if (Build.VERSION.SDK_INT >= 29 && (SITE+"/api/v1/support/wechat.png").equals(url)) {
                try {
                    DownloadManager.Request download = new DownloadManager.Request(Uri.parse(url))
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,"CU-support.png");
                    getSystemService(DownloadManager.class).enqueue(download);
                    return;
                } catch (RuntimeException ignored) { /* fall back to the system browser */ }
            }
            external(Uri.parse(url));
        });
        open("/");
    }

    static boolean trusted(String url) {
        try {
            URI uri = new URI(url);
            return "https".equals(uri.getScheme()) && HOST.equalsIgnoreCase(uri.getRawAuthority())
                && !uri.isOpaque();
        } catch (Exception e) { return false; }
    }

    private void external(Uri uri) {
        String scheme = uri.getScheme();
        if (!"https".equals(scheme) && !"mailto".equals(scheme) && !"mqqapi".equals(scheme)) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch (ActivityNotFoundException | SecurityException e) { unavailable(); }
    }

    private void unavailable() {
        Toast.makeText(this, R.string.unsupported, Toast.LENGTH_SHORT).show();
    }

    private void open(String path) {
        web.loadUrl(SITE + path);
    }

    private void addTab(LinearLayout bar, int label, int icon, View.OnClickListener action) {
        Button tab = new Button(this, null, android.R.attr.borderlessButtonStyle);
        tab.setText(label);
        tab.setTextSize(12);
        tab.setTextColor(0xfff4efff);
        tab.setAllCaps(false);
        tab.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        tab.setCompoundDrawablePadding(dp(4));
        tab.setPadding(dp(2), dp(8), dp(2), dp(8));
        tab.setOnClickListener(action);
        bar.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void menu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        int[] labels = {R.string.login, R.string.profile, R.string.security, R.string.apps, R.string.group,
                        R.string.settings, R.string.developer, R.string.admin, R.string.help, R.string.support};
        String[] paths = {"/login", "/profile", "/security", "/apps", "/verify-group",
                          "/settings", "/developer", "/admin", "/#guide", "/support"};
        for (int i=0; i<paths.length; i++) {
            final String path = paths[i];
            menu.getMenu().add(labels[i]).setOnMenuItemClickListener(item -> { open(path); return true; });
        }
        menu.getMenu().add(R.string.reload).setOnMenuItemClickListener(item -> { web.reload(); return true; });
        menu.getMenu().add(R.string.external).setOnMenuItemClickListener(item -> { external(Uri.parse(SITE)); return true; });
        menu.show();
    }

    private void finishPick(Uri file) {
        ValueCallback<Uri[]> pending = picker;
        picker = null;
        if (pending != null) pending.onReceiveValue(file == null ? null : new Uri[]{file});
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK) return;
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        finishPick(uri != null && "content".equals(uri.getScheme()) && trusted(web.getUrl()) ? uri : null);
    }

    @Override public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override protected void onPause() {
        web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override protected void onResume() { super.onResume(); web.onResume(); }

    @Override protected void onDestroy() {
        finishPick(null);
        ((LinearLayout)web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
