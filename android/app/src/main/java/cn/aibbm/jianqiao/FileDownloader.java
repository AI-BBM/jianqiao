package cn.aibbm.jianqiao;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FileDownloader {
    public interface CacheCallback {
        void onSuccess(File file, String resolvedName, String resolvedMime, boolean fromCache);
        void onError(String message);
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private FileDownloader() {}

    public static File getCachedAttachmentFile(Context appCtx, String rawUrl, String suggestedName) {
        if (appCtx == null || rawUrl == null || rawUrl.trim().isEmpty()) return null;
        String hintName = pickFileName(suggestedName, null, rawUrl);
        File root = AttachmentContentProvider.downloadsRoot(appCtx);
        File exact = new File(root, DocFormat.cacheFileName(rawUrl, hintName));
        if (exact.isFile() && exact.length() > 0) {
            return exact;
        }
        String prefix = DocFormat.cacheFilePrefix(rawUrl);
        File[] files = root.listFiles();
        if (files != null) {
            for (File f : files) {
                String n = f.getName();
                if (f.isFile() && f.length() > 0 && n.startsWith(prefix) && !n.endsWith(".part")) {
                    return f;
                }
            }
        }
        return exact;
    }

    public static void downloadToCache(
            final Context appCtx,
            final String rawUrl,
            final String suggestedName,
            final String fallbackMime,
            final CacheCallback callback
    ) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            if (callback != null) callback.onError("附件链接不可用");
            return;
        }
        File cached = getCachedAttachmentFile(appCtx, rawUrl, suggestedName);
        String hintName = pickFileName(suggestedName, null, rawUrl);
        String hintMime = AppState.resolveMimeType(hintName, fallbackMime);
        if (cached != null && cached.isFile() && cached.length() > 0) {
            if (callback != null) callback.onSuccess(cached, hintName, hintMime, true);
            return;
        }

        POOL.execute(() -> {
            HttpURLConnection conn = null;
            File partFile = null;
            try {
                URL url = new URL(rawUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setInstanceFollowRedirects(true);
                ApiClient.applyAuthHeaders(appCtx, conn);
                conn.setRequestProperty("User-Agent", "WebChatAndroid/2.0");

                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    if (callback != null) callback.onError("文件下载失败（HTTP " + code + "）");
                    return;
                }

                String fileName = pickFileName(suggestedName, conn.getHeaderField("Content-Disposition"), rawUrl);
                String safeDisplay = sanitizeFileName(fileName);
                String mime = AppState.resolveMimeType(safeDisplay, fallbackMime != null && !fallbackMime.isEmpty() ? fallbackMime : conn.getContentType());

                File root = AttachmentContentProvider.downloadsRoot(appCtx);
                String cacheName = DocFormat.cacheFileName(rawUrl, safeDisplay);
                File outFile = new File(root, cacheName);
                partFile = new File(root, cacheName + ".part");

                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(partFile)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    out.flush();
                }

                if (outFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    outFile.delete();
                }
                if (!partFile.renameTo(outFile)) {
                    throw new java.io.IOException("保存缓存文件失败");
                }
                partFile = null;

                if (callback != null) callback.onSuccess(outFile, safeDisplay, mime, false);
            } catch (Throwable e) {
                if (partFile != null && partFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                }
                if (callback != null) {
                    callback.onError("下载失败：" + (e.getMessage() != null ? e.getMessage() : "网络异常"));
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static long getCacheSizeBytes(Context appCtx) {
        if (appCtx == null) return 0L;
        File root = AttachmentContentProvider.downloadsRoot(appCtx);
        long total = 0L;
        File[] files = root.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f != null && f.isFile()) {
                    total += f.length();
                }
            }
        }
        return total;
    }

    public static int clearCache(Context appCtx) {
        if (appCtx == null) return 0;
        File root = AttachmentContentProvider.downloadsRoot(appCtx);
        int deleted = 0;
        File[] files = root.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f != null && f.isFile() && f.delete()) {
                    deleted++;
                }
            }
        }
        return deleted;
    }

    public static boolean exportCachedToPublicDownloads(Context ctx, File srcFile, String displayName, String mime) {
        if (ctx == null || srcFile == null || !srcFile.isFile()) return false;
        return saveToPublicDownloads(ctx, srcFile, sanitizeFileName(displayName), mime);
    }

    public static void openLocalFileWithSystemApp(Context appCtx, String safeName, String mime) {
        openWithSystemApp(appCtx, safeName, mime);
    }

    public static void downloadAndOpen(final Context appCtx, final String rawUrl, final String suggestedName, final String fallbackMime, final boolean openAfter) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        showToast(appCtx, openAfter ? "正在打开文件..." : "正在下载文件...");

        POOL.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(rawUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setInstanceFollowRedirects(true);

                ApiClient.applyAuthHeaders(appCtx, conn);
                conn.setRequestProperty("User-Agent", "WebChatAndroid/2.0");

                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    showToast(appCtx, "文件下载失败（HTTP " + code + "）");
                    return;
                }

                String fileName = pickFileName(suggestedName, conn.getHeaderField("Content-Disposition"), rawUrl);
                String safeName = sanitizeFileName(fileName);
                String mime = AppState.resolveMimeType(safeName, fallbackMime != null && !fallbackMime.isEmpty() ? fallbackMime : conn.getContentType());

                File root = AttachmentContentProvider.downloadsRoot(appCtx);
                File outFile = new File(root, safeName);
                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    out.flush();
                }

                // Also export to public Downloads/舰桥 on Android 10+ so user can find it in File Manager
                boolean savedPublic = saveToPublicDownloads(appCtx, outFile, safeName, mime);

                if (openAfter) {
                    MAIN.post(() -> {
                        if (savedPublic) {
                            Toast.makeText(appCtx, "已保存到 下载/舰桥/" + safeName, Toast.LENGTH_SHORT).show();
                        }
                        openWithSystemApp(appCtx, safeName, mime);
                    });
                } else {
                    showToast(appCtx, savedPublic
                            ? ("已下载到 系统下载/舰桥/" + safeName)
                            : ("已下载：" + safeName));
                }
            } catch (Exception e) {
                showToast(appCtx, "下载失败：" + (e.getMessage() != null ? e.getMessage() : "网络异常"));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static boolean saveToPublicDownloads(Context ctx, File srcFile, String displayName, String mime) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false;
        }
        Uri uri = null;
        try {
            ContentResolver resolver = ctx.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
            values.put(MediaStore.Downloads.MIME_TYPE, "*/*".equals(mime) ? "application/octet-stream" : mime);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/舰桥");
            values.put(MediaStore.Downloads.IS_PENDING, 1);

            uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return false;
            try (InputStream in = new FileInputStream(srcFile);
                 OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) {
                    resolver.delete(uri, null, null);
                    return false;
                }
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Downloads.IS_PENDING, 0);
            resolver.update(uri, done, null, null);
            return true;
        } catch (Exception ignored) {
            if (uri != null) {
                try {
                    ctx.getContentResolver().delete(uri, null, null);
                } catch (Exception ignored2) {}
            }
            return false;
        }
    }

    private static void openWithSystemApp(Context appCtx, String safeName, String mime) {
        Uri contentUri = AttachmentContentProvider.uriForFile(safeName);
        String resolvedMime = AttachmentShareHelper.resolveShareMimeType(safeName, mime);
        String displayName = AttachmentShareHelper.resolveProviderDisplayName(safeName, resolvedMime);
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(contentUri, resolvedMime);
        view.setClipData(ClipData.newRawUri(displayName, contentUri));
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);

        try {
            Intent chooser = Intent.createChooser(view, "打开文件：" + displayName);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            appCtx.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_VIEW);
                fallback.setDataAndType(contentUri, "*/*");
                fallback.setClipData(ClipData.newRawUri(displayName, contentUri));
                fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                Intent chooser = Intent.createChooser(fallback, "选择打开方式：" + displayName);
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                appCtx.startActivity(chooser);
            } catch (Exception ex) {
                Toast.makeText(appCtx, "未找到可打开此文件的应用，文件已保存在 下载/舰桥", Toast.LENGTH_LONG).show();
            }
        }
    }

    private static String pickFileName(String suggested, String contentDisposition, String rawUrl) {
        if (suggested != null && !suggested.trim().isEmpty()) {
            return suggested.trim();
        }
        if (contentDisposition != null) {
            String lower = contentDisposition.toLowerCase();
            int utfIdx = lower.indexOf("filename*=utf-8''");
            if (utfIdx >= 0) {
                String tail = contentDisposition.substring(utfIdx + 17);
                int semi = tail.indexOf(';');
                if (semi >= 0) tail = tail.substring(0, semi);
                try {
                    String decoded = URLDecoder.decode(tail.trim(), StandardCharsets.UTF_8.name());
                    if (!decoded.isEmpty()) return decoded;
                } catch (Exception ignored) {}
            }
            int fnIdx = lower.indexOf("filename=");
            if (fnIdx >= 0) {
                String tail = contentDisposition.substring(fnIdx + 9).trim();
                int semi = tail.indexOf(';');
                if (semi >= 0) tail = tail.substring(0, semi);
                tail = tail.replace("\"", "").trim();
                if (!tail.isEmpty()) return tail;
            }
        }
        try {
            String path = new URL(rawUrl).getPath();
            int slash = path.lastIndexOf('/');
            if (slash >= 0 && slash + 1 < path.length()) {
                String decoded = URLDecoder.decode(path.substring(slash + 1), StandardCharsets.UTF_8.name());
                if (!decoded.isEmpty()) return decoded;
            }
        } catch (Exception ignored) {}
        return "attachment_" + System.currentTimeMillis();
    }

    private static String sanitizeFileName(String raw) {
        String s = raw == null ? "" : raw.trim();
        s = s.replace('\\', '_').replace('/', '_').replace("..", "_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 32 || c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        String res = sb.toString().trim();
        if (res.isEmpty() || ".".equals(res)) {
            return "file_" + System.currentTimeMillis();
        }
        return res;
    }

    private static void showToast(Context ctx, String msg) {
        MAIN.post(() -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show());
    }
}
