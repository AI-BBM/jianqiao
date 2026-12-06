package cn.aibbm.jianqiao;

import android.webkit.MimeTypeMap;

import java.util.Locale;

public final class AppState {
    public static final String BASE_URL = "https://chat.aibbm.cn";
    public static final String APP_ENTRY_URL = BASE_URL + "/app";
    public static final String CLIENT_VERSION_URL = BASE_URL + "/api/client/version?platform=android";
    public static final String EXTRA_TARGET_URL = "extra_target_url";

    public static volatile boolean isForeground = false;
    public static volatile String activeRoomToken = "";

    private AppState() {}

    public static String extractRoomToken(String url) {
        if (url == null) return "";
        int idx = url.indexOf("/r/");
        if (idx < 0) return "";
        String rest = url.substring(idx + 3);
        int q = rest.indexOf('?');
        if (q >= 0) rest = rest.substring(0, q);
        int h = rest.indexOf('#');
        if (h >= 0) rest = rest.substring(0, h);
        int slash = rest.indexOf('/');
        if (slash >= 0) rest = rest.substring(0, slash);
        return rest.trim();
    }

    public static String resolveMimeType(String fileName, String fallbackMime) {
        String ext = "";
        if (fileName != null) {
            int dot = fileName.lastIndexOf('.');
            if (dot >= 0 && dot + 1 < fileName.length()) {
                ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
            }
        }
        switch (ext) {
            case "pdf":
                return "application/pdf";
            case "doc":
                return "application/msword";
            case "docx":
                return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xls":
                return "application/vnd.ms-excel";
            case "xlsx":
                return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "ppt":
                return "application/vnd.ms-powerpoint";
            case "pptx":
                return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "txt":
            case "md":
            case "log":
            case "csv":
            case "json":
            case "yaml":
            case "yml":
                return "text/plain";
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "gif":
                return "image/gif";
            case "webp":
                return "image/webp";
            case "bmp":
                return "image/bmp";
            case "heic":
                return "image/heic";
            case "heif":
                return "image/heif";
            case "mp4":
                return "video/mp4";
            case "m4v":
                return "video/x-m4v";
            case "mov":
                return "video/quicktime";
            case "webm":
                return "video/webm";
            case "mkv":
                return "video/x-matroska";
            case "3gp":
            case "3gpp":
                return "video/3gpp";
            case "ts":
                return "video/mp2t";
            case "avi":
                return "video/x-msvideo";
            case "mp3":
                return "audio/mpeg";
            case "wav":
                return "audio/wav";
            case "zip":
                return "application/zip";
            case "rar":
                return "application/vnd.rar";
            case "7z":
                return "application/x-7z-compressed";
            case "apk":
                return "application/vnd.android.package-archive";
            default:
                break;
        }
        if (!ext.isEmpty()) {
            String mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mapped != null && !mapped.isEmpty()) {
                return mapped;
            }
        }
        if (fallbackMime != null && !fallbackMime.trim().isEmpty()) {
            int semi = fallbackMime.indexOf(';');
            String clean = semi >= 0 ? fallbackMime.substring(0, semi).trim() : fallbackMime.trim();
            if (!clean.isEmpty() && !"application/octet-stream".equalsIgnoreCase(clean)) {
                return clean;
            }
        }
        return "*/*";
    }
}
