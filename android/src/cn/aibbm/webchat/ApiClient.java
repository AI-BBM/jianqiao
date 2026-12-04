package cn.aibbm.webchat;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ApiClient {
    private static final String PREFS_NAME = "jianqiao_native_prefs";
    private static final String KEY_COOKIE_HEADER = "cookie_header";
    private static final String KEY_PINNED_ROOMS = "pinned_rooms";
    private static final String USER_AGENT = "WebChatAndroid/2.0";

    private ApiClient() {}

    public static final class HttpResult {
        public final int code;
        public final String body;

        public HttpResult(int code, String body) {
            this.code = code;
            this.body = body != null ? body : "";
        }

        public boolean isOk() {
            return code >= 200 && code < 300;
        }

        public String optErrorMessage(String fallback) {
            try {
                JSONObject obj = new JSONObject(body);
                String err = obj.optString("error", obj.optString("message", ""));
                if (!err.isEmpty()) return err;
            } catch (Exception ignored) {}
            return fallback + " (HTTP " + code + ")";
        }
    }

    public static void restoreCookiesFromPrefs(Context ctx) {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            String current = cm.getCookie(AppState.BASE_URL);
            if (current != null && !current.trim().isEmpty()) {
                return;
            }
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String saved = sp.getString(KEY_COOKIE_HEADER, "");
            if (saved != null && !saved.trim().isEmpty()) {
                for (String part : saved.split(";")) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        cm.setCookie(AppState.BASE_URL, trimmed + "; Path=/");
                    }
                }
                cm.flush();
            }
        } catch (Exception ignored) {}
    }

    private static void syncCookiesFromConnection(Context ctx, HttpURLConnection conn) {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            Map<String, List<String>> headers = conn.getHeaderFields();
            if (headers != null) {
                for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                    if (entry.getKey() != null && "Set-Cookie".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null) {
                        for (String setCookie : entry.getValue()) {
                            cm.setCookie(AppState.BASE_URL, setCookie);
                        }
                    }
                }
                cm.flush();
            }
            String merged = cm.getCookie(AppState.BASE_URL);
            if (merged != null) {
                ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_COOKIE_HEADER, merged)
                        .apply();
            }
        } catch (Exception ignored) {}
    }

    public static void clearSession(Context ctx) {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Exception ignored) {}
        ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_COOKIE_HEADER)
                .apply();
    }

    public static String getCookieHeader(Context ctx) {
        restoreCookiesFromPrefs(ctx);
        String c = CookieManager.getInstance().getCookie(AppState.BASE_URL);
        if (c != null && !c.trim().isEmpty()) return c;
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_COOKIE_HEADER, "");
    }

    public static Set<String> getPinnedRoomTokens(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> raw = sp.getStringSet(KEY_PINNED_ROOMS, null);
        return raw != null ? new HashSet<>(raw) : new HashSet<>();
    }

    public static boolean togglePinnedRoom(Context ctx, String roomToken) {
        if (roomToken == null || roomToken.isEmpty()) return false;
        Set<String> set = getPinnedRoomTokens(ctx);
        boolean nowPinned;
        if (set.contains(roomToken)) {
            set.remove(roomToken);
            nowPinned = false;
        } else {
            set.add(roomToken);
            nowPinned = true;
        }
        ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_PINNED_ROOMS, set)
                .apply();
        return nowPinned;
    }

    public static Models.AuthState fetchAuthState(Context ctx) {
        Models.AuthState state = new Models.AuthState();
        String cookies = getCookieHeader(ctx);
        if (cookies == null || cookies.trim().isEmpty()) {
            return state;
        }

        if (cookies.contains("webchat_admin_session=")) {
            HttpResult res = requestJson(ctx, "GET", AppState.BASE_URL + "/api/admin/me", null);
            if (res.isOk()) {
                try {
                    JSONObject obj = new JSONObject(res.body);
                    if (obj.optBoolean("authenticated", false)) {
                        state.authenticated = true;
                        state.isAdmin = true;
                        state.staffName = obj.optString("staff_name", "");
                        return state;
                    }
                } catch (Exception ignored) {}
            }
        }

        if (cookies.contains("webchat_user_session=")) {
            HttpResult res = requestJson(ctx, "GET", AppState.BASE_URL + "/api/users/me", null);
            if (res.isOk()) {
                try {
                    JSONObject obj = new JSONObject(res.body);
                    if (obj.optBoolean("authenticated", false)) {
                        state.authenticated = true;
                        state.isAdmin = false;
                        JSONObject user = obj.optJSONObject("user");
                        if (user != null) {
                            state.userId = user.optString("user_id", "");
                            state.phone = user.optString("phone", "");
                            state.nickname = user.optString("nickname", "");
                        }
                        JSONArray rooms = obj.optJSONArray("rooms");
                        if (rooms != null) {
                            state.userRooms.addAll(Models.parseRoomsArray(rooms));
                        }
                        return state;
                    }
                } catch (Exception ignored) {}
            }
        }

        return state;
    }

    public static HttpResult adminLogin(Context ctx, String staffName, String password) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("staff_name", staffName != null ? staffName.trim() : "");
        payload.put("password", password != null ? password : "");
        return requestJson(ctx, "POST", AppState.BASE_URL + "/api/admin/login", payload.toString());
    }

    public static HttpResult userIdentify(Context ctx, String phone, String nickname) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("phone", phone != null ? phone.trim() : "");
        payload.put("nickname", nickname != null ? nickname.trim() : "");
        payload.put("current_room_token", "");
        payload.put("local_tokens", new JSONArray());
        return requestJson(ctx, "POST", AppState.BASE_URL + "/api/users/identify", payload.toString());
    }

    public static void logout(Context ctx, boolean isAdmin) {
        try {
            String path = isAdmin ? "/api/admin/logout" : "/api/users/logout";
            requestJson(ctx, "POST", AppState.BASE_URL + path, "{}");
        } catch (Exception ignored) {}
        clearSession(ctx);
    }

    public static List<Models.RoomInfo> fetchRooms(Context ctx, boolean isAdmin) throws Exception {
        if (isAdmin) {
            HttpResult res = requestJson(ctx, "GET", AppState.BASE_URL + "/api/admin/rooms?include_archived=0", null);
            if (!res.isOk()) {
                throw new IOException(res.optErrorMessage("获取会话列表失败"));
            }
            String trimmed = res.body.trim();
            if (trimmed.startsWith("[")) {
                return Models.parseRoomsArray(new JSONArray(trimmed));
            }
            JSONObject obj = new JSONObject(trimmed);
            JSONArray arr = obj.optJSONArray("rooms");
            if (arr == null) arr = obj.optJSONArray("items");
            return Models.parseRoomsArray(arr);
        } else {
            HttpResult res = requestJson(ctx, "GET", AppState.BASE_URL + "/api/users/me", null);
            if (!res.isOk()) {
                throw new IOException(res.optErrorMessage("获取会话列表失败"));
            }
            JSONObject obj = new JSONObject(res.body);
            return Models.parseRoomsArray(obj.optJSONArray("rooms"));
        }
    }

    public static void markRoomRead(Context ctx, boolean isAdmin, String roomToken, long lastReadMsgId) {
        if (roomToken == null || roomToken.isEmpty()) return;
        try {
            JSONObject payload = new JSONObject();
            payload.put("room_token", roomToken);
            if (lastReadMsgId > 0) {
                payload.put("last_read_msg_id", lastReadMsgId);
            }
            String path = isAdmin ? "/api/admin/rooms/read" : "/api/users/rooms/read";
            requestJson(ctx, "POST", AppState.BASE_URL + path, payload.toString());
        } catch (Exception ignored) {}
    }

    public static Models.RoomInfo fetchRoomInfo(Context ctx, String roomToken) throws Exception {
        HttpResult res = requestJson(ctx, "GET", AppState.BASE_URL + "/api/rooms/" + Uri.encode(roomToken), null);
        if (!res.isOk()) {
            throw new IOException(res.optErrorMessage("获取房间信息失败"));
        }
        JSONObject obj = new JSONObject(res.body);
        if (obj.has("room") && obj.optJSONObject("room") != null) {
            obj = obj.optJSONObject("room");
        }
        return Models.parseRoomJson(obj);
    }

    public static List<Models.ChatMessage> fetchMessages(Context ctx, String roomToken, int limit, long beforeId, long afterId) throws Exception {
        StringBuilder url = new StringBuilder(AppState.BASE_URL)
                .append("/api/rooms/").append(Uri.encode(roomToken))
                .append("/messages?limit=").append(limit);
        if (beforeId > 0) url.append("&before_id=").append(beforeId);
        if (afterId > 0) url.append("&after_id=").append(afterId);

        HttpResult res = requestJson(ctx, "GET", url.toString(), null);
        if (!res.isOk()) {
            throw new IOException(res.optErrorMessage("加载消息失败"));
        }
        String trimmed = res.body.trim();
        JSONArray arr;
        if (trimmed.startsWith("[")) {
            arr = new JSONArray(trimmed);
        } else {
            JSONObject obj = new JSONObject(trimmed);
            arr = obj.optJSONArray("messages");
            if (arr == null) arr = obj.optJSONArray("items");
        }
        List<Models.ChatMessage> list = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item != null) {
                    list.add(Models.parseMessageJson(item, roomToken));
                }
            }
        }
        Collections.sort(list, (a, b) -> Long.compare(a.id, b.id));
        return list;
    }

    public static Models.ChatMessage sendTextMessage(Context ctx, String roomToken, String content, boolean asStaff) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("content", content);
        if (asStaff) {
            payload.put("as_staff", true);
        }
        HttpResult res = requestJson(ctx, "POST", AppState.BASE_URL + "/api/rooms/" + Uri.encode(roomToken) + "/messages", payload.toString());
        if (!res.isOk()) {
            throw new IOException(res.optErrorMessage("发送消息失败"));
        }
        return parseSentMessage(res.body, roomToken);
    }

    public static Models.ChatMessage sendFileMessage(Context ctx, String roomToken, String fileName, String mimeType, byte[] data, boolean asStaff) throws Exception {
        String boundary = "----JianqiaoBoundary" + UUID.randomUUID().toString().replace("-", "");
        String urlStr = AppState.BASE_URL + "/api/rooms/" + Uri.encode(roomToken) + "/messages";
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            String cookies = getCookieHeader(ctx);
            if (cookies != null && !cookies.isEmpty()) {
                conn.setRequestProperty("Cookie", cookies);
            }

            try (DataOutputStream out = new DataOutputStream(conn.getOutputStream())) {
                if (asStaff) {
                    out.writeBytes("--" + boundary + "\r\n");
                    out.writeBytes("Content-Disposition: form-data; name=\"as_staff\"\r\n\r\n");
                    out.writeBytes("true\r\n");
                }
                String safeName = (fileName != null && !fileName.isEmpty()) ? fileName.replace("\"", "_") : "attachment.bin";
                String safeMime = (mimeType != null && !mimeType.isEmpty()) ? mimeType : "application/octet-stream";
                out.writeBytes("--" + boundary + "\r\n");
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"");
                out.write(safeName.getBytes(StandardCharsets.UTF_8));
                out.writeBytes("\"\r\n");
                out.writeBytes("Content-Type: " + safeMime + "\r\n\r\n");
                out.write(data);
                out.writeBytes("\r\n--" + boundary + "--\r\n");
                out.flush();
            }

            syncCookiesFromConnection(ctx, conn);
            int code = conn.getResponseCode();
            String body = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            HttpResult res = new HttpResult(code, body);
            if (!res.isOk()) {
                throw new IOException(res.optErrorMessage("发送附件失败"));
            }
            return parseSentMessage(res.body, roomToken);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static byte[] fetchBytes(Context ctx, String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            String cookies = getCookieHeader(ctx);
            if (cookies != null && !cookies.isEmpty()) {
                conn.setRequestProperty("Cookie", cookies);
            }
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                }
                return bos.toByteArray();
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Models.ChatMessage parseSentMessage(String body, String roomToken) {
        try {
            JSONObject obj = new JSONObject(body);
            if (obj.has("message") && obj.optJSONObject("message") != null) {
                obj = obj.optJSONObject("message");
            }
            return Models.parseMessageJson(obj, roomToken);
        } catch (Exception e) {
            return null;
        }
    }

    private static HttpResult requestJson(Context ctx, String method, String urlStr, String jsonBody) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", USER_AGENT);

            String cookies = getCookieHeader(ctx);
            if (cookies != null && !cookies.isEmpty()) {
                conn.setRequestProperty("Cookie", cookies);
            }

            if (jsonBody != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                    out.flush();
                }
            }

            syncCookiesFromConnection(ctx, conn);
            int code = conn.getResponseCode();
            String body = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            return new HttpResult(code, body);
        } catch (Exception e) {
            return new HttpResult(0, "{\"error\":\"" + e.getMessage() + "\"}");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readStream(InputStream in) {
        if (in == null) return "";
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
