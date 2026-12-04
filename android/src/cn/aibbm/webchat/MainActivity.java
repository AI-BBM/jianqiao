package cn.aibbm.webchat;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final int REQ_FILE_CHOOSER = 1001;
    private static final int REQ_NOTIF_PERMISSION = 1002;
    private static final long AUTO_UPDATE_INTERVAL_MS = 30L * 60L * 1000L;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private long lastUpdateCheckMs = 0L;
    private final Runnable periodicUpdateTask = new PeriodicUpdateTask(this);

    static final class PeriodicUpdateTask implements Runnable {
        private final MainActivity act;

        PeriodicUpdateTask(MainActivity act) {
            this.act = act;
        }

        @Override
        public void run() {
            if (!act.isFinishing() && !act.isDestroyed()) {
                act.lastUpdateCheckMs = System.currentTimeMillis();
                AppUpdater.checkForUpdate(act, false);
                act.uiHandler.postDelayed(this, AUTO_UPDATE_INTERVAL_MS);
            }
        }
    }

    private FrameLayout rootLayout;
    private WebView webView;
    private ViewportResizeListener viewportResizeListener;
    private ProgressBar progressBar;
    private LinearLayout errorOverlay;
    private TextView errorMsgView;
    private ValueCallback<Uri[]> filePathCallback;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootLayout = new FrameLayout(this);
        boolean night = isSystemNightMode();
        rootLayout.setBackgroundColor(Color.parseColor(night ? "#111111" : "#EDEDED"));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor(night ? "#111111" : "#EDEDED"));
        webView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        rootLayout.addView(webView);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams pbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(3)
        );
        pbLp.gravity = Gravity.TOP;
        rootLayout.addView(progressBar, pbLp);

        errorOverlay = buildErrorOverlay();
        errorOverlay.setVisibility(View.GONE);
        rootLayout.addView(errorOverlay);

        setContentView(rootLayout);
        applySystemBarTheme(night);
        setupWebView();
        viewportResizeListener = new ViewportResizeListener(webView);
        webView.getViewTreeObserver().addOnGlobalLayoutListener(viewportResizeListener);
        requestNotificationPermissionIfNeeded();

        String initialUrl = resolveIntentUrl(getIntent());
        AppState.activeRoomToken = AppState.extractRoomToken(initialUrl);
        webView.loadUrl(initialUrl);

        ChatPushService.startOrReconnect(this, false);
        AppUpdater.cleanupStaleApks(getApplicationContext());
        uiHandler.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed()) {
                lastUpdateCheckMs = System.currentTimeMillis();
                AppUpdater.checkForUpdate(MainActivity.this, false);
            }
        }, 1500L);
        uiHandler.postDelayed(periodicUpdateTask, AUTO_UPDATE_INTERVAL_MS);
    }

    private LinearLayout buildErrorOverlay() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.parseColor("#F3F5F8"));
        int pad = dp(28);
        box.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("网络连接异常");
        title.setTextSize(18);
        title.setTextColor(Color.parseColor("#0F172A"));
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        errorMsgView = new TextView(this);
        errorMsgView.setText("请检查手机网络后点击重试");
        errorMsgView.setTextSize(13);
        errorMsgView.setTextColor(Color.parseColor("#64748B"));
        errorMsgView.setGravity(Gravity.CENTER);
        errorMsgView.setPadding(0, dp(8), 0, dp(18));
        box.addView(errorMsgView);

        Button retryBtn = new Button(this);
        retryBtn.setText("重新加载");
        retryBtn.setTextColor(Color.WHITE);
        retryBtn.setBackgroundColor(Color.parseColor("#07C160"));
        retryBtn.setPadding(dp(26), dp(10), dp(26), dp(10));
        retryBtn.setOnClickListener(v -> {
            errorOverlay.setVisibility(View.GONE);
            webView.reload();
        });
        box.addView(retryBtn);
        return box;
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setupWebView() {
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(false);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        ws.setUserAgentString(ws.getUserAgentString() + " WebChatAndroid/" + AppUpdater.getInstalledVersionName(this));

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        webView.addJavascriptInterface(new NativeBridge(this), "WebChatAndroid");

        webView.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) ->
                FileDownloader.downloadAndOpen(getApplicationContext(), url, "", mimetype, true)
        );

        webView.setWebViewClient(new ChatWebViewClient(this));
        webView.setWebChromeClient(new ChatWebChromeClient(this));
    }

    static final class ChatWebViewClient extends WebViewClient {
        private final MainActivity act;

        ChatWebViewClient(MainActivity act) {
            this.act = act;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (uri == null) return false;
            String url = uri.toString();
            String host = uri.getHost() != null ? uri.getHost() : "";
            String path = uri.getPath() != null ? uri.getPath() : "";

            if ("chat.aibbm.cn".equalsIgnoreCase(host)) {
                if (path.contains("/attachments/")) {
                    boolean forceDl = "1".equals(uri.getQueryParameter("download"));
                    FileDownloader.downloadAndOpen(act.getApplicationContext(), url, "", "", !forceDl);
                    return true;
                }
                if (path.startsWith("/download/")) {
                    act.openExternal(uri);
                    return true;
                }
                AppState.activeRoomToken = AppState.extractRoomToken(url);
                return false;
            }
            act.openExternal(uri);
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            AppState.activeRoomToken = AppState.extractRoomToken(url);
            CookieManager.getInstance().flush();
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            super.onReceivedError(view, request, error);
            if (request != null && request.isForMainFrame()) {
                act.errorOverlay.setVisibility(View.VISIBLE);
            }
        }
    }

    static final class ChatWebChromeClient extends WebChromeClient {
        private final MainActivity act;

        ChatWebChromeClient(MainActivity act) {
            this.act = act;
        }

        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            if (newProgress >= 100) {
                act.progressBar.setVisibility(View.GONE);
            } else {
                act.progressBar.setVisibility(View.VISIBLE);
                act.progressBar.setProgress(newProgress);
            }
        }

        @Override
        public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
            if (act.filePathCallback != null) {
                act.filePathCallback.onReceiveValue(null);
            }
            act.filePathCallback = filePathCallback;

            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            Intent chooser = Intent.createChooser(pick, "选择图片或文件");
            try {
                act.startActivityForResult(chooser, REQ_FILE_CHOOSER);
            } catch (Exception e) {
                act.filePathCallback = null;
                return false;
            }
            return true;
        }
    }

    private void openExternal(Uri uri) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, uri);
            startActivity(i);
        } catch (Exception ignored) {}
    }

    private String resolveIntentUrl(Intent intent) {
        if (intent != null) {
            String extra = intent.getStringExtra(AppState.EXTRA_TARGET_URL);
            if (extra != null && extra.startsWith(AppState.BASE_URL)) {
                return extra;
            }
            Uri data = intent.getData();
            if (data != null && "https".equalsIgnoreCase(data.getScheme()) && "chat.aibbm.cn".equalsIgnoreCase(data.getHost())) {
                return data.toString();
            }
        }
        return AppState.APP_ENTRY_URL;
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERMISSION);
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String target = resolveIntentUrl(intent);
        if (target != null && !target.equals(AppState.APP_ENTRY_URL)) {
            String tok = AppState.extractRoomToken(target);
            AppState.activeRoomToken = tok;
            errorOverlay.setVisibility(View.GONE);
            String curUrl = webView != null ? webView.getUrl() : null;
            boolean isSpaRoute = curUrl != null && (
                    curUrl.startsWith(AppState.BASE_URL + "/r/") ||
                    curUrl.startsWith(AppState.BASE_URL + "/app")
            );
            if (webView != null && !tok.isEmpty() && tok.matches("^[A-Za-z0-9_-]{8,64}$") && isSpaRoute) {
                webView.evaluateJavascript(
                        "window.__webchatSwitchRoom ? window.__webchatSwitchRoom('" + tok + "') : false",
                        val -> {
                            if (!"true".equals(val)) {
                                webView.loadUrl(target);
                            }
                        }
                );
            } else if (webView != null) {
                webView.loadUrl(target);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppState.isForeground = true;
        if (webView != null) {
            webView.onResume();
            String cur = webView.getUrl();
            if (cur != null) {
                String tok = AppState.extractRoomToken(cur);
                if (!tok.isEmpty()) AppState.activeRoomToken = tok;
            }
            webView.evaluateJavascript("window.__webchatOnForeground && window.__webchatOnForeground()", null);
            uiHandler.postDelayed(() -> {
                if (webView != null && !isFinishing() && !isDestroyed()) {
                    webView.evaluateJavascript("window.__webchatOnForeground && window.__webchatOnForeground()", null);
                }
            }, 150L);
        }
        AppUpdater.resumePendingInstallIfAuthorized(this);
        long now = System.currentTimeMillis();
        if (lastUpdateCheckMs > 0L && now - lastUpdateCheckMs >= AUTO_UPDATE_INTERVAL_MS) {
            lastUpdateCheckMs = now;
            AppUpdater.checkForUpdate(this, false);
        }
    }

    @Override
    protected void onPause() {
        AppState.isForeground = false;
        CookieManager.getInstance().flush();
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppUpdater.REQ_UNKNOWN_APP_SOURCES) {
            AppUpdater.onUnknownSourcesResult(this);
            return;
        }
        if (requestCode == REQ_FILE_CHOOSER && filePathCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                Uri uri = data.getData();
                if (uri != null) {
                    result = new Uri[]{uri};
                } else if (data.getClipData() != null && data.getClipData().getItemCount() > 0) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) {
                        result[i] = data.getClipData().getItemAt(i).getUri();
                    }
                }
            }
            filePathCallback.onReceiveValue(result);
            filePathCallback = null;
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (webView == null) {
            super.onBackPressed();
            return;
        }
        webView.evaluateJavascript("window.__webchatHandleBack ? window.__webchatHandleBack() : 'fallback'", value -> {
            if ("\"handled\"".equals(value) || "true".equals(value)) {
                return;
            }
            if ("\"exit\"".equals(value)) {
                moveTaskToBack(true);
                return;
            }
            if (webView.canGoBack()) {
                webView.goBack();
            } else {
                moveTaskToBack(true);
            }
        });
    }

    private boolean isSystemNightMode() {
        int uiMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void applySystemBarTheme(boolean isDark) {
        int bgColor = Color.parseColor(isDark ? "#111111" : "#EDEDED");
        int navColor = Color.parseColor(isDark ? "#191919" : "#F7F7F7");
        if (rootLayout != null) {
            rootLayout.setBackgroundColor(bgColor);
        }
        if (webView != null) {
            webView.setBackgroundColor(bgColor);
        }
        Window w = getWindow();
        if (w == null) return;
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(bgColor);
        w.setNavigationBarColor(navColor);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = w.getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(isDark ? 0 : mask, mask);
            }
        } else {
            View decor = w.getDecorView();
            if (decor != null) {
                int flags = decor.getSystemUiVisibility();
                if (isDark) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= 27) {
                        flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                } else {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= 27) {
                        flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                }
                decor.setSystemUiVisibility(flags);
            }
        }
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        if (webView != null) {
            if (viewportResizeListener != null && webView.getViewTreeObserver().isAlive()) {
                webView.getViewTreeObserver().removeOnGlobalLayoutListener(viewportResizeListener);
            }
            webView.destroy();
        }
        super.onDestroy();
    }

    static final class ViewportResizeListener implements ViewTreeObserver.OnGlobalLayoutListener {
        private final WebView webView;
        private int lastHeight = -1;

        ViewportResizeListener(WebView webView) {
            this.webView = webView;
        }

        @Override
        public void onGlobalLayout() {
            int h = webView.getHeight();
            if (h <= 0) return;
            if (lastHeight > 0 && h != lastHeight) {
                webView.evaluateJavascript("window.__webchatOnViewportResize && window.__webchatOnViewportResize()", null);
            }
            lastHeight = h;
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static final class NativeBridge {
        private final MainActivity act;

        NativeBridge(MainActivity act) {
            this.act = act;
        }

        @JavascriptInterface
        public boolean isNativeApp() {
            return true;
        }

        @JavascriptInterface
        public void downloadAndOpen(String url, String fileName, String mimeType, boolean openAfter) {
            FileDownloader.downloadAndOpen(act.getApplicationContext(), url, fileName, mimeType, openAfter);
        }

        @JavascriptInterface
        public void setActiveRoom(String token) {
            AppState.activeRoomToken = token != null ? token.trim() : "";
        }

        @JavascriptInterface
        public void onAuthChanged() {
            CookieManager.getInstance().flush();
            ChatPushService.startOrReconnect(act.getApplicationContext(), true);
        }

        @JavascriptInterface
        public void openNotificationSettings() {
            act.runOnUiThread(() -> {
                Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                i.putExtra(Settings.EXTRA_APP_PACKAGE, act.getPackageName());
                try {
                    act.startActivity(i);
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void checkForUpdate() {
            act.runOnUiThread(() -> AppUpdater.checkForUpdate(act, true));
        }

        @JavascriptInterface
        public String getAppVersion() {
            return AppUpdater.getInstalledVersionName(act.getApplicationContext());
        }

        @JavascriptInterface
        public void setThemeAppearance(boolean isDark) {
            act.runOnUiThread(() -> act.applySystemBarTheme(isDark));
        }
    }
}
