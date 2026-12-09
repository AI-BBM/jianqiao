package cn.aibbm.jianqiao;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

public final class Models {
    public static final int TAB_ALL = 0;
    public static final int TAB_FREQUENT = 1;
    public static final int TAB_INFREQUENT = 2;

    private Models() {}

    public static final class AuthState {
        public boolean authenticated;
        public boolean isAdmin;
        public boolean needNickname;
        public boolean offlineCached;
        public String staffName = "";
        public String userId = "";
        public String phone = "";
        public String phoneMasked = "";
        public String nickname = "";
        public final List<RoomInfo> userRooms = new ArrayList<>();

        public String accountKey() {
            return LocalSyncPolicy.resolveAccountKey(isAdmin, staffName, userId, phoneMasked);
        }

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
        public List<String> selfMentionNames() {
            List<String> out = new ArrayList<>();
            if (isAdmin) {
                String staff = staffName != null ? staffName.trim() : "";
                if (!staff.isEmpty()) {
                    out.add(staff);
                } else {
                    out.add(ChatMentionHelper.OFFICIAL_STAFF_NAME);
                }
            } else {
                String nick = nickname != null ? nickname.trim() : "";
                if (!nick.isEmpty()) {
                    out.add(nick);
                }
            }
            return out;
        }
    }

    public static final class RoomInfo {
        public String token = "";
        public String name = "";
        public String botName = "";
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
        public int memberCount = 0;
        public int onlineCount = 0;
        public boolean hasIsFrequentField = false;
        public boolean isFrequent = false;
        public boolean archived = false;

        public String effectiveBotName() {
            return (botName != null && !botName.trim().isEmpty()) ? botName.trim() : ChatMentionHelper.DEFAULT_BOT_NAME;
        }

        public String displayName() {
            if (name != null && !name.trim().isEmpty()) return name.trim();
            if (customerName != null && !customerName.trim().isEmpty()) return customerName.trim();
            if (customerPhone != null && !customerPhone.trim().isEmpty()) return customerPhone.trim();
            return token.isEmpty() ? "未命名会话" : ("会话 " + token.substring(0, Math.min(8, token.length())));
        }

        public boolean hasMessagesForPreview() {
            return lastPreview != null && !lastPreview.trim().isEmpty();
        }

        public String displayPreview() {
            String raw = lastPreview != null ? lastPreview.trim() : "";
            if (raw.isEmpty()) return "暂无消息";
            String sender = lastSenderName != null ? lastSenderName.trim() : "";
            if (!sender.isEmpty()) {
                if (hasSenderPrefix(raw, sender)) {
                    int colonIdx = raw.indexOf(':', sender.length());
                    int fullColonIdx = raw.indexOf('：', sender.length());
                    int sepIdx = (colonIdx >= 0 && fullColonIdx >= 0)
                            ? Math.min(colonIdx, fullColonIdx)
                            : Math.max(colonIdx, fullColonIdx);
                    if (sepIdx >= 0) {
                        String sep = raw.substring(sender.length(), sepIdx + 1);
                        String body = MarkdownPreviewFormatter.formatPreview(raw.substring(sepIdx + 1));
                        return body.isEmpty() ? sender : (sender + sep + " " + body);
                    }
                    return MarkdownPreviewFormatter.formatPreview(raw);
                }
                String cleaned = MarkdownPreviewFormatter.formatPreview(raw);
                return cleaned.isEmpty() ? sender : (sender + ": " + cleaned);
            }
            String cleaned = MarkdownPreviewFormatter.formatPreview(raw);
            return cleaned.isEmpty() ? "暂无消息" : cleaned;
        }

