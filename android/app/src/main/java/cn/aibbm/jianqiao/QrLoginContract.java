package cn.aibbm.jianqiao;

import org.json.JSONObject;

public final class QrLoginContract {
    private static final String PREFIX = "jianqiao://qr-login?";

    private QrLoginContract() {}

    public static final class QrScanResult {
        public boolean ok;
        public int httpStatus;
        public String qrId = "";
        public String clientType = "";
        public String deviceName = "";
        public String role = "";
        public String displayName = "";
        public int expiresIn = 0;
        public String errorCode = "";
        public String errorMessage = "";

        public String clientTypeLabel() {
            if ("desktop".equalsIgnoreCase(clientType)) return "Windows 桌面端";
            if ("web".equalsIgnoreCase(clientType)) return "网页端";
            return "电脑端";
        }

        public String roleLabel() {
            if ("admin".equalsIgnoreCase(role)) return "管理员";
            if ("user".equalsIgnoreCase(role)) return "客户";
            return "";
        }
    }

    public static final class QrConfirmResult {
        public boolean ok;
        public int httpStatus;
        public String status = "";
        public String role = "";
        public String errorCode = "";
        public String errorMessage = "";
    }

    public static String parseQrLoginId(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.length() <= PREFIX.length()) return "";
        if (!s.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            return "";
        }
        String query = s.substring(PREFIX.length());
        int hash = query.indexOf('#');
        if (hash >= 0) query = query.substring(0, hash);
        String[] pairs = query.split("&");
        String qrId = "";
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = pair.substring(0, eq).trim();
            if ("id".equals(k)) {
                qrId = pair.substring(eq + 1).trim();
                break;
            }
        }
        if (!isSafeQrId(qrId)) {
            return "";
        }
        return qrId;
    }

    private static boolean isSafeQrId(String id) {
        if (id == null) return false;
        int len = id.length();
        if (len < 8 || len > 128) return false;
        for (int i = 0; i < len; i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_' || c == '-';
            if (!ok) return false;
        }
        return true;
    }

    public static QrScanResult parseScanResult(int httpStatus, String rawBody) {
        QrScanResult out = new QrScanResult();
        out.httpStatus = httpStatus;
        boolean httpOk = httpStatus >= 200 && httpStatus < 300;
        try {
            JSONObject obj = new JSONObject(rawBody != null ? rawBody : "");
            out.ok = httpOk && obj.optBoolean("ok", true);
            out.qrId = obj.optString("qr_id", "");
            out.clientType = obj.optString("client_type", "");
            out.deviceName = obj.optString("device_name", "");
            out.role = obj.optString("role", "");
            out.displayName = obj.optString("display_name", "");
            out.expiresIn = obj.optInt("expires_in", 0);
            out.errorCode = obj.optString("code", "");
            out.errorMessage = obj.optString("error", obj.optString("message", ""));
        } catch (Exception ignored) {
            out.ok = false;
        }
        if (!out.ok && out.errorMessage.isEmpty()) {
            if (httpStatus == 401 || "UNAUTHORIZED".equalsIgnoreCase(out.errorCode)) {
                out.errorMessage = "当前登录态已失效，请重新登录 App";
            } else if (httpStatus == 409 || "QR_ALREADY_SCANNED".equalsIgnoreCase(out.errorCode)) {
                out.errorMessage = "该二维码已被其他设备扫描，请刷新电脑端二维码";
            } else if (httpStatus == 410 || "QR_EXPIRED".equalsIgnoreCase(out.errorCode)) {
                out.errorMessage = "二维码已过期，请刷新电脑端二维码后重试";
            } else {
                out.errorMessage = httpStatus > 0 ? ("扫码校验失败 (HTTP " + httpStatus + ")") : "网络异常，扫码校验失败";
            }
        }
        return out;
    }

    public static QrConfirmResult parseConfirmResult(int httpStatus, String rawBody) {
        QrConfirmResult out = new QrConfirmResult();
        out.httpStatus = httpStatus;
        boolean httpOk = httpStatus >= 200 && httpStatus < 300;
        try {
            JSONObject obj = new JSONObject(rawBody != null ? rawBody : "");
            out.ok = httpOk && obj.optBoolean("ok", true);
            out.status = obj.optString("status", "");
            out.role = obj.optString("role", "");
            out.errorCode = obj.optString("code", "");
            out.errorMessage = obj.optString("error", obj.optString("message", ""));
        } catch (Exception ignored) {
            out.ok = false;
        }
        if (!out.ok && out.errorMessage.isEmpty()) {
            if (httpStatus == 403 || "QR_ACTOR_MISMATCH".equalsIgnoreCase(out.errorCode)) {
                out.errorMessage = "当前账号与扫码身份不一致，授权已拒绝";
            } else if (httpStatus == 409 || "QR_NOT_SCANNED".equalsIgnoreCase(out.errorCode)) {
                out.errorMessage = "二维码状态异常，请重新扫码";
            } else if (httpStatus == 410 || "QR_EXPIRED".equalsIgnoreCase(out.errorCode)) {
                out.errorMessage = "二维码已过期，请刷新电脑端二维码后重试";
            } else {
                out.errorMessage = httpStatus > 0 ? ("授权确认失败 (HTTP " + httpStatus + ")") : "网络异常，授权确认失败";
            }
        }
        return out;
    }
}
