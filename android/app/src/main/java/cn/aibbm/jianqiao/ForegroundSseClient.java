package cn.aibbm.jianqiao;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class ForegroundSseClient {
    public interface Listener {
        void onMessageEvent(String roomToken, String roomName, Models.ChatMessage message);
        void onMessageDeletedEvent(String roomToken, long messageId);
        void onReadEvent(String roomToken, long lastReadMsgId, int unreadCount);
        void onReadReceiptEvent(Models.ReadReceiptEvent event);
        void onPresenceEvent(String roomToken, int totalCount, int onlineCount, int offlineCount);
        void onAuthExpired();
    }

    private final Context appCtx;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean started = false;
    private volatile boolean isAdmin = false;
    private volatile Listener listener;
    private volatile HttpURLConnection activeConn;
    private Thread worker;

    public ForegroundSseClient(Context ctx, Listener listener) {
        this.appCtx = ctx.getApplicationContext();
        this.listener = listener;
    }

    public synchronized void start(boolean isAdmin) {
        this.isAdmin = isAdmin;
        if (started) {
            interruptConnection();
            return;
        }
        started = true;
        worker = new Thread(this::runLoop, "ForegroundSSE");
        worker.start();
    }

    public synchronized void stop() {
        started = false;
        interruptConnection();
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    private void interruptConnection() {
        HttpURLConnection conn = activeConn;
        if (conn != null) {
            new Thread(() -> {
                try {
                    conn.disconnect();
                } catch (Exception ignored) {}
            }).start();
        }
    }

    private void runLoop() {
        long backoffMs = 2000L;
        while (started) {
            try {
                if (!ApiClient.hasAnySession(appCtx)) {
                    sleepQuiet(3000L);
                    continue;
                }
                String baseUrl = AppState.BASE_URL + (isAdmin ? "/api/admin/events" : "/api/users/events");
                String url = RoomMembersHelper.appendClientTypeQuery(baseUrl, RoomMembersHelper.CLIENT_TYPE_ANDROID);
                backoffMs = 2000L;
                stream(url);
            } catch (Exception ignored) {}

            if (!started) break;
            sleepQuiet(backoffMs);
            backoffMs = Math.min(backoffMs * 2L, 30000L);
        }
    }

    private void stream(String sseUrl) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(sseUrl).openConnection();
        activeConn = conn;
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(70000);
            conn.setRequestProperty("Accept", "text/event-stream");
            conn.setRequestProperty("Cache-Control", "no-cache");
            ApiClient.applyAuthHeaders(appCtx, conn);
            conn.setRequestProperty("User-Agent", "WebChatAndroid/2.0");

            int code = conn.getResponseCode();
            if (code == 401) {
                started = false;
                if (listener != null) {
                    mainHandler.post(listener::onAuthExpired);
                }
                return;
            }
            if (code != 200) return;

            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                String eventType = "message";
                StringBuilder dataBuf = new StringBuilder();
                while (started && (line = br.readLine()) != null) {
                    if (line.isEmpty()) {
                        if (dataBuf.length() > 0) {
                            dispatchEvent(eventType, dataBuf.toString());
                            dataBuf.setLength(0);
                        }
                        eventType = "message";
                        continue;
                    }
                    if (line.startsWith("event:")) {
                        eventType = line.substring(6).trim();
                    } else if (line.startsWith("data:")) {
                        if (dataBuf.length() > 0) dataBuf.append('\n');
                        dataBuf.append(line.substring(5).trim());
                    }
                }
            }
        } finally {
            activeConn = null;
            try {
                conn.disconnect();
            } catch (Exception ignored) {}
        }
    }

    private void dispatchEvent(String eventType, String rawJson) {
        try {
            JSONObject ev = new JSONObject(rawJson);
            String roomToken = ev.optString("room_token", "");
            if ("presence".equalsIgnoreCase(eventType)
                    || (!ev.has("message") && !ev.has("last_read_msg_id")
                    && (ev.has("total_count") || ev.has("member_count")) && ev.has("online_count"))) {
                Models.PresenceEvent presence = RoomMembersHelper.parsePresenceEventJson(rawJson);
                if (presence != null && !presence.roomToken.isEmpty() && listener != null) {
                    mainHandler.post(() -> listener.onPresenceEvent(
                            presence.roomToken,
                            presence.totalCount,
                            presence.onlineCount,
                            presence.offlineCount
                    ));
                }
                return;
            }

            if ("read_receipt".equalsIgnoreCase(eventType)
                    || (!ev.has("message") && ev.has("member_id") && ev.has("last_read_msg_id"))) {
                Models.ReadReceiptEvent receipt = ReadReceiptHelper.parseReadReceiptEventJson(rawJson);
                if (receipt != null && !receipt.roomToken.isEmpty() && listener != null) {
                    mainHandler.post(() -> listener.onReadReceiptEvent(receipt));
                }
                return;
            }

            if ("message_deleted".equalsIgnoreCase(eventType)
                    || (!ev.has("message") && !ev.has("last_read_msg_id") && ev.has("message_id"))) {
                Models.MessageDeletedEvent deleted = ReadReceiptHelper.parseMessageDeletedEventJson(rawJson);
                if (deleted != null && !deleted.roomToken.isEmpty() && deleted.messageId > 0L && listener != null) {
                    mainHandler.post(() -> listener.onMessageDeletedEvent(deleted.roomToken, deleted.messageId));
                }
                return;
            }

            if ("read".equalsIgnoreCase(eventType) || (!ev.has("message") && ev.has("last_read_msg_id"))) {
                long lastReadId = ev.optLong("last_read_msg_id", 0L);
                int unreadCount = ev.optInt("unread_count", 0);
                if (!roomToken.isEmpty() && listener != null) {
                    mainHandler.post(() -> listener.onReadEvent(roomToken, lastReadId, unreadCount));
                }
                return;
            }

            JSONObject msgObj = ev.optJSONObject("message");
            if (msgObj != null && !roomToken.isEmpty()) {
                String roomName = ev.optString("room_name", "");
                Models.ChatMessage msg = Models.parseMessageJson(msgObj, roomToken);
                if (listener != null) {
                    mainHandler.post(() -> listener.onMessageEvent(roomToken, roomName, msg));
                }
            }
        } catch (Exception ignored) {}
    }

    private void sleepQuiet(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.interrupted();
        }
    }
}
