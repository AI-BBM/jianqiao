package cn.aibbm.jianqiao;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AppUpdater {
    public static final int REQ_UNKNOWN_APP_SOURCES = 1003;
    private static final String APK_PREFIX = "webchat-update-";
    private static final int MAX_REDIRECTS = 5;

    private static final AtomicBoolean checking = new AtomicBoolean(false);
    private static final AtomicBoolean downloading = new AtomicBoolean(false);
    private static volatile File pendingInstallFile = null;

    private AppUpdater() {}

    static final class ReleaseInfo {
        final int versionCode;
        final String versionName;
        final String downloadUrl;
        final String sha256;
        final String releaseNotes;
        final int minSupportedCode;

        ReleaseInfo(int versionCode, String versionName, String downloadUrl, String sha256, String releaseNotes, int minSupportedCode) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.downloadUrl = downloadUrl;
            this.sha256 = sha256;
            this.releaseNotes = releaseNotes;
            this.minSupportedCode = minSupportedCode;
        }
    }

    public static long getInstalledVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= 28) {
                return pi.getLongVersionCode();
            }
            //noinspection deprecation
            return pi.versionCode;
        } catch (Exception e) {
            return 0L;
        }
    }

    public static String getInstalledVersionName(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "1.0.0";
        } catch (Exception e) {
            return "1.0.0";
        }
    }

    public static void cleanupStaleApks(Context ctx) {
        long curCode = getInstalledVersionCode(ctx);
        File dir = AttachmentContentProvider.downloadsRoot(ctx);
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName();
            if (!name.startsWith(APK_PREFIX)) continue;
            if (name.endsWith(".part")) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
                continue;
            }
            if (name.endsWith(".apk")) {
                String mid = name.substring(APK_PREFIX.length(), name.length() - 4);
                try {
                    long code = Long.parseLong(mid);
                    if (code <= curCode) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                } catch (Exception ignored) {}
            }
        }
    }

    public static void checkForUpdate(Activity act, boolean manual) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        if (downloading.get()) {
            if (manual) {
                toast(act, "正在下载新版本安装包，请稍候...");
            }
            return;
        }
        if (!checking.compareAndSet(false, true)) {
            if (manual) {
                toast(act, "正在检查更新...");
            }
            return;
        }

        Context appCtx = act.getApplicationContext();
        long localCode = getInstalledVersionCode(appCtx);
        String localName = getInstalledVersionName(appCtx);

        new Thread(() -> {
            try {
                ReleaseInfo info = fetchRemoteVersion();
                if (info == null || info.versionCode <= localCode) {
                    if (manual) {
                        toast(act, "舰桥当前已是最新版本 (v" + localName + ")");
                    }
                    return;
                }
                if (!info.downloadUrl.startsWith("https://") || !isValidSha256Hex(info.sha256)) {
                    if (manual) {
                        toast(act, "服务端新版本校验信息未就绪，请稍后再试");
                    }
                    return;
                }
                act.runOnUiThread(() -> showUpdateDialog(act, localName, localCode, info));
            } catch (Exception e) {
                if (manual) {
                    toast(act, "检查更新失败，请检查网络后重试");
                }
            } finally {
                checking.set(false);
            }
        }, "webchat-update-check").start();
    }

    private static ReleaseInfo fetchRemoteVersion() throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(AppState.CLIENT_VERSION_URL).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("Cache-Control", "no-cache");
        conn.setRequestProperty("Accept", "application/json");
        try {
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new Exception("HTTP " + code);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = new BufferedInputStream(conn.getInputStream())) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            }
            JSONObject obj = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            JSONObject androidObj = obj.has("android") && !obj.isNull("android") ? obj.getJSONObject("android") : obj;
            int versionCode = androidObj.optInt("version_code", 0);
            String versionName = androidObj.optString("version_name", "").trim();
            String downloadUrl = androidObj.optString("download_url", "").trim();
            String sha256 = androidObj.optString("sha256", "").trim().toLowerCase(Locale.ROOT);
            String notes = androidObj.optString("release_notes", "").trim();
            int minCode = androidObj.optInt("min_supported_code", 1);
            return new ReleaseInfo(versionCode, versionName, downloadUrl, sha256, notes, minCode);
        } finally {
            conn.disconnect();
        }
    }

    private static void showUpdateDialog(Activity act, String localName, long localCode, ReleaseInfo info) {
        if (act.isFinishing() || act.isDestroyed()) return;
        StringBuilder msg = new StringBuilder();
        msg.append("当前版本：v").append(localName).append(" (build ").append(localCode).append(")\n");
        msg.append("最新版本：v").append(info.versionName.isEmpty() ? String.valueOf(info.versionCode) : info.versionName)
           .append(" (build ").append(info.versionCode).append(")");
        if (!info.releaseNotes.isEmpty()) {
            msg.append("\n\n更新内容：\n").append(info.releaseNotes);
        }
        if (localCode < info.minSupportedCode) {
            msg.append("\n\n提示：当前版本过旧，建议立即升级。");
        }

        new AlertDialog.Builder(act)
                .setTitle("舰桥发现新版本 v" + info.versionName)
                .setMessage(msg.toString())
                .setPositiveButton("立即升级", (d, which) -> startDownloadAndInstall(act, info))
                .setNegativeButton("稍后", null)
                .setCancelable(localCode >= info.minSupportedCode)
                .show();
    }

    private static void startDownloadAndInstall(Activity act, ReleaseInfo info) {
        if (!downloading.compareAndSet(false, true)) {
            toast(act, "正在下载安装包，请稍候...");
            return;
        }

        final int pad = Math.round(20 * act.getResources().getDisplayMetrics().density);
        LinearLayout panel = new LinearLayout(act);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(pad, pad, pad, pad);

        final TextView statusText = new TextView(act);
        statusText.setText("正在连接服务器下载安装包...");
        panel.addView(statusText);

        final ProgressBar bar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setIndeterminate(true);
        bar.setPadding(0, Math.round(12 * act.getResources().getDisplayMetrics().density), 0, 0);
        panel.addView(bar);

        final AlertDialog progressDialog = new AlertDialog.Builder(act)
                .setTitle("正在更新舰桥 v" + info.versionName)
                .setView(panel)
                .setCancelable(false)
                .create();
        if (!act.isFinishing() && !act.isDestroyed()) {
            progressDialog.show();
        }

        Context appCtx = act.getApplicationContext();
        new Thread(() -> {
            File dir = AttachmentContentProvider.downloadsRoot(appCtx);
            String finalName = APK_PREFIX + info.versionCode + ".apk";
            File partFile = new File(dir, finalName + ".part");
            File finalFile = new File(dir, finalName);
            HttpURLConnection conn = null;
            try {
                conn = openHttpsWithRedirects(info.downloadUrl);
                int status = conn.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new Exception("下载失败 (HTTP " + status + ")");
                }
                long total = conn.getContentLengthLong();
                MessageDigest md = MessageDigest.getInstance("SHA-256");

                if (partFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                }

                long readTotal = 0L;
                int lastPct = -1;
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream fos = new FileOutputStream(partFile)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        fos.write(buf, 0, n);
                        md.update(buf, 0, n);
                        readTotal += n;
                        if (total > 0) {
                            int pct = (int) Math.min(100L, (readTotal * 100L) / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                final int p = pct;
                                act.runOnUiThread(() -> {
                                    bar.setIndeterminate(false);
                                    bar.setProgress(p);
                                    statusText.setText("已下载 " + p + "% ...");
                                });
                            }
                        }
                    }
                    fos.flush();
                }

                act.runOnUiThread(() -> statusText.setText("正在校验安装包 SHA-256..."));
                String actualSha = toHex(md.digest());
                if (!actualSha.equalsIgnoreCase(info.sha256)) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    act.runOnUiThread(() -> {
                        safeDismiss(progressDialog);
                        showErrorDialog(act, "安全校验失败",
                                "下载的安装包 SHA-256 校验不匹配，已拒绝安装并删除临时文件。\n\n请稍后重试或联系技术支持。");
                    });
                    return;
                }

                if (finalFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    finalFile.delete();
                }
                if (!partFile.renameTo(finalFile)) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    throw new Exception("保存安装包失败");
                }

                act.runOnUiThread(() -> {
                    safeDismiss(progressDialog);
                    installVerifiedApk(act, finalFile);
                });
            } catch (Exception e) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                final String errMsg = e.getMessage() != null ? e.getMessage() : "网络异常";
                act.runOnUiThread(() -> {
                    safeDismiss(progressDialog);
                    showErrorDialog(act, "下载更新失败", "无法完成安装包下载：" + errMsg);
                });
            } finally {
                if (conn != null) conn.disconnect();
                downloading.set(false);
            }
        }, "webchat-apk-download").start();
    }

    private static HttpURLConnection openHttpsWithRedirects(String initialUrl) throws Exception {
        String current = initialUrl;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            if (!current.startsWith("https://")) {
                throw new Exception("仅允许 HTTPS 安全地址下载更新");
            }
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.trim().isEmpty()) {
                    throw new Exception("重定向地址为空");
                }
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            return conn;
        }
        throw new Exception("重定向次数过多");
    }

    public static void installVerifiedApk(Activity act, File apkFile) {
        if (act == null || act.isFinishing() || act.isDestroyed() || apkFile == null || !apkFile.isFile()) {
            return;
        }
        PackageManager pm = act.getPackageManager();
        if (Build.VERSION.SDK_INT >= 26 && !pm.canRequestPackageInstalls()) {
            pendingInstallFile = apkFile;
            new AlertDialog.Builder(act)
                    .setTitle("需要开启安装权限")
                    .setMessage("请在系统设置中打开「允许来自此来源的应用」开关，授权返回后将自动继续安装新版本。")
                    .setPositiveButton("前往授权", (d, which) -> {
                        try {
                            Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + act.getPackageName()));
                            act.startActivityForResult(perm, REQ_UNKNOWN_APP_SOURCES);
                        } catch (Exception e) {
                            toast(act, "无法打开授权页，请在系统设置中允许安装未知应用");
                        }
                    })
                    .setNegativeButton("取消", (d, which) -> pendingInstallFile = null)
                    .show();
            return;
        }

        pendingInstallFile = null;
        Uri contentUri = AttachmentContentProvider.uriForFile(apkFile.getName());
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(contentUri, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            act.startActivity(install);
        } catch (Exception e) {
            showErrorDialog(act, "无法启动安装器", "拉起系统安装界面失败：" + e.getMessage());
        }
    }

    public static void resumePendingInstallIfAuthorized(Activity act) {
        File pending = pendingInstallFile;
        if (pending == null || !pending.isFile() || act == null) return;
        if (Build.VERSION.SDK_INT < 26 || act.getPackageManager().canRequestPackageInstalls()) {
            installVerifiedApk(act, pending);
        }
    }

    public static void onUnknownSourcesResult(Activity act) {
        File pending = pendingInstallFile;
        if (pending == null || !pending.isFile() || act == null) return;
        if (Build.VERSION.SDK_INT < 26 || act.getPackageManager().canRequestPackageInstalls()) {
            installVerifiedApk(act, pending);
        } else {
            toast(act, "未开启「安装未知应用」权限，已取消自动安装");
            pendingInstallFile = null;
        }
    }

    private static boolean isValidSha256Hex(String s) {
        if (s == null || s.length() != 64) return false;
        for (int i = 0; i < 64; i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static void safeDismiss(AlertDialog dlg) {
        try {
            if (dlg != null && dlg.isShowing()) dlg.dismiss();
        } catch (Exception ignored) {}
    }

    private static void showErrorDialog(Activity act, String title, String message) {
        if (act.isFinishing() || act.isDestroyed()) return;
        new AlertDialog.Builder(act)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("知道了", null)
                .show();
    }

    private static void toast(Activity act, String msg) {
        act.runOnUiThread(() -> Toast.makeText(act.getApplicationContext(), msg, Toast.LENGTH_SHORT).show());
    }
}
