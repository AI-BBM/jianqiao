package cn.aibbm.jianqiao;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ApiClient {
    public static final String COOKIE_ADMIN_SESSION = "webchat_admin_session";
    public static final String COOKIE_USER_SESSION = "webchat_user_session";
    public static final String HEADER_ADMIN_SESSION = "X-Admin-Session";
    public static final String HEADER_USER_SESSION = "X-User-Session";

    private static final String PREFS_NAME = "jianqiao_native_prefs";
    private static final String KEY_COOKIE_HEADER = "cookie_header";
    private static final String KEY_ADMIN_SESSION = "admin_session_token";
    private static final String KEY_USER_SESSION = "user_session_token";
    private static final String KEY_USER_PHONE_MASKED = "user_phone_masked";
    private static final String KEY_USER_NICKNAME = "user_nickname";
    private static final String KEY_CACHED_AUTH_VALID = "cached_auth_valid_v1";
    private static final String KEY_CACHED_AUTH_IS_ADMIN = "cached_auth_is_admin_v1";
    private static final String KEY_CACHED_AUTH_STAFF_NAME = "cached_auth_staff_name_v1";
    private static final String KEY_CACHED_AUTH_USER_ID = "cached_auth_user_id_v1";
    private static final String KEY_CACHED_AUTH_NICKNAME = "cached_auth_nickname_v1";
    private static final String KEY_CACHED_AUTH_PHONE_MASKED = "cached_auth_phone_masked_v1";
    private static final String KEY_CACHED_AUTH_NEED_NICKNAME = "cached_auth_need_nickname_v1";
    private static final String KEY_PINNED_ROOMS = "pinned_rooms";
    private static final String KEY_PINNED_ROOMS_ORDERED = "pinned_rooms_ordered_v2";
    private static final String USER_AGENT = "WebChatAndroid/2.0";
    private static final int TEXT_SEND_CONNECT_TIMEOUT_MS = 8000;
    private static final int TEXT_SEND_READ_TIMEOUT_MS = 12000;
    private static final int AUTH_CHECK_CONNECT_TIMEOUT_MS = 6000;
    private static final int AUTH_CHECK_READ_TIMEOUT_MS = 8000;

    public static final class AuthFetchResult {
        public final Models.AuthState state;
        public final LocalSyncPolicy.AuthBootDecision decision;

        public AuthFetchResult(Models.AuthState state, LocalSyncPolicy.AuthBootDecision decision) {
            this.state = state != null ? state : new Models.AuthState();
            this.decision = decision != null ? decision : LocalSyncPolicy.AuthBootDecision.UNAUTHENTICATED;
        }
    }

    public static final class AuthExpiredException extends IOException {
        public AuthExpiredException(String msg) {
            super(msg);
        }
    }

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

    public static String extractCookieValue(String rawHeader, String cookieName) {
        if (rawHeader == null || cookieName == null || cookieName.isEmpty()) return "";
        String[] parts = rawHeader.split(";");
        for (String part : parts) {
            String trimmed = part.trim();
            int eq = trimmed.indexOf('=');
            if (eq <= 0) continue;
            String k = trimmed.substring(0, eq).trim();
            if (cookieName.equals(k)) {
                return trimmed.substring(eq + 1).trim();
            }
        }
        return "";
    }

    public static boolean isCookieExpiredOrDeleted(String setCookieHeader, String cookieName) {
        if (setCookieHeader == null || cookieName == null || cookieName.isEmpty()) return false;
        String[] parts = setCookieHeader.split(";");
        if (parts.length == 0) return false;
        String first = parts[0].trim();
        int eq = first.indexOf('=');
        if (eq <= 0) return false;
        String name = first.substring(0, eq).trim();
        if (!cookieName.equals(name)) return false;
        String val = first.substring(eq + 1).trim();
        if (val.isEmpty()) return true;
        for (int i = 1; i < parts.length; i++) {
            String attr = parts[i].trim().toLowerCase(java.util.Locale.ROOT);
            if (attr.startsWith("max-age=")) {
                String num = attr.substring(8).trim();
                try {
                    if (Long.parseLong(num) <= 0L) return true;
                } catch (Exception ignored) {}
            }
        }
        return false;
    }

    public static String buildCookieHeader(String existingCookies, String adminToken, String userToken) {
        List<String> pairs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (adminToken != null && !adminToken.trim().isEmpty()) {
            pairs.add(COOKIE_ADMIN_SESSION + "=" + adminToken.trim());
            seen.add(COOKIE_ADMIN_SESSION);
        }
        if (userToken != null && !userToken.trim().isEmpty()) {
            pairs.add(COOKIE_USER_SESSION + "=" + userToken.trim());
            seen.add(COOKIE_USER_SESSION);
        }
        if (existingCookies != null && !existingCookies.trim().isEmpty()) {
            for (String part : existingCookies.split(";")) {
                String trimmed = part.trim();
                int eq = trimmed.indexOf('=');
                if (eq <= 0) continue;
                String k = trimmed.substring(0, eq).trim();
                if ((COOKIE_ADMIN_SESSION.equals(k) || COOKIE_USER_SESSION.equals(k)) && seen.contains(k)) {
                    continue;
                }
                if (!seen.contains(k)) {
                    pairs.add(trimmed);
                    seen.add(k);
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pairs.size(); i++) {
            if (i > 0) sb.append("; ");
            sb.append(pairs.get(i));
        }
        return sb.toString();
    }

    public static void restoreCookiesFromPrefs(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedAdmin = sp.getString(KEY_ADMIN_SESSION, "");
        String savedUser = sp.getString(KEY_USER_SESSION, "");
        String savedHeader = sp.getString(KEY_COOKIE_HEADER, "");

        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            String current = cm.getCookie(AppState.BASE_URL);
            // Migrate session tokens from legacy CookieManager if prefs do not have them yet
            if (current != null && !current.trim().isEmpty()) {
                SharedPreferences.Editor ed = null;
                if (savedAdmin.isEmpty()) {
                    String fromCm = extractCookieValue(current, COOKIE_ADMIN_SESSION);
                    if (!fromCm.isEmpty()) {
                        savedAdmin = fromCm;
                        ed = sp.edit().putString(KEY_ADMIN_SESSION, savedAdmin);
                    }
                }
                if (savedUser.isEmpty()) {
                    String fromCm = extractCookieValue(current, COOKIE_USER_SESSION);
                    if (!fromCm.isEmpty()) {
                        savedUser = fromCm;
                        if (ed == null) ed = sp.edit();
                        ed.putString(KEY_USER_SESSION, savedUser);
                    }
                }
                if (ed != null) ed.apply();
                return;
            }
            String toRestore = buildCookieHeader(savedHeader, savedAdmin, savedUser);
            if (!toRestore.isEmpty()) {
                for (String part : toRestore.split(";")) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        cm.setCookie(AppState.BASE_URL, trimmed + "; Path=/");
                    }
                }
                cm.flush();
            }
        } catch (Exception ignored) {}
    }

    public static void flushCookies() {
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {}
    }

    private static void syncCookiesFromConnection(Context ctx, HttpURLConnection conn) {
        if (ctx == null || conn == null) return;
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String adminToken = sp.getString(KEY_ADMIN_SESSION, "");
        String userToken = sp.getString(KEY_USER_SESSION, "");
        boolean tokenChanged = false;

        Map<String, List<String>> headers = conn.getHeaderFields();
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey() != null && "Set-Cookie".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null) {
                    for (String setCookie : entry.getValue()) {
                        if (isCookieExpiredOrDeleted(setCookie, COOKIE_ADMIN_SESSION)) {
                            adminToken = "";
                            tokenChanged = true;
                        } else {
                            String av = extractCookieValue(setCookie, COOKIE_ADMIN_SESSION);
                            if (!av.isEmpty()) {
                                adminToken = av;
                                tokenChanged = true;
                            }
                        }
                        if (isCookieExpiredOrDeleted(setCookie, COOKIE_USER_SESSION)) {
                            userToken = "";
                            tokenChanged = true;
                        } else {
                            String uv = extractCookieValue(setCookie, COOKIE_USER_SESSION);
                            if (!uv.isEmpty()) {
                                userToken = uv;
                                tokenChanged = true;
                            }
                        }
                        try {
                            CookieManager cm = CookieManager.getInstance();
                            cm.setAcceptCookie(true);
                            cm.setCookie(AppState.BASE_URL, setCookie);
                        } catch (Exception ignored) {}
                    }
                }
            }
        }

        String merged = "";
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.flush();
            String cmCookie = cm.getCookie(AppState.BASE_URL);
            if (cmCookie != null) merged = cmCookie;
        } catch (Exception ignored) {}

        String finalHeader = buildCookieHeader(merged, adminToken, userToken);
        SharedPreferences.Editor ed = sp.edit();
        if (tokenChanged) {
            ed.putString(KEY_ADMIN_SESSION, adminToken);
            ed.putString(KEY_USER_SESSION, userToken);
        }
        if (!finalHeader.isEmpty() || tokenChanged) {
            ed.putString(KEY_COOKIE_HEADER, finalHeader);
        }
        ed.apply();
    }

    private static void clearRoleSession(Context ctx, boolean clearAdmin) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String key = clearAdmin ? KEY_ADMIN_SESSION : KEY_USER_SESSION;
        String cookieName = clearAdmin ? COOKIE_ADMIN_SESSION : COOKIE_USER_SESSION;
        String adminTok = clearAdmin ? "" : sp.getString(KEY_ADMIN_SESSION, "");
        String userTok = clearAdmin ? sp.getString(KEY_USER_SESSION, "") : "";
        sp.edit()
                .remove(key)
                .putString(KEY_COOKIE_HEADER, buildCookieHeader("", adminTok, userTok))
                .apply();
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setCookie(AppState.BASE_URL, cookieName + "=; Path=/; Max-Age=0");
            cm.flush();
        } catch (Exception ignored) {}
    }

    public static void persistSessionToken(Context ctx, boolean isAdmin, String sessionToken) {
        if (ctx == null || sessionToken == null || sessionToken.trim().isEmpty()) return;
        String clean = sessionToken.trim();
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String adminTok = isAdmin ? clean : sp.getString(KEY_ADMIN_SESSION, "");
        String userTok = isAdmin ? sp.getString(KEY_USER_SESSION, "") : clean;
        String cookieName = isAdmin ? COOKIE_ADMIN_SESSION : COOKIE_USER_SESSION;
        sp.edit()
                .putString(isAdmin ? KEY_ADMIN_SESSION : KEY_USER_SESSION, clean)
                .putString(KEY_COOKIE_HEADER, buildCookieHeader(sp.getString(KEY_COOKIE_HEADER, ""), adminTok, userTok))
                .apply();
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setCookie(AppState.BASE_URL, cookieName + "=" + clean + "; Path=/");
            cm.flush();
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
                .remove(KEY_ADMIN_SESSION)
                .remove(KEY_USER_SESSION)
                .remove(KEY_USER_PHONE_MASKED)
                .remove(KEY_USER_NICKNAME)
                .remove(KEY_CACHED_AUTH_VALID)
                .remove(KEY_CACHED_AUTH_IS_ADMIN)
                .remove(KEY_CACHED_AUTH_STAFF_NAME)
                .remove(KEY_CACHED_AUTH_USER_ID)
                .remove(KEY_CACHED_AUTH_NICKNAME)
                .remove(KEY_CACHED_AUTH_PHONE_MASKED)
                .remove(KEY_CACHED_AUTH_NEED_NICKNAME)
                .apply();
    }

    public static void saveCachedAuthIdentity(Context ctx, Models.AuthState state) {
        if (ctx == null || state == null || !state.authenticated) return;
        ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CACHED_AUTH_VALID, true)
                .putBoolean(KEY_CACHED_AUTH_IS_ADMIN, state.isAdmin)
                .putString(KEY_CACHED_AUTH_STAFF_NAME, state.staffName != null ? state.staffName : "")
                .putString(KEY_CACHED_AUTH_USER_ID, state.userId != null ? state.userId : "")
                .putString(KEY_CACHED_AUTH_NICKNAME, state.nickname != null ? state.nickname : "")
                .putString(KEY_CACHED_AUTH_PHONE_MASKED, state.phoneMasked != null ? state.phoneMasked : "")
                .putBoolean(KEY_CACHED_AUTH_NEED_NICKNAME, state.needNickname)
                .apply();
    }

    public static Models.AuthState loadCachedAuthIdentity(Context ctx) {
        if (ctx == null || !hasAnySession(ctx)) return null;
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!sp.getBoolean(KEY_CACHED_AUTH_VALID, false)) {
            return null;
        }
        Models.AuthState st = new Models.AuthState();
        st.authenticated = true;
        st.offlineCached = true;
        st.isAdmin = sp.getBoolean(KEY_CACHED_AUTH_IS_ADMIN, false);
        st.staffName = sp.getString(KEY_CACHED_AUTH_STAFF_NAME, "");
        st.userId = sp.getString(KEY_CACHED_AUTH_USER_ID, "");
        st.nickname = sp.getString(KEY_CACHED_AUTH_NICKNAME, "");
        st.phoneMasked = sp.getString(KEY_CACHED_AUTH_PHONE_MASKED, "");
        st.needNickname = sp.getBoolean(KEY_CACHED_AUTH_NEED_NICKNAME, false);
        return st;
    }

    public static String getAdminSessionToken(Context ctx) {
        restoreCookiesFromPrefs(ctx);
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String tok = sp.getString(KEY_ADMIN_SESSION, "");
        if (tok != null && !tok.trim().isEmpty()) return tok.trim();
        try {
            String cm = CookieManager.getInstance().getCookie(AppState.BASE_URL);
            tok = extractCookieValue(cm, COOKIE_ADMIN_SESSION);
            if (!tok.isEmpty()) return tok;
        } catch (Exception ignored) {}
        return extractCookieValue(sp.getString(KEY_COOKIE_HEADER, ""), COOKIE_ADMIN_SESSION);
    }

    public static String getUserSessionToken(Context ctx) {
        restoreCookiesFromPrefs(ctx);
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String tok = sp.getString(KEY_USER_SESSION, "");
        if (tok != null && !tok.trim().isEmpty()) return tok.trim();
        try {
            String cm = CookieManager.getInstance().getCookie(AppState.BASE_URL);
            tok = extractCookieValue(cm, COOKIE_USER_SESSION);
            if (!tok.isEmpty()) return tok;
        } catch (Exception ignored) {}
        return extractCookieValue(sp.getString(KEY_COOKIE_HEADER, ""), COOKIE_USER_SESSION);
    }

    public static boolean hasAnySession(Context ctx) {
        if (!getAdminSessionToken(ctx).isEmpty() || !getUserSessionToken(ctx).isEmpty()) {
            return true;
        }
        String c = getCookieHeader(ctx);
        return c != null && !c.trim().isEmpty();
    }

    public static String getCookieHeader(Context ctx) {
        restoreCookiesFromPrefs(ctx);
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String adminTok = sp.getString(KEY_ADMIN_SESSION, "");
        String userTok = sp.getString(KEY_USER_SESSION, "");
        String cmCookie = "";
        try {
            String c = CookieManager.getInstance().getCookie(AppState.BASE_URL);
            if (c != null) cmCookie = c;
        } catch (Exception ignored) {}
        String base = !cmCookie.trim().isEmpty() ? cmCookie : sp.getString(KEY_COOKIE_HEADER, "");
        return buildCookieHeader(base, adminTok, userTok);
    }

    public static Map<String, String> buildAuthHeadersMap(Context ctx) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(RoomMembersHelper.CLIENT_TYPE_HEADER, RoomMembersHelper.CLIENT_TYPE_ANDROID);
        if (ctx == null) return headers;
        String cookies = getCookieHeader(ctx);
        if (cookies != null && !cookies.isEmpty()) {
            headers.put("Cookie", cookies);
        }
        String adminTok = getAdminSessionToken(ctx);
        if (!adminTok.isEmpty()) {
            headers.put(HEADER_ADMIN_SESSION, adminTok);
        }
        String userTok = getUserSessionToken(ctx);
        if (!userTok.isEmpty()) {
            headers.put(HEADER_USER_SESSION, userTok);
            if (adminTok.isEmpty()) {
                headers.put("Authorization", "Bearer " + userTok);
            }
        }
        return headers;
    }

    public static void applyAuthHeaders(Context ctx, HttpURLConnection conn) {
        if (conn == null) return;
        applyHeadersMap(conn, buildAuthHeadersMap(ctx));
    }

    private static void applyHeadersMap(HttpURLConnection conn, Map<String, String> headers) {
        if (conn == null || headers == null || headers.isEmpty()) return;
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String k = entry.getKey();
            String v = entry.getValue();
            if (k != null && !k.trim().isEmpty() && v != null) {
                conn.setRequestProperty(k.trim(), v);
            }
        }
    }

    public static List<String> getPinnedRoomOrder(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String orderedJson = sp.getString(KEY_PINNED_ROOMS_ORDERED, "");
        Set<String> legacy = sp.getStringSet(KEY_PINNED_ROOMS, null);
        List<String> order = RoomListSortHelper.deserializePinOrderJson(orderedJson, legacy);
        if ((orderedJson == null || orderedJson.trim().isEmpty()) && !order.isEmpty()) {
            sp.edit()
                    .putString(KEY_PINNED_ROOMS_ORDERED, RoomListSortHelper.serializePinOrderJson(order))
                    .apply();
        }
        return order;
    }

    public static Set<String> getPinnedRoomTokens(Context ctx) {
        return new HashSet<>(getPinnedRoomOrder(ctx));
    }

    public static boolean togglePinnedRoom(Context ctx, String roomToken) {
        if (roomToken == null || roomToken.trim().isEmpty()) return false;
        List<String> current = getPinnedRoomOrder(ctx);
        RoomListSortHelper.TogglePinResult res = RoomListSortHelper.togglePin(current, roomToken);
        List<String> nextOrder = res.getOrder();
        ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PINNED_ROOMS_ORDERED, RoomListSortHelper.serializePinOrderJson(nextOrder))
                .putStringSet(KEY_PINNED_ROOMS, new HashSet<>(nextOrder))
                .apply();
        return res.getPinned();
    }

    public static Models.AuthState fetchAuthState(Context ctx) {
        return fetchAuthStateDetailed(ctx).state;
    }

    public static AuthFetchResult fetchAuthStateDetailed(Context ctx) {
        Models.AuthState state = new Models.AuthState();
        String adminTok = getAdminSessionToken(ctx);
        String userTok = getUserSessionToken(ctx);
        if (adminTok.isEmpty() && userTok.isEmpty()) {
            return new AuthFetchResult(state, LocalSyncPolicy.AuthBootDecision.UNAUTHENTICATED);
        }

        int lastHttpCode = 0;

        if (!adminTok.isEmpty()) {
            HttpResult res = requestJson(
                    ctx,
                    "GET",
                    AppState.BASE_URL + "/api/admin/me",
                    null,
                    AUTH_CHECK_CONNECT_TIMEOUT_MS,
                    AUTH_CHECK_READ_TIMEOUT_MS
            );
            lastHttpCode = res.code;
            if (res.isOk()) {
                try {
                    JSONObject obj = new JSONObject(res.body);
                    if (obj.optBoolean("authenticated", false)) {
                        state.authenticated = true;
                        state.offlineCached = false;
                        state.isAdmin = true;
                        state.staffName = obj.optString("staff_name", "");
                        saveCachedAuthIdentity(ctx, state);
                        return new AuthFetchResult(state, LocalSyncPolicy.AuthBootDecision.ONLINE_OK);
                    }
                } catch (Exception ignored) {
                    // Non-JSON 200 (e.g. Wi-Fi captive portal HTML) must not be treated as 401 expiry
                    lastHttpCode = 0;
                }
            }
        }

        if (!userTok.isEmpty()) {
            HttpResult res = requestJson(
                    ctx,
                    "GET",
                    AppState.BASE_URL + "/api/users/me",
                    null,
                    AUTH_CHECK_CONNECT_TIMEOUT_MS,
                    AUTH_CHECK_READ_TIMEOUT_MS
            );
            lastHttpCode = res.code;
            if (res.isOk()) {
                try {
                    JSONObject obj = new JSONObject(res.body);
                    if (obj.optBoolean("authenticated", false)) {
                        state.authenticated = true;
                        state.offlineCached = false;
                        state.isAdmin = false;
                        state.needNickname = obj.optBoolean("need_nickname", false);
                        JSONObject user = obj.optJSONObject("user");
                        if (user != null) {
                            state.userId = user.optString("user_id", "");
                            state.phone = user.optString("phone", "");
                            state.phoneMasked = user.optString("phone_masked", "");
                            state.nickname = user.optString("nickname", "");
                        }
                        JSONArray rooms = obj.optJSONArray("rooms");
                        if (rooms != null) {
                            state.userRooms.addAll(Models.parseRoomsArray(rooms));
                        }
                        saveCachedAuthIdentity(ctx, state);
                        return new AuthFetchResult(state, LocalSyncPolicy.AuthBootDecision.ONLINE_OK);
                    }
                } catch (Exception ignored) {
                    // Non-JSON 200 (e.g. Wi-Fi captive portal HTML) must not be treated as 401 expiry
                    lastHttpCode = 0;
                }
            }
        }

        Models.AuthState cached = loadCachedAuthIdentity(ctx);
        LocalSyncPolicy.AuthBootDecision decision = LocalSyncPolicy.resolveAuthBootDecision(
                true,
                lastHttpCode,
                false,
                cached != null
        );
        if (decision == LocalSyncPolicy.AuthBootDecision.OFFLINE_CACHE_OK && cached != null) {
            cached.offlineCached = true;
            return new AuthFetchResult(cached, decision);
        }
        return new AuthFetchResult(state, decision);
    }

    public static HttpResult adminLogin(Context ctx, String staffName, String password) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("staff_name", staffName != null ? staffName.trim() : "");
        payload.put("password", password != null ? password : "");
        HttpResult res = requestJson(ctx, "POST", AppState.BASE_URL + "/api/admin/login", payload.toString());
        if (res.isOk()) {
            clearRoleSession(ctx, false);
            String tok = Models.extractSessionToken(res.body);
            if (!tok.isEmpty()) {
                persistSessionToken(ctx, true, tok);
            }
        }
        return res;
    }

    public static Models.SmsSendResult sendUserSmsCode(Context ctx, String phone) throws Exception {
        return sendUserSmsCode(ctx, phone, "");
    }

    public static Models.SmsSendResult sendUserSmsCode(Context ctx, String phone, String roomUrlOrToken) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("phone", phone != null ? phone.trim() : "");
        String rawInvite = roomUrlOrToken != null ? roomUrlOrToken.trim() : "";
        if (!rawInvite.isEmpty()) {
            String extractedToken = LoginOnboardingPolicy.extractRoomTokenFromInput(rawInvite);
            if (LoginOnboardingPolicy.isFullRoomUrl(rawInvite)) {
                payload.put("room_url", rawInvite);
            }
            if (!extractedToken.isEmpty()) {
                payload.put("room_token", extractedToken);
            } else if (!LoginOnboardingPolicy.isFullRoomUrl(rawInvite)) {
                payload.put("room_url", rawInvite);
            }
        }
        HttpResult res = requestJson(ctx, "POST", AppState.BASE_URL + "/api/users/sms/send", payload.toString());
        return Models.parseSmsSendResult(res.code, res.body);
    }

    public static Models.SmsLoginResult userSmsLogin(Context ctx, String phone, String code, String nickname) throws Exception {
        return userSmsLogin(ctx, phone, code, nickname, "");
    }

    public static Models.SmsLoginResult userSmsLogin(
            Context ctx,
            String phone,
            String code,
            String nickname,
            String roomUrlOrToken
    ) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("phone", phone != null ? phone.trim() : "");
        payload.put("code", code != null ? code.trim() : "");
        payload.put("nickname", nickname != null ? nickname.trim() : "");
        String rawInvite = roomUrlOrToken != null ? roomUrlOrToken.trim() : "";
        String extractedToken = LoginOnboardingPolicy.extractRoomTokenFromInput(rawInvite);
        payload.put("current_room_token", extractedToken);
        if (!rawInvite.isEmpty()) {
            if (LoginOnboardingPolicy.isFullRoomUrl(rawInvite)) {
                payload.put("room_url", rawInvite);
            }
            if (!extractedToken.isEmpty()) {
                payload.put("room_token", extractedToken);
            } else if (!LoginOnboardingPolicy.isFullRoomUrl(rawInvite)) {
                payload.put("room_url", rawInvite);
            }
        }
        payload.put("local_tokens", new JSONArray());
        HttpResult res = requestJson(ctx, "POST", AppState.BASE_URL + "/api/users/sms/login", payload.toString());
        Models.SmsLoginResult parsed = Models.parseSmsLoginResult(res.code, res.body);
        if (parsed.ok) {
            if (parsed.isAdminRole()) {
                clearRoleSession(ctx, false);
                if (!parsed.sessionToken.isEmpty()) {
                    persistSessionToken(ctx, true, parsed.sessionToken);
                }
                ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .remove(KEY_USER_PHONE_MASKED)
                        .remove(KEY_USER_NICKNAME)
                        .apply();
            } else {
                clearRoleSession(ctx, true);
                if (!parsed.sessionToken.isEmpty()) {
                    persistSessionToken(ctx, false, parsed.sessionToken);
                }
                ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_USER_PHONE_MASKED, parsed.authState.phoneMasked)
                        .putString(KEY_USER_NICKNAME, parsed.authState.nickname)
                        .apply();
            }
            saveCachedAuthIdentity(ctx, parsed.authState);
        }
        return parsed;
    }

    public static Models.NicknameUpdateResult updateUserNickname(Context ctx, String nickname) throws Exception {
        String clean = nickname != null ? nickname.trim() : "";
        JSONObject payload = new JSONObject();
        payload.put("nickname", clean);
        HttpResult res = requestJson(ctx, "POST", AppState.BASE_URL + "/api/users/nickname", payload.toString());
        Models.NicknameUpdateResult parsed = Models.parseNicknameUpdateResult(res.code, res.body);
        if (parsed.ok) {
            String savedName = !parsed.nickname.isEmpty() ? parsed.nickname : clean;
            parsed.nickname = savedName;
            ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_USER_NICKNAME, savedName)
                    .putString(KEY_CACHED_AUTH_NICKNAME, savedName)
                    .putBoolean(KEY_CACHED_AUTH_NEED_NICKNAME, false)
                    .apply();
        }
        return parsed;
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
            if (res.code == 401) {
                throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
            }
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
            if (res.code == 401) {
                throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
            }
            if (!res.isOk()) {
                throw new IOException(res.optErrorMessage("获取会话列表失败"));
            }
            JSONObject obj = new JSONObject(res.body);
            if (!obj.optBoolean("authenticated", true)) {
                throw new AuthExpiredException("登录状态已过期，请重新登录");
            }
            return Models.parseRoomsArray(obj.optJSONArray("rooms"));
        }
    }

    public static Models.ReadSyncResult markRoomRead(Context ctx, boolean isAdmin, String roomToken, long lastReadMsgId) {
        if (roomToken == null || roomToken.isEmpty()) return null;
        try {
            JSONObject payload = new JSONObject();
            payload.put("room_token", roomToken);
            payload.put("last_read_msg_id", Math.max(0L, lastReadMsgId));
            String path = isAdmin ? "/api/admin/rooms/read" : "/api/users/rooms/read";
            HttpResult res = requestJson(ctx, "POST", AppState.BASE_URL + path, payload.toString());
            if (res.isOk()) {
                return Models.parseReadSyncJson(new JSONObject(res.body));
            }
        } catch (Exception ignored) {}
        return null;
    }

    public static QrLoginContract.QrScanResult qrScan(Context ctx, String qrId, String asRole) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("qr_id", qrId != null ? qrId.trim() : "");
        if (asRole != null && !asRole.trim().isEmpty()) {
            payload.put("as_role", asRole.trim());
        }
        HttpResult res = requestJson(ctx, "POST", AppState.BASE_URL + "/api/auth/qr/scan", payload.toString());
        return QrLoginContract.parseScanResult(res.code, res.body);
    }

    public static QrLoginContract.QrConfirmResult qrConfirm(Context ctx, String qrId, boolean approve) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("qr_id", qrId != null ? qrId.trim() : "");
        payload.put("approve", approve);
        HttpResult res = requestJson(ctx, "POST", AppState.BASE_URL + "/api/auth/qr/confirm", payload.toString());
        return QrLoginContract.parseConfirmResult(res.code, res.body);
    }

    public static Models.RoomInfo fetchRoomInfo(Context ctx, String roomToken) throws Exception {
        HttpResult res = requestJson(ctx, "GET", AppState.BASE_URL + "/api/rooms/" + Uri.encode(roomToken), null);
        if (res.code == 401) {
            throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
        }
        if (!res.isOk()) {
            throw new IOException(res.optErrorMessage("获取房间信息失败"));
        }
        JSONObject rootObj = new JSONObject(res.body);
        JSONObject roomObj = (rootObj.has("room") && rootObj.optJSONObject("room") != null)
                ? rootObj.optJSONObject("room")
                : rootObj;
        Models.RoomInfo info = Models.parseRoomJson(roomObj);
        if (info.memberCount <= 0 && rootObj.has("member_count")) {
            info.memberCount = Math.max(0, rootObj.optInt("member_count", 0));
        }
        if (info.onlineCount <= 0 && rootObj.has("online_count")) {
            info.onlineCount = Math.max(0, rootObj.optInt("online_count", 0));
        }
        return info;
    }

    public static Models.RoomMembersResult fetchRoomMembers(Context ctx, String roomToken) throws Exception {
        HttpResult res = requestJson(
                ctx,
                "GET",
                AppState.BASE_URL + "/api/rooms/" + Uri.encode(roomToken) + "/members",
                null
        );
        if (res.code == 401) {
            throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
        }
        if (!res.isOk()) {
            Models.RoomMembersResult failed = new Models.RoomMembersResult();
            failed.ok = false;
            failed.httpStatus = res.code;
            failed.roomToken = roomToken != null ? roomToken : "";
            failed.errorMessage = res.code == 404
                    ? "当前服务暂未返回成员列表，请稍后重试"
                    : res.optErrorMessage("成员信息加载失败");
            return failed;
        }
        Models.RoomMembersResult parsed = RoomMembersHelper.parseMembersJson(res.body);
        parsed.httpStatus = res.code;
        if (parsed.roomToken.isEmpty() && roomToken != null) {
            parsed.roomToken = roomToken;
        }
        if (!parsed.ok && parsed.errorMessage.isEmpty()) {
            parsed.errorMessage = "成员信息解析失败，请点击重试";
        }
        return parsed;
    }

    public static List<Models.ChatMessage> fetchMessages(Context ctx, String roomToken, int limit, long beforeId, long afterId) throws Exception {
        StringBuilder url = new StringBuilder(AppState.BASE_URL)
                .append("/api/rooms/").append(Uri.encode(roomToken))
                .append("/messages?limit=").append(limit);
        if (beforeId > 0) url.append("&before_id=").append(beforeId);
        if (afterId > 0) url.append("&after_id=").append(afterId);

        HttpResult res = requestJson(ctx, "GET", url.toString(), null);
        if (res.code == 401) {
            throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
        }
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
        return sendTextMessage(ctx, roomToken, content, asStaff, 0L, Models.ChatMessage.VISIBILITY_PUBLIC);
    }

    public static Models.ChatMessage sendTextMessage(
            Context ctx,
            String roomToken,
            String content,
            boolean asStaff,
            long replyToId
    ) throws Exception {
        return sendTextMessage(ctx, roomToken, content, asStaff, replyToId, Models.ChatMessage.VISIBILITY_PUBLIC);
    }

    public static Models.ChatMessage sendTextMessage(
            Context ctx,
            String roomToken,
            String content,
            boolean asStaff,
            long replyToId,
            String visibility
    ) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("content", content);
        if (asStaff) {
            payload.put("as_staff", true);
        }
        if (replyToId > 0L) {
            payload.put("reply_to_id", replyToId);
        }
        if (asStaff && visibility != null && Models.ChatMessage.VISIBILITY_ADMIN_ONLY.equalsIgnoreCase(visibility.trim())) {
            payload.put("visibility", Models.ChatMessage.VISIBILITY_ADMIN_ONLY);
        }
        HttpResult res = requestJson(
                ctx,
                "POST",
                AppState.BASE_URL + "/api/rooms/" + Uri.encode(roomToken) + "/messages",
                payload.toString(),
                TEXT_SEND_CONNECT_TIMEOUT_MS,
                TEXT_SEND_READ_TIMEOUT_MS
        );
        if (res.code == 401) {
            throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
        }
        if (!res.isOk()) {
            throw new IOException(res.optErrorMessage("发送消息失败"));
        }
        return parseSentMessage(res.body, roomToken);
    }

    public static boolean deleteRoomMessage(Context ctx, String roomToken, long messageId) throws Exception {
        if (roomToken == null || roomToken.trim().isEmpty() || messageId <= 0L) {
            throw new IOException("无效的消息参数");
        }
        HttpResult res = requestJson(
                ctx,
                "DELETE",
                AppState.BASE_URL + "/api/rooms/" + Uri.encode(roomToken) + "/messages/" + messageId,
                null,
                TEXT_SEND_CONNECT_TIMEOUT_MS,
                TEXT_SEND_READ_TIMEOUT_MS
        );
        if (res.code == 401) {
            throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
        }
        if (!res.isOk()) {
            throw new IOException(res.optErrorMessage("删除消息失败"));
        }
        return true;
    }

    public static Models.ChatMessage sendFileMessage(Context ctx, String roomToken, String fileName, String mimeType, File file, boolean asStaff) throws Exception {
        return sendFileMessage(ctx, roomToken, fileName, mimeType, file, asStaff, Models.ChatMessage.VISIBILITY_PUBLIC);
    }

    public static Models.ChatMessage sendFileMessage(Context ctx, String roomToken, String fileName, String mimeType, File file, boolean asStaff, String visibility) throws Exception {
        return sendFileMessageInternal(
                ctx,
                AppState.BASE_URL,
                buildAuthHeadersMap(ctx),
                roomToken,
                fileName,
                mimeType,
                file,
                asStaff,
                visibility,
                false
        );
    }

    public static Models.ChatMessage sendFileMessage(Context ctx, String roomToken, String fileName, String mimeType, byte[] data, boolean asStaff) throws Exception {
        return sendFileMessage(ctx, roomToken, fileName, mimeType, data, asStaff, Models.ChatMessage.VISIBILITY_PUBLIC);
    }

    public static Models.ChatMessage sendFileMessage(Context ctx, String roomToken, String fileName, String mimeType, byte[] data, boolean asStaff, String visibility) throws Exception {
        return sendBytesMessageInternal(
                ctx,
                AppState.BASE_URL,
                buildAuthHeadersMap(ctx),
                roomToken,
                fileName,
                mimeType,
                data,
                asStaff,
                visibility,
                false
        );
    }

    static Models.ChatMessage sendFileMessageForTest(
            String apiBase,
            Map<String, String> authHeaders,
            String roomToken,
            String fileName,
            String mimeType,
            File file,
            boolean asStaff,
            String visibility,
            boolean allowLoopbackHttpForTest
    ) throws Exception {
        return sendFileMessageInternal(
                null,
                apiBase,
                authHeaders,
                roomToken,
                fileName,
                mimeType,
                file,
                asStaff,
                visibility,
                allowLoopbackHttpForTest
        );
    }

    static Models.ChatMessage sendBytesMessageForTest(
            String apiBase,
            Map<String, String> authHeaders,
            String roomToken,
            String fileName,
            String mimeType,
            byte[] data,
            boolean asStaff,
            String visibility,
            boolean allowLoopbackHttpForTest
    ) throws Exception {
        return sendBytesMessageInternal(
                null,
                apiBase,
                authHeaders,
                roomToken,
                fileName,
                mimeType,
                data,
                asStaff,
                visibility,
                allowLoopbackHttpForTest
        );
    }

    private static Models.ChatMessage sendFileMessageInternal(
            Context ctx,
            String apiBase,
            Map<String, String> authHeaders,
            String roomToken,
            String fileName,
            String mimeType,
            File file,
            boolean asStaff,
            String visibility,
            boolean allowLoopbackHttpForTest
    ) throws Exception {
        if (file == null || !file.isFile()) {
            throw new IOException("无法读取所选文件");
        }
        String safeName = OssTransferHelper.sanitizeFileName(fileName);
        String safeMime = OssTransferHelper.normalizeContentType(mimeType);
        long sizeBytes = file.length();

        OssTransferHelper.PresignResult presign = requestPresignedUpload(
                ctx,
                apiBase,
                authHeaders,
                roomToken,
                safeName,
                safeMime,
                sizeBytes,
                allowLoopbackHttpForTest
        );
        if (presign.getDecision() == OssTransferHelper.PresignDecision.AUTH_EXPIRED) {
            throw new AuthExpiredException(presign.getErrorMessage());
        }
        if (presign.getDecision() == OssTransferHelper.PresignDecision.FALLBACK_MULTIPART) {
            return sendFileMultipartInternal(ctx, apiBase, authHeaders, roomToken, safeName, safeMime, file, asStaff, visibility);
        }
        if (presign.getDecision() != OssTransferHelper.PresignDecision.DIRECT_UPLOAD) {
            throw new IOException(presign.getErrorMessage());
        }

        putToPresignedOss(
                presign.getUploadUrl(),
                presign.getHeaders(),
                safeMime,
                sizeBytes,
                file,
                null,
                allowLoopbackHttpForTest
        );
        return commitPresignedUpload(
                ctx,
                apiBase,
                authHeaders,
                roomToken,
                presign.getUploadId(),
                asStaff,
                visibility
        );
    }

    private static Models.ChatMessage sendBytesMessageInternal(
            Context ctx,
            String apiBase,
            Map<String, String> authHeaders,
            String roomToken,
            String fileName,
            String mimeType,
            byte[] data,
            boolean asStaff,
            String visibility,
            boolean allowLoopbackHttpForTest
    ) throws Exception {
        if (data == null) {
            throw new IOException("无法读取附件数据");
        }
        String safeName = OssTransferHelper.sanitizeFileName(fileName);
        String safeMime = OssTransferHelper.normalizeContentType(mimeType);
        long sizeBytes = data.length;

        OssTransferHelper.PresignResult presign = requestPresignedUpload(
                ctx,
                apiBase,
                authHeaders,
                roomToken,
                safeName,
                safeMime,
                sizeBytes,
                allowLoopbackHttpForTest
        );
        if (presign.getDecision() == OssTransferHelper.PresignDecision.AUTH_EXPIRED) {
            throw new AuthExpiredException(presign.getErrorMessage());
        }
        if (presign.getDecision() == OssTransferHelper.PresignDecision.FALLBACK_MULTIPART) {
            return sendBytesMultipartInternal(ctx, apiBase, authHeaders, roomToken, safeName, safeMime, data, asStaff, visibility);
        }
        if (presign.getDecision() != OssTransferHelper.PresignDecision.DIRECT_UPLOAD) {
            throw new IOException(presign.getErrorMessage());
        }

        putToPresignedOss(
                presign.getUploadUrl(),
                presign.getHeaders(),
                safeMime,
                sizeBytes,
                null,
                data,
                allowLoopbackHttpForTest
        );
        return commitPresignedUpload(
                ctx,
                apiBase,
                authHeaders,
                roomToken,
                presign.getUploadId(),
                asStaff,
                visibility
        );
    }

    private static OssTransferHelper.PresignResult requestPresignedUpload(
            Context ctx,
            String apiBase,
            Map<String, String> authHeaders,
            String roomToken,
            String safeName,
            String safeMime,
            long sizeBytes,
            boolean allowLoopbackHttpForTest
    ) {
        String encodedRoom = OssTransferHelper.encodePathSegment(roomToken);
        String presignUrl = apiBase + "/api/rooms/" + encodedRoom + "/uploads/presign";
        String payload = OssTransferHelper.buildPresignRequestJson(safeName, safeMime, sizeBytes);
        HttpResult res = requestJsonWithHeaders(
                ctx,
                "POST",
                presignUrl,
                payload,
                authHeaders,
                OssTransferHelper.PRESIGN_CONNECT_TIMEOUT_MS,
                OssTransferHelper.PRESIGN_READ_TIMEOUT_MS
        );
        return OssTransferHelper.parsePresignResponse(
                res.code,
                res.body,
                sizeBytes,
                allowLoopbackHttpForTest
        );
    }

    private static void putToPresignedOss(
            String uploadUrl,
            Map<String, String> rawHeaders,
            String fallbackMime,
            long contentLength,
            File fileOrNull,
            byte[] bytesOrNull,
            boolean allowLoopbackHttpForTest
    ) throws IOException {
        if (!OssTransferHelper.isSafePresignedUploadUrl(uploadUrl, allowLoopbackHttpForTest)) {
            throw new IOException("直传地址安全校验失败，请稍后重试");
        }
        Map<String, String> headers = OssTransferHelper.sanitizePresignedPutHeaders(rawHeaders, fallbackMime);
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(uploadUrl).openConnection();
            conn.setRequestMethod("PUT");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(OssTransferHelper.UPLOAD_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(OssTransferHelper.UPLOAD_READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(contentLength);
            // Strictly apply only presign-returned non-auth headers; never attach Jianqiao auth headers to OSS
            applyHeadersMap(conn, headers);

            try (OutputStream out = conn.getOutputStream()) {
                if (fileOrNull != null) {
                    try (FileInputStream fis = new FileInputStream(fileOrNull)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = fis.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                    }
                } else if (bytesOrNull != null && bytesOrNull.length > 0) {
                    out.write(bytesOrNull);
                }
                out.flush();
            }

            int code = conn.getResponseCode();
            readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code < 200 || code >= 300) {
                if (code == 403) {
                    throw new IOException("云端直传签名校验失败或已过期，请点击重试");
                }
                throw new IOException("云端直传失败（HTTP " + code + "），请点击重试");
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Models.ChatMessage commitPresignedUpload(
            Context ctx,
            String apiBase,
            Map<String, String> authHeaders,
            String roomToken,
            String uploadId,
            boolean asStaff,
            String visibility
    ) throws IOException {
        String encodedRoom = OssTransferHelper.encodePathSegment(roomToken);
        String commitUrl = apiBase + "/api/rooms/" + encodedRoom + "/messages";
        String payload = OssTransferHelper.buildCommitMessageRequestJson(uploadId, asStaff, visibility);
        HttpResult res = requestJsonWithHeaders(
                ctx,
                "POST",
                commitUrl,
                payload,
                authHeaders,
                OssTransferHelper.COMMIT_CONNECT_TIMEOUT_MS,
                OssTransferHelper.COMMIT_READ_TIMEOUT_MS
        );
        if (res.code == 401) {
            throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
        }
        if (!res.isOk()) {
            throw new IOException(res.optErrorMessage("确认发送附件失败"));
        }
        return parseSentMessage(res.body, roomToken);
    }

    private static Models.ChatMessage sendFileMultipartInternal(
            Context ctx,
            String apiBase,
            Map<String, String> authHeaders,
            String roomToken,
            String safeName,
            String safeMime,
            File file,
            boolean asStaff,
            String visibility
    ) throws IOException {
        String boundary = "----JianqiaoBoundary" + UUID.randomUUID().toString().replace("-", "");
        String urlStr = apiBase + "/api/rooms/" + OssTransferHelper.encodePathSegment(roomToken) + "/messages";

        ByteArrayOutputStream head = new ByteArrayOutputStream();
        if (asStaff) {
            head.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.US_ASCII));
            head.write("Content-Disposition: form-data; name=\"as_staff\"\r\n\r\ntrue\r\n".getBytes(StandardCharsets.US_ASCII));
            if (visibility != null && Models.ChatMessage.VISIBILITY_ADMIN_ONLY.equalsIgnoreCase(visibility.trim())) {
                head.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.US_ASCII));
                head.write("Content-Disposition: form-data; name=\"visibility\"\r\n\r\nadmin_only\r\n".getBytes(StandardCharsets.US_ASCII));
            }
        }
        head.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.US_ASCII));
        head.write("Content-Disposition: form-data; name=\"file\"; filename=\"".getBytes(StandardCharsets.US_ASCII));
        head.write(safeName.getBytes(StandardCharsets.UTF_8));
        head.write(("\"\r\nContent-Type: " + safeMime + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        byte[] headBytes = head.toByteArray();
        byte[] tailBytes = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        long totalLen = headBytes.length + file.length() + tailBytes.length;

        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(OssTransferHelper.UPLOAD_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(OssTransferHelper.UPLOAD_READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(totalLen);
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            applyHeadersMap(conn, authHeaders);

            try (OutputStream out = conn.getOutputStream();
                 FileInputStream fis = new FileInputStream(file)) {
                out.write(headBytes);
                byte[] buf = new byte[16384];
                int n;
                while ((n = fis.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.write(tailBytes);
                out.flush();
            }

            syncCookiesFromConnection(ctx, conn);
            int code = conn.getResponseCode();
            String body = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            HttpResult res = new HttpResult(code, body);
            if (code == 401) {
                throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
            }
            if (code == 413) {
                throw new IOException(OssTransferHelper.formatTooLargeErrorMessage(file.length(), res.optErrorMessage("")));
            }
            if (!res.isOk()) {
                throw new IOException(res.optErrorMessage("发送附件失败"));
            }
            return parseSentMessage(res.body, roomToken);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Models.ChatMessage sendBytesMultipartInternal(
            Context ctx,
            String apiBase,
            Map<String, String> authHeaders,
            String roomToken,
            String safeName,
            String safeMime,
            byte[] data,
            boolean asStaff,
            String visibility
    ) throws IOException {
        String boundary = "----JianqiaoBoundary" + UUID.randomUUID().toString().replace("-", "");
        String urlStr = apiBase + "/api/rooms/" + OssTransferHelper.encodePathSegment(roomToken) + "/messages";

        ByteArrayOutputStream head = new ByteArrayOutputStream();
        if (asStaff) {
            head.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.US_ASCII));
            head.write("Content-Disposition: form-data; name=\"as_staff\"\r\n\r\ntrue\r\n".getBytes(StandardCharsets.US_ASCII));
            if (visibility != null && Models.ChatMessage.VISIBILITY_ADMIN_ONLY.equalsIgnoreCase(visibility.trim())) {
                head.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.US_ASCII));
                head.write("Content-Disposition: form-data; name=\"visibility\"\r\n\r\nadmin_only\r\n".getBytes(StandardCharsets.US_ASCII));
            }
        }
        head.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.US_ASCII));
        head.write("Content-Disposition: form-data; name=\"file\"; filename=\"".getBytes(StandardCharsets.US_ASCII));
        head.write(safeName.getBytes(StandardCharsets.UTF_8));
        head.write(("\"\r\nContent-Type: " + safeMime + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        byte[] headBytes = head.toByteArray();
        byte[] tailBytes = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        long totalLen = headBytes.length + (long) data.length + tailBytes.length;

        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(OssTransferHelper.UPLOAD_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(OssTransferHelper.UPLOAD_READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(totalLen);
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            applyHeadersMap(conn, authHeaders);

            try (DataOutputStream out = new DataOutputStream(conn.getOutputStream())) {
                out.write(headBytes);
                out.write(data);
                out.write(tailBytes);
                out.flush();
            }

            syncCookiesFromConnection(ctx, conn);
            int code = conn.getResponseCode();
            String body = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            HttpResult res = new HttpResult(code, body);
            if (code == 401) {
                throw new AuthExpiredException(res.optErrorMessage("登录状态已过期，请重新登录"));
            }
            if (code == 413) {
                throw new IOException(OssTransferHelper.formatTooLargeErrorMessage(data.length, res.optErrorMessage("")));
            }
            if (!res.isOk()) {
                throw new IOException(res.optErrorMessage("发送附件失败"));
            }
            return parseSentMessage(res.body, roomToken);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static HttpURLConnection openGetWithSafeRedirects(
            Context ctx,
            String initialUrl,
            int connectTimeoutMs,
            int readTimeoutMs
    ) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", USER_AGENT);
        headers.putAll(buildAuthHeadersMap(ctx));
        return openGetWithSafeRedirectsInternal(
                initialUrl,
                AppState.BASE_URL,
                headers,
                connectTimeoutMs,
                readTimeoutMs,
                false
        );
    }

    static HttpURLConnection openGetWithSafeRedirectsForTest(
            String initialUrl,
            String trustedOriginBase,
            Map<String, String> requestHeaders,
            int connectTimeoutMs,
            int readTimeoutMs,
            boolean allowLoopbackHttpForTest
    ) throws IOException {
        return openGetWithSafeRedirectsInternal(
                initialUrl,
                trustedOriginBase,
                requestHeaders,
                connectTimeoutMs,
                readTimeoutMs,
                allowLoopbackHttpForTest
        );
    }

    private static HttpURLConnection openGetWithSafeRedirectsInternal(
            String initialUrl,
            String trustedOriginBase,
            Map<String, String> requestHeaders,
            int connectTimeoutMs,
            int readTimeoutMs,
            boolean allowLoopbackHttpForTest
    ) throws IOException {
        if (initialUrl == null || initialUrl.trim().isEmpty()) {
            throw new IOException("下载地址为空");
        }
        String currentUrl = initialUrl.trim();
        String originForAuth = (trustedOriginBase != null && !trustedOriginBase.trim().isEmpty())
                ? trustedOriginBase.trim()
                : currentUrl;

        for (int hop = 0; hop <= OssTransferHelper.MAX_REDIRECTS; hop++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(currentUrl).openConnection();
            try {
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(connectTimeoutMs);
                conn.setReadTimeout(readTimeoutMs);
                conn.setInstanceFollowRedirects(false);

                Map<String, String> filtered = OssTransferHelper.filterHeadersForTarget(
                        requestHeaders,
                        originForAuth,
                        currentUrl
                );
                boolean hasUserAgent = false;
                for (Map.Entry<String, String> entry : filtered.entrySet()) {
                    String k = entry.getKey();
                    String v = entry.getValue();
                    if (k != null && !k.trim().isEmpty() && v != null) {
                        if ("User-Agent".equalsIgnoreCase(k.trim())) {
                            hasUserAgent = true;
                        }
                        conn.setRequestProperty(k.trim(), v);
                    }
                }
                if (!hasUserAgent) {
                    conn.setRequestProperty("User-Agent", USER_AGENT);
                }

                int code = conn.getResponseCode();
                if (OssTransferHelper.isRedirectStatus(code)) {
                    String location = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (hop >= OssTransferHelper.MAX_REDIRECTS) {
                        throw new IOException("下载重定向次数过多");
                    }
                    OssTransferHelper.RedirectDecision decision = OssTransferHelper.resolveRedirectTarget(
                            currentUrl,
                            location,
                            initialUrl,
                            trustedOriginBase,
                            allowLoopbackHttpForTest
                    );
                    if (!decision.getAllowed()) {
                        throw new IOException(
                                decision.getReason().isEmpty() ? "重定向目标地址不安全" : decision.getReason()
                        );
                    }
                    currentUrl = decision.getTargetUrl();
                    continue;
                }
                return conn;
            } catch (IOException e) {
                conn.disconnect();
                throw e;
            }
        }
        throw new IOException("下载重定向次数过多");
    }

    public static byte[] fetchBytes(Context ctx, String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = openGetWithSafeRedirects(ctx, urlStr, 10000, 20000);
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
        return requestJson(ctx, method, urlStr, jsonBody, 12000, 20000);
    }

    private static HttpResult requestJson(
            Context ctx,
            String method,
            String urlStr,
            String jsonBody,
            int connectTimeoutMs,
            int readTimeoutMs
    ) {
        return requestJsonWithHeaders(
                ctx,
                method,
                urlStr,
                jsonBody,
                buildAuthHeadersMap(ctx),
                connectTimeoutMs,
                readTimeoutMs
        );
    }

    private static HttpResult requestJsonWithHeaders(
            Context ctx,
            String method,
            String urlStr,
            String jsonBody,
            Map<String, String> authHeaders,
            int connectTimeoutMs,
            int readTimeoutMs
    ) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            applyHeadersMap(conn, authHeaders);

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
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return new HttpResult(0, "{\"error\":" + JSONObject.quote(msg) + "}");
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
