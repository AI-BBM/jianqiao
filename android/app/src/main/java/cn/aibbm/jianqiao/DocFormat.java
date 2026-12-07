package cn.aibbm.jianqiao;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

public final class DocFormat {
    public static final int KIND_UNSUPPORTED = 0;
    public static final int KIND_PDF = 1;
    public static final int KIND_DOCX = 2;
    public static final int KIND_IMAGE = 3;
    public static final int KIND_TEXT = 4;
    public static final int KIND_VIDEO = 5;
    public static final int KIND_SPREADSHEET = 6;

    private DocFormat() {}

    public static String extractExtension(String fileName) {
        if (fileName == null) return "";
        String clean = fileName.trim();
        int q = clean.indexOf('?');
        if (q >= 0) clean = clean.substring(0, q);
        int slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
        if (slash >= 0) clean = clean.substring(slash + 1);
        int dot = clean.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < clean.length()) {
            return clean.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        return "";
    }

    public static int detect(String fileName, String mimeType) {
        String ext = extractExtension(fileName);
        if (!ext.isEmpty()) {
            switch (ext) {
                case "pdf":
                    return KIND_PDF;
                case "docx":
                    return KIND_DOCX;
                case "doc":
                    return KIND_UNSUPPORTED;
                case "xlsx":
                case "csv":
                    return KIND_SPREADSHEET;
                case "xls":
                    return KIND_UNSUPPORTED;
                case "png":
                case "jpg":
                case "jpeg":
                case "gif":
                case "webp":
                case "bmp":
                case "heic":
                case "heif":
                    return KIND_IMAGE;
                case "txt":
                case "md":
                case "markdown":
                case "log":
                case "json":
                case "yaml":
                case "yml":
                    return KIND_TEXT;
                case "mp4":
                case "m4v":
                case "mov":
                case "webm":
                case "mkv":
                case "3gp":
                case "3gpp":
                case "ts":
                case "avi":
                    return KIND_VIDEO;
                default:
                    break;
            }
        }

        if (mimeType != null && !mimeType.trim().isEmpty()) {
            String mime = mimeType.trim().toLowerCase(Locale.ROOT);
            int semi = mime.indexOf(';');
            if (semi >= 0) mime = mime.substring(0, semi).trim();
            if ("application/pdf".equals(mime)) return KIND_PDF;
            if ("application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mime)) return KIND_DOCX;
            if ("application/msword".equals(mime)) return KIND_UNSUPPORTED;
            if ("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet".equals(mime)
                    || "text/csv".equals(mime)
                    || "application/csv".equals(mime)
                    || "text/comma-separated-values".equals(mime)) {
                return KIND_SPREADSHEET;
            }
            if ("application/vnd.ms-excel".equals(mime)) return KIND_UNSUPPORTED;
            if (mime.startsWith("image/")) return KIND_IMAGE;
            if (mime.startsWith("video/")) return KIND_VIDEO;
            if (mime.startsWith("text/") || "application/json".equals(mime) || "application/x-yaml".equals(mime)) {
                return KIND_TEXT;
            }
        }
        return KIND_UNSUPPORTED;
    }

    public static boolean isLegacyXls(String fileName, String mimeType) {
        if ("xls".equals(extractExtension(fileName))) {
            return true;
        }
        if (mimeType != null) {
            String mime = mimeType.trim().toLowerCase(Locale.ROOT);
            int semi = mime.indexOf(';');
            if (semi >= 0) mime = mime.substring(0, semi).trim();
            return "application/vnd.ms-excel".equals(mime);
        }
        return false;
    }

    public static boolean isCsvFile(String fileName, String mimeType) {
        if ("csv".equals(extractExtension(fileName))) {
            return true;
        }
        if (mimeType != null) {
            String mime = mimeType.trim().toLowerCase(Locale.ROOT);
            int semi = mime.indexOf(';');
            if (semi >= 0) mime = mime.substring(0, semi).trim();
            return "text/csv".equals(mime)
                    || "application/csv".equals(mime)
                    || "text/comma-separated-values".equals(mime);
        }
        return false;
    }

    public static boolean isCodeLikeText(String fileName) {
        String ext = extractExtension(fileName);
        return "json".equals(ext) || "yaml".equals(ext) || "yml".equals(ext) || "log".equals(ext) || "csv".equals(ext);
    }

    public static boolean isMarkdownFile(String fileName, String mimeType) {
        String ext = extractExtension(fileName);
        if ("md".equals(ext) || "markdown".equals(ext)) {
            return true;
        }
        if (mimeType != null) {
            String lower = mimeType.trim().toLowerCase(Locale.ROOT);
            return lower.startsWith("text/markdown") || lower.startsWith("text/x-markdown");
        }
        return false;
    }

    public static String sanitizeFileName(String raw) {
        String s = raw == null ? "" : raw.trim();
        s = s.replace('\\', '_').replace('/', '_');
        while (s.contains("..")) {
            s = s.replace("..", "_");
        }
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
        while (res.startsWith(".")) {
            res = res.substring(1);
        }
        if (res.isEmpty()) {
            return "file";
        }
        if (res.length() > 96) {
            String ext = extractExtension(res);
            int keep = ext.isEmpty() ? 96 : Math.max(16, 95 - ext.length());
            res = ext.isEmpty() ? res.substring(0, keep) : (res.substring(0, keep) + "." + ext);
        }
        return res;
    }

    public static String cacheFilePrefix(String rawUrl) {
        String hash = shortHash(rawUrl != null ? rawUrl : "attachment");
        return "cache_" + hash + "_";
    }

    public static String cacheFileName(String rawUrl, String suggestedName) {
        String safeName = sanitizeFileName(suggestedName != null && !suggestedName.trim().isEmpty() ? suggestedName : "attachment");
        return cacheFilePrefix(rawUrl != null ? rawUrl : safeName) + safeName;
    }

    private static String shortHash(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(12);
            for (int i = 0; i < 6 && i < dig.length; i++) {
                sb.append(Character.forDigit((dig[i] >>> 4) & 0xF, 16));
                sb.append(Character.forDigit(dig[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
