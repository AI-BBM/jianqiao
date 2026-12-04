package cn.aibbm.webchat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Models {
    private Models() {}

    public static final class AuthState {
        public boolean authenticated;
        public boolean isAdmin;
        public String staffName = "";
        public String userId = "";
        public String phone = "";
        public String phoneMasked = "";
        public String nickname = "";
        public final List<RoomInfo> userRooms = new ArrayList<>();

        public String displayIdentity() {
            if (isAdmin) {
                return staffName != null && !staffName.isEmpty() ? ("客服 · " + staffName) : "客服管理员";
            }
            if (nickname != null && !nickname.isEmpty()) {
                return nickname;
            }
            if (phoneMasked != null && !phoneMasked.isEmpty()) {
                return phoneMasked;
            }
            if (phone != null && !phone.isEmpty()) {
                return phone;
            }
            return "客户";
        }
    }

    public static final class RoomInfo {
        public String token = "";
        public String name = "";
        public String customerName = "";
        public String customerPhone = "";
        public String lastPreview = "";
        public String lastMessageAt = "";
        public String lastSenderName = "";
        public String lastSenderRole = "";
        public String lastSenderId = "";
        public long lastMessageId = 0L;
        public long lastReadMsgId = 0L;
        public int messageCount = 0;
        public int unreadCount = 0;
        public boolean hasIsFrequentField = false;
        public boolean isFrequent = false;
        public boolean archived = false;

        public String displayName() {
            if (name != null && !name.trim().isEmpty()) return name.trim();
            if (customerName != null && !customerName.trim().isEmpty()) return customerName.trim();
            if (customerPhone != null && !customerPhone.trim().isEmpty()) return customerPhone.trim();
            return token.isEmpty() ? "未命名会话" : ("会话 " + token.substring(0, Math.min(8, token.length())));
        }

        public String displayPreview() {
            String p = lastPreview != null ? lastPreview.trim() : "";
            if (p.isEmpty()) return "暂无消息";
            if (lastSenderName != null && !lastSenderName.trim().isEmpty()) {
                return lastSenderName.trim() + ": " + p;
            }
            return p;
        }

        public boolean isFrequentEffective(Set<String> localPinned) {
            if (localPinned != null && localPinned.contains(token)) return true;
            if (hasIsFrequentField) return isFrequent;
            return isFrequent || messageCount > 0 || unreadCount > 0;
        }

        public boolean applyReadMonotonic(long newLastReadMsgId, int newUnreadCount) {
            if (newLastReadMsgId > 0L && newLastReadMsgId < lastReadMsgId) {
                return false;
            }
            if (newLastReadMsgId > lastReadMsgId) {
                lastReadMsgId = newLastReadMsgId;
            }
            unreadCount = Math.max(0, newUnreadCount);
            return true;
        }
    }

    public static final class ReadSyncResult {
        public boolean ok;
        public String roomToken = "";
        public long lastReadMsgId = 0L;
        public int unreadCount = 0;
    }

    public static final class SmsSendResult {
        public boolean ok;
        public int httpStatus;
        public int cooldownSeconds;
        public int expiresIn;
        public int retryAfter;
        public String phoneMasked = "";
        public String errorCode = "";
        public String errorMessage = "";

        public int effectiveCooldownSeconds() {
            if (retryAfter > 0 && (ok || "SMS_COOLDOWN".equalsIgnoreCase(errorCode))) {
                return retryAfter;
            }
            if (ok) {
                return cooldownSeconds > 0 ? cooldownSeconds : 60;
            }
            return 0;
        }
    }

    public static final class SmsLoginResult {
        public boolean ok;
        public int httpStatus;
        public boolean created;
        public String role = "user";
        public String sessionToken = "";
        public final AuthState authState = new AuthState();
        public String errorCode = "";
        public String errorMessage = "";
        public int retryAfter;

        public boolean isAdminRole() {
            return "admin".equalsIgnoreCase(role);
        }
    }

    public static boolean isValidChinaMobile(String rawPhone) {
        if (rawPhone == null) return false;
        String s = rawPhone.trim();
        if (s.length() != 11) return false;
        if (s.charAt(0) != '1') return false;
        char second = s.charAt(1);
        if (second < '3' || second > '9') return false;
        for (int i = 2; i < 11; i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static String extractSessionToken(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return "";
        try {
            JSONObject obj = new JSONObject(rawJson);
            return obj.optString("session_token", "").trim();
        } catch (Exception e) {
            return "";
        }
    }

    public static SmsSendResult parseSmsSendResult(int httpStatus, String rawBody) {
        SmsSendResult out = new SmsSendResult();
        out.httpStatus = httpStatus;
        boolean httpOk = httpStatus >= 200 && httpStatus < 300;
        try {
            JSONObject obj = new JSONObject(rawBody != null ? rawBody : "");
            out.ok = httpOk && obj.optBoolean("ok", true);
            out.cooldownSeconds = obj.optInt("cooldown_seconds", out.ok ? 60 : 0);
            out.expiresIn = obj.optInt("expires_in", 300);
            out.retryAfter = obj.optInt("retry_after", 0);
            out.phoneMasked = obj.optString("phone_masked", "");
            out.errorCode = obj.optString("code", "");
            out.errorMessage = obj.optString("error", obj.optString("message", ""));
        } catch (Exception ignored) {
            out.ok = httpOk;
        }
        if (!out.ok && out.errorMessage.isEmpty()) {
            out.errorMessage = httpStatus > 0 ? ("发送验证码失败 (HTTP " + httpStatus + ")") : "网络异常，发送验证码失败";
        }
        return out;
    }

    public static SmsLoginResult parseSmsLoginResult(int httpStatus, String rawBody) {
        SmsLoginResult out = new SmsLoginResult();
        out.httpStatus = httpStatus;
        boolean httpOk = httpStatus >= 200 && httpStatus < 300;
        try {
            JSONObject obj = new JSONObject(rawBody != null ? rawBody : "");
            out.ok = httpOk && obj.optBoolean("ok", true);
            out.created = obj.optBoolean("created", false);
            String parsedRole = obj.optString("role", "user").trim();
            out.role = parsedRole.isEmpty() ? "user" : parsedRole;
            out.sessionToken = obj.optString("session_token", "").trim();
            out.errorCode = obj.optString("code", "");
            out.errorMessage = obj.optString("error", obj.optString("message", ""));
            out.retryAfter = obj.optInt("retry_after", 0);
            if (out.ok) {
                out.authState.authenticated = true;
                if (out.isAdminRole()) {
                    out.authState.isAdmin = true;
                    out.authState.staffName = obj.optString("staff_name", "");
                    out.authState.phoneMasked = obj.optString("phone_masked", "");
                } else {
                    out.authState.isAdmin = false;
                    JSONObject user = obj.optJSONObject("user");
                    if (user != null) {
                        out.authState.userId = user.optString("user_id", "");
                        out.authState.phone = user.optString("phone", "");
                        out.authState.phoneMasked = user.optString("phone_masked", "");
                        out.authState.nickname = user.optString("nickname", "");
                    }
                    if (out.authState.phoneMasked.isEmpty()) {
                        out.authState.phoneMasked = obj.optString("phone_masked", "");
                    }
                    JSONArray rooms = obj.optJSONArray("rooms");
                    if (rooms != null) {
                        out.authState.userRooms.addAll(parseRoomsArray(rooms));
                    }
                }
            }
        } catch (Exception ignored) {
            out.ok = false;
        }
        if (!out.ok && out.errorMessage.isEmpty()) {
            out.errorMessage = httpStatus > 0 ? ("登录失败 (HTTP " + httpStatus + ")") : "网络异常，登录失败";
        }
        return out;
    }

    public static final class PartitionedRooms {
        public final List<RoomInfo> frequent = new ArrayList<>();
        public final List<RoomInfo> infrequent = new ArrayList<>();

        public int totalUnread() {
            int sum = 0;
            for (RoomInfo r : frequent) sum += Math.max(0, r.unreadCount);
            for (RoomInfo r : infrequent) sum += Math.max(0, r.unreadCount);
            return sum;
        }
    }

    public static final class ChatMessage {
        public long id = 0L;
        public String roomToken = "";
        public String senderRole = "";
        public String senderName = "";
        public String senderId = "";
        public String content = "";
        public String attachmentId = "";
        public String attachmentName = "";
        public String attachmentMime = "";
        public long attachmentSize = 0L;
        public String attachmentUrl = "";
        public String createdAt = "";

        public boolean hasAttachment() {
            return (attachmentId != null && !attachmentId.isEmpty())
                    || (attachmentName != null && !attachmentName.isEmpty())
                    || (attachmentUrl != null && !attachmentUrl.isEmpty());
        }

        public boolean isImageAttachment() {
            String mime = AppState.resolveMimeType(attachmentName, attachmentMime);
            return mime.startsWith("image/");
        }

        public String resolvedAttachmentUrl(String tokenFallback) {
            if (attachmentUrl != null && !attachmentUrl.isEmpty()) {
                if (attachmentUrl.startsWith("http://") || attachmentUrl.startsWith("https://")) {
                    return attachmentUrl;
                }
                if (attachmentUrl.startsWith("/")) {
                    return AppState.BASE_URL + attachmentUrl;
                }
                return AppState.BASE_URL + "/" + attachmentUrl;
            }
            String tok = (roomToken != null && !roomToken.isEmpty()) ? roomToken : tokenFallback;
            if (tok == null || tok.isEmpty() || attachmentId == null || attachmentId.isEmpty()) {
                return "";
            }
            String file = (attachmentName != null && !attachmentName.isEmpty()) ? attachmentName : "file";
            return AppState.BASE_URL + "/api/rooms/" + tok + "/attachments/" + attachmentId + "/" + android.net.Uri.encode(file);
        }
    }

    public static String formatUnreadBadge(int unreadCount) {
        if (unreadCount <= 0) return "";
        if (unreadCount > 99) return "99+";
        return String.valueOf(unreadCount);
    }

    public static PartitionedRooms partitionRooms(List<RoomInfo> rooms, Set<String> localPinned) {
        PartitionedRooms out = new PartitionedRooms();
        if (rooms == null) return out;
        for (RoomInfo r : rooms) {
            if (r == null || r.archived) continue;
            if (r.isFrequentEffective(localPinned)) {
                out.frequent.add(r);
            } else {
                out.infrequent.add(r);
            }
        }
        return out;
    }

    public static RoomInfo parseRoomJson(JSONObject obj) {
        RoomInfo r = new RoomInfo();
        if (obj == null) return r;
        r.token = obj.optString("token", obj.optString("room_token", ""));
        r.name = obj.optString("name", obj.optString("room_name", ""));
        r.customerName = obj.optString("customer_name", "");
        r.customerPhone = obj.optString("customer_phone", "");
        r.lastPreview = obj.optString("last_preview", obj.optString("last_message_preview", ""));
        r.lastMessageAt = obj.optString("last_message_at", obj.optString("updated_at", ""));
        r.lastSenderName = obj.optString("last_sender_name", "");
        r.lastSenderRole = obj.optString("last_sender_role", "");
        r.lastSenderId = obj.optString("last_sender_id", "");
        r.lastMessageId = obj.optLong("last_message_id", 0L);
        r.lastReadMsgId = obj.optLong("last_read_msg_id", 0L);
        r.messageCount = obj.optInt("message_count", 0);
        int unread = obj.has("unread_count") ? obj.optInt("unread_count", 0) : obj.optInt("unread", 0);
        r.unreadCount = Math.max(0, unread);
        r.hasIsFrequentField = obj.has("is_frequent");
        r.isFrequent = obj.optBoolean("is_frequent", false);
        r.archived = obj.optBoolean("archived", false);
        return r;
    }

    public static List<RoomInfo> parseRoomsArray(JSONArray arr) {
        List<RoomInfo> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj != null) {
                RoomInfo r = parseRoomJson(obj);
                if (!r.token.isEmpty()) {
                    list.add(r);
                }
            }
        }
        return list;
    }

    public static ChatMessage parseMessageJson(JSONObject obj, String fallbackRoomToken) {
        ChatMessage m = new ChatMessage();
        if (obj == null) return m;
        m.id = obj.optLong("id", 0L);
        m.roomToken = obj.optString("room_token", fallbackRoomToken != null ? fallbackRoomToken : "");
        m.senderRole = obj.optString("sender_role", "");
        m.senderName = obj.optString("sender_name", "");
        m.senderId = obj.optString("sender_id", "");
        m.content = obj.optString("content", "");
        m.attachmentId = obj.optString("attachment_id", "");
        m.attachmentName = obj.optString("attachment_name", "");
        m.attachmentMime = obj.optString("attachment_mime", obj.optString("attachment_content_type", ""));
        m.attachmentSize = obj.optLong("attachment_size", 0L);
        m.attachmentUrl = obj.optString("attachment_url", "");
        m.createdAt = obj.optString("created_at", "");
        return m;
    }

    public static ReadSyncResult parseReadSyncJson(JSONObject obj) {
        ReadSyncResult res = new ReadSyncResult();
        if (obj == null) return res;
        res.ok = obj.optBoolean("ok", false);
        res.roomToken = obj.optString("room_token", "");
        res.lastReadMsgId = obj.optLong("last_read_msg_id", 0L);
        res.unreadCount = Math.max(0, obj.optInt("unread_count", 0));
        return res;
    }

    public static String formatTimestamp(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        // Handle ISO-8601 like 2026-12-04T09:30:15Z or 2026-12-04 09:30:15
        int tIdx = s.indexOf('T');
        if (tIdx < 0) tIdx = s.indexOf(' ');
        if (tIdx > 0 && tIdx + 5 < s.length()) {
            String datePart = s.substring(0, tIdx);
            String timePart = s.substring(tIdx + 1);
            if (timePart.length() >= 5) {
                String hm = timePart.substring(0, 5);
                if (datePart.length() >= 10) {
                    return datePart.substring(5, 10) + " " + hm;
                }
                return hm;
            }
        }
        return s.length() > 16 ? s.substring(0, 16) : s;
    }

    public static String formatFileSize(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