        private static boolean hasSenderPrefix(String preview, String sender) {
            if (!preview.startsWith(sender)) return false;
            int idx = sender.length();
            while (idx < preview.length() && preview.charAt(idx) == ' ') {
                idx++;
            }
            if (idx >= preview.length()) return false;
            char ch = preview.charAt(idx);
            return ch == ':' || ch == '：';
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

    public static final class RoomMember {
        public String memberId = "";
        public String name = "";
        public String role = "customer";
        public boolean online = false;
        public boolean isSelf = false;
        public String joinedAt = "";
        public String lastSeenAt = "";
        public long lastReadMsgId = 0L;
        public String readAt = "";
        public final List<String> onlineClientTypes = new ArrayList<>();
        public String lastClientType = "";
    }

    public static final class RoomMembersResult {
        public boolean ok = false;
        public int httpStatus = 0;
        public String errorMessage = "";
        public String roomToken = "";
        public int totalCount = 0;
        public int onlineCount = 0;
        public int offlineCount = 0;
        public final List<RoomMember> members = new ArrayList<>();
        public RoomMember assistant = null;
    }

    public static final class PresenceEvent {
        public String roomToken = "";
        public int totalCount = 0;
        public int onlineCount = 0;
        public int offlineCount = 0;
    }

    public static final class ReadReceiptEvent {
        public String roomToken = "";
        public String memberId = "";
        public String role = "customer";
        public String name = "";
        public long lastReadMsgId = 0L;
        public String readAt = "";
    }

    public static final class MessageDeletedEvent {
        public String roomToken = "";
        public long messageId = 0L;
    }

    public static final class SmsSendResult {
        public boolean ok;
        public int httpStatus;
        public int cooldownSeconds;
        public int expiresIn;
        public int retryAfter;
        public String phoneMasked = "";
        public String code = "";
        public String reason = "";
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

    public static final class NicknameUpdateResult {
        public boolean ok;
        public int httpStatus;
        public boolean needNickname;
        public String nickname = "";
        public String errorMessage = "";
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
            out.code = obj.optString("code", "").trim();
            out.reason = obj.optString("reason", "").trim();
            out.errorCode = out.code;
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
                    out.authState.needNickname = false;
                    out.authState.staffName = obj.optString("staff_name", "");
                    out.authState.phoneMasked = obj.optString("phone_masked", "");
                } else {
                    out.authState.isAdmin = false;
                    out.authState.needNickname = obj.optBoolean("need_nickname", false);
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

    public static NicknameUpdateResult parseNicknameUpdateResult(int httpStatus, String rawBody) {
        NicknameUpdateResult out = new NicknameUpdateResult();
        out.httpStatus = httpStatus;
        boolean httpOk = httpStatus >= 200 && httpStatus < 300;
        try {
            JSONObject obj = new JSONObject(rawBody != null ? rawBody : "");
            out.ok = httpOk && obj.optBoolean("ok", true);
            out.needNickname = obj.optBoolean("need_nickname", !out.ok);
            JSONObject user = obj.optJSONObject("user");
            if (user != null) {
                out.nickname = user.optString("nickname", "").trim();
            }
            if (out.nickname.isEmpty()) {
                out.nickname = obj.optString("nickname", "").trim();
            }
            out.errorMessage = obj.optString("error", obj.optString("message", ""));
        } catch (Exception ignored) {
            out.ok = httpOk;
        }
        if (!out.ok && out.errorMessage.isEmpty()) {
            out.errorMessage = httpStatus > 0 ? ("保存昵称失败 (HTTP " + httpStatus + ")") : "网络异常，保存昵称失败";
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
        public static final int STATE_SENT = 0;
        public static final int STATE_SENDING = 1;
        public static final int STATE_FAILED = 2;
        public static final String VISIBILITY_PUBLIC = "public";
        public static final String VISIBILITY_ADMIN_ONLY = "admin_only";

        public long id = 0L;
        public String localId = "";
        public int sendState = STATE_SENT;
        public String roomToken = "";
        public String senderRole = "";
        public String msgType = "";
        public String visibility = VISIBILITY_PUBLIC;
        public String senderName = "";
        public String senderId = "";
        public String content = "";
        public String attachmentId = "";
        public String attachmentName = "";
        public String attachmentMime = "";
        public long attachmentSize = 0L;
        public String attachmentUrl = "";
        public String localAttachmentPath = "";
        public String failReason = "";
        public String createdAt = "";
        public long replyToId = 0L;

        public boolean isSending() {
            return sendState == STATE_SENDING;
        }

        public boolean isFailed() {
            return sendState == STATE_FAILED;
        }

        public boolean isLocalPendingOrFailed() {
            return sendState == STATE_SENDING || sendState == STATE_FAILED;
        }

        public boolean isServerMessage() {
            return id > 0L && sendState == STATE_SENT;
        }

        public boolean hasAttachment() {
            return (attachmentId != null && !attachmentId.isEmpty())
                    || (attachmentName != null && !attachmentName.isEmpty())
                    || (attachmentUrl != null && !attachmentUrl.isEmpty())
                    || (localAttachmentPath != null && !localAttachmentPath.isEmpty());
        }

        public boolean isImageAttachment() {
            String mime = AppState.resolveMimeType(attachmentName, attachmentMime);
            return mime.startsWith("image/");
        }

        public boolean isSystemNotice() {
            return SystemNoticeHelper.isSystemNotice(senderRole, msgType);
        }

        public boolean isAdminOnly() {
            return visibility != null && VISIBILITY_ADMIN_ONLY.equalsIgnoreCase(visibility.trim());
        }

        public boolean isAssistantRole() {
            String role = senderRole != null ? senderRole.trim().toLowerCase(Locale.ROOT) : "";
            if ("assistant".equals(role) || "bot".equals(role) || "ai".equals(role)) {
                return true;
            }
            return senderName != null && senderName.contains("助手");
        }

        public boolean isOfficialStaffRole() {
            String role = senderRole != null ? senderRole.trim().toLowerCase(Locale.ROOT) : "";
            return "staff".equals(role) || "admin".equals(role);
        }

        public String roleBadgeLabel() {
            if (isAssistantRole()) return "项目助手";
            if (isOfficialStaffRole()) return "官方";
            return "";
        }

        public String buildQuotePrefix() {
            String who = (senderName != null && !senderName.trim().isEmpty()) ? senderName.trim() : "消息";
            String snippet = MarkdownPreviewFormatter.formatPreview(content);
            if (snippet.isEmpty() && hasAttachment()) {
                snippet = isImageAttachment() ? "[图片]" : ("[文件] " + (attachmentName != null ? attachmentName : "附件"));
            }
            snippet = snippet.replace('\r', ' ').replace('\n', ' ').trim();
            if (snippet.length() > 48) {
                snippet = snippet.substring(0, 48) + "...";
            }
            return "> " + who + ": " + snippet;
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
        r.botName = obj.optString("bot_name", "").trim();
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
        r.memberCount = Math.max(0, obj.optInt("member_count", 0));
        r.onlineCount = Math.max(0, obj.optInt("online_count", 0));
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
        m.msgType = obj.optString("msg_type", "");
        String rawVisibility = obj.optString("visibility", ChatMessage.VISIBILITY_PUBLIC).trim();
        m.visibility = rawVisibility.isEmpty() ? ChatMessage.VISIBILITY_PUBLIC : rawVisibility;
        m.senderName = obj.optString("sender_name", "");
        m.senderId = obj.optString("sender_id", "");
        m.content = obj.optString("content", "");
        m.attachmentId = obj.optString("attachment_id", "");
        m.attachmentName = obj.optString("attachment_name", "");
        m.attachmentMime = obj.optString("attachment_mime", obj.optString("attachment_content_type", ""));
        m.attachmentSize = obj.optLong("attachment_size", 0L);
        m.attachmentUrl = obj.optString("attachment_url", "");
        m.createdAt = obj.optString("created_at", "");
        m.replyToId = obj.optLong("reply_to_id", obj.optLong("refer_msg_id", 0L));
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

    public static final class RoomTabSummary {
        public int allCount;
        public int frequentCount;
        public int infrequentCount;
        public int allUnread;
        public int frequentUnread;
        public int infrequentUnread;
    }

    public static RoomTabSummary summarizeRoomTabs(List<RoomInfo> rooms, Set<String> localPinned) {
        RoomTabSummary out = new RoomTabSummary();
        if (rooms == null) return out;
        for (RoomInfo r : rooms) {
            if (r == null || r.archived) continue;
            int u = Math.max(0, r.unreadCount);
            out.allCount++;
            out.allUnread += u;
            if (r.isFrequentEffective(localPinned)) {
                out.frequentCount++;
                out.frequentUnread += u;
            } else {
                out.infrequentCount++;
                out.infrequentUnread += u;
            }
        }
        return out;
    }

    public static List<RoomInfo> filterRoomsForTab(List<RoomInfo> rooms, Set<String> localPinned, int tab, String rawQuery) {
        List<RoomInfo> out = new ArrayList<>();
        if (rooms == null) return out;
        String q = rawQuery != null ? rawQuery.trim().toLowerCase(Locale.ROOT) : "";
        for (RoomInfo r : rooms) {
            if (r == null || r.archived) continue;
            boolean freq = r.isFrequentEffective(localPinned);
            if (tab == TAB_FREQUENT && !freq) continue;
            if (tab == TAB_INFREQUENT && freq) continue;
            if (!q.isEmpty()) {
                String haystack = (r.displayName() + " " + r.customerName + " " + r.customerPhone + " " + r.displayPreview())
                        .toLowerCase(Locale.ROOT);
                if (!haystack.contains(q)) continue;
            }
            out.add(r);
        }
        return out;
    }

    public static String avatarText(String rawTitle) {
        String s = rawTitle != null ? rawTitle.trim() : "";
        if (s.isEmpty()) return "聊";
        char first = s.charAt(0);
        if ((first >= 'A' && first <= 'Z') || (first >= 'a' && first <= 'z') || (first >= '0' && first <= '9')) {
            StringBuilder latin = new StringBuilder(2);
            for (int i = 0; i < s.length() && latin.length() < 2; i++) {
                char c = s.charAt(i);
                if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                    latin.append(Character.toUpperCase(c));
                }
            }
            if (latin.length() > 0) return latin.toString();
        }
        StringBuilder out = new StringBuilder(2);
        for (int i = 0; i < s.length() && out.length() < 2; i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c)) {
                out.append(c);
            }
        }
        return out.length() > 0 ? out.toString() : "聊";
    }

    public static int avatarColorIndex(String seed, int paletteSize) {
        if (paletteSize <= 0) return 0;
        String s = seed != null ? seed : "";
        int h = 0;
        for (int i = 0; i < s.length(); i++) {
            h = h * 31 + s.charAt(i);
        }
        return Math.abs(h % paletteSize);
    }

    public static int[] computeThumbnailSize(int imgW, int imgH, int maxW, int maxH, int minDim) {
        if (imgW <= 0 || imgH <= 0) {
            return new int[]{Math.min(maxW, 180), Math.min(maxH, 140)};
        }
        float ratio = (float) imgW / (float) imgH;
        int w;
        int h;
        if (ratio >= 1.0f) {
            w = maxW;
            h = Math.round(maxW / ratio);
            if (h > maxH) {
                h = maxH;
                w = Math.round(maxH * ratio);
            }
        } else {
            h = maxH;
            w = Math.round(maxH * ratio);
            if (w > maxW) {
                w = maxW;
                h = Math.round(maxW / ratio);
            }
        }
        w = Math.max(minDim, Math.min(maxW, w));
        h = Math.max(minDim, Math.min(maxH, h));
        return new int[]{w, h};
    }

    public static String nowIsoUtc() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        return sdf.format(new Date());
    }

    public static long parseIsoTimestampMillis(String raw) {
        Date d = parseIsoTimestamp(raw);
        return d != null ? d.getTime() : 0L;
    }

    private static Date parseIsoTimestamp(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        String normalized = s.replace('T', ' ');
        TimeZone tz = TimeZone.getDefault();
        if (normalized.endsWith("Z") || normalized.endsWith("z")) {
            normalized = normalized.substring(0, normalized.length() - 1).trim();
            tz = TimeZone.getTimeZone("UTC");
        } else {
            int tzIdx = Math.max(normalized.lastIndexOf('+'), normalized.lastIndexOf('-'));
            if (tzIdx >= 16) {
                String offset = normalized.substring(tzIdx).trim();
                if (offset.length() == 6 && offset.charAt(3) == ':') {
                    tz = TimeZone.getTimeZone("GMT" + offset);
                    normalized = normalized.substring(0, tzIdx).trim();
                } else if (offset.length() == 5) {
                    tz = TimeZone.getTimeZone("GMT" + offset.substring(0, 3) + ":" + offset.substring(3));
                    normalized = normalized.substring(0, tzIdx).trim();
                }
            }
        }
        int dot = normalized.indexOf('.');
        if (dot > 0) {
            normalized = normalized.substring(0, dot);
        }
        String pattern = normalized.length() >= 19 ? "yyyy-MM-dd HH:mm:ss" : (normalized.length() >= 16 ? "yyyy-MM-dd HH:mm" : "");
        if (pattern.isEmpty()) return null;
        try {
            SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.ROOT);
            sdf.setTimeZone(tz);
            return sdf.parse(normalized);
        } catch (Exception e) {
            return null;
        }
    }

    public static String formatRoomTime(String raw, long nowMs) {
        if (raw == null || raw.trim().isEmpty()) return "";
        Date parsed = parseIsoTimestamp(raw);
        if (parsed != null) {
            Calendar msgCal = Calendar.getInstance();
            msgCal.setTime(parsed);
            Calendar nowCal = Calendar.getInstance();
            nowCal.setTimeInMillis(nowMs);
            if (msgCal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR)
                    && msgCal.get(Calendar.DAY_OF_YEAR) == nowCal.get(Calendar.DAY_OF_YEAR)) {
                return String.format(Locale.ROOT, "%02d:%02d",
                        msgCal.get(Calendar.HOUR_OF_DAY), msgCal.get(Calendar.MINUTE));
            }
            Calendar yest = (Calendar) nowCal.clone();
            yest.add(Calendar.DAY_OF_YEAR, -1);
            if (msgCal.get(Calendar.YEAR) == yest.get(Calendar.YEAR)
                    && msgCal.get(Calendar.DAY_OF_YEAR) == yest.get(Calendar.DAY_OF_YEAR)) {
                return "昨天";
            }
            return String.format(Locale.ROOT, "%02d-%02d",
                    msgCal.get(Calendar.MONTH) + 1, msgCal.get(Calendar.DAY_OF_MONTH));
        }
        String fallback = formatTimestamp(raw);
        int sp = fallback.indexOf(' ');
        return sp > 0 ? fallback.substring(0, sp) : fallback;
    }

    public static String formatTimestamp(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        Date parsed = parseIsoTimestamp(s);
        if (parsed != null) {
            Calendar cal = Calendar.getInstance();
            cal.setTime(parsed);
            return String.format(Locale.ROOT, "%02d-%02d %02d:%02d",
                    cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH),
                    cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));
        }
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
