package cn.aibbm.webchat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.webkit.CookieManager;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class ChatPushService extends Service {
    public static final String ACTION_START = "cn.aibbm.webchat.ACTION_START";
    public static final String ACTION_RECONNECT = "cn.aibbm.webchat.ACTION_RECONNECT";

    private static final String CHANNEL_SERVICE = "webchat_service";
    private static final String CHANNEL_MESSAGES = "webchat_messages";
    private static final int FOREGROUND_NOTIF_ID = 1001;

    private volatile boolean running = false;
    private volatile HttpURLConnection activeConn = null;
    private Thread workerThread = null;

    public static void startOrReconnect(Context ctx, boolean reconnect) {
        Intent intent = new Intent(ctx.getApplicationContext(), ChatPushService.class);
        intent.setAction(reconnect ? ACTION_RECONNECT : ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.getApplicationContext().startForegroundService(intent);
            } else {
                ctx.getApplicationContext().startService(intent);
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForegroundSafe();
        String action = intent != null ? intent.getAction() : ACTION_START;

        if (!running) {
            running = true;
            workerThread = new Thread(this::runLoop, "WebChatPushSSE");
            workerThread.start();
        } else if (ACTION_RECONNECT.equals(action)) {
            interruptConnection();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        interruptConnection();
        if (workerThread != null) {
            workerThread.interrupt();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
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
        Thread t = workerThread;
        if (t != null) {
            t.interrupt();
        }
    }

    private void ensureChannels() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel svcCh = new NotificationChannel(
                CHANNEL_SERVICE,
                "舰桥后台消息服务",
                NotificationManager.IMPORTANCE_MIN
        );
        svcCh.setDescription("保持与舰桥的实时连接，以便及时推送新消息");
        svcCh.setShowBadge(false);
        nm.createNotificationChannel(svcCh);

        NotificationChannel msgCh = new NotificationChannel(
                CHANNEL_MESSAGES,
                "舰桥新消息通知",
                NotificationManager.IMPORTANCE_HIGH
        );
        msgCh.setDescription("舰桥的新消息提醒（声音、震动与横幅弹窗）");
        msgCh.enableVibration(true);
        msgCh.enableLights(true);
        nm.createNotificationChannel(msgCh);
    }

    private void startForegroundSafe() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification notif = new Notification.Builder(this, CHANNEL_SERVICE)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("舰桥")
                .setContentText("已保持在线，新消息将实时提醒")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(FOREGROUND_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING);
        } else {
            startForeground(FOREGROUND_NOTIF_ID, notif);
        }
    }

    private void runLoop() {
        long backoffMs = 2000;
        while (running) {
            try {
                String cookies = CookieManager.getInstance().getCookie(AppState.BASE_URL);
                boolean isAdmin = cookies != null && cookies.contains("webchat_admin_session=");
                boolean isUser = !isAdmin && cookies != null && cookies.contains("webchat_user_session=");

                if (!isAdmin && !isUser) {
                    // Not logged in yet; sleep quietly until onAuthChanged wakes us
                    sleepInterruptible(12000);
                    continue;
                }

                String myStaffName = "";
                String myUserID = "";
                String sseUrl;
                if (isAdmin) {
                    JSONObject me = fetchJSON(AppState.BASE_URL + "/api/admin/me", cookies);
                    if (me == null || !me.optBoolean("authenticated", false)) {
                        sleepInterruptible(10000);
                        continue;
                    }
                    myStaffName = me.optString("staff_name", "");
                    sseUrl = AppState.BASE_URL + "/api/admin/events";
                } else {
                    JSONObject me = fetchJSON(AppState.BASE_URL + "/api/users/me", cookies);
                    if (me == null || !me.optBoolean("authenticated", false)) {
                        sleepInterruptible(10000);
                        continue;
                    }
                    JSONObject userObj = me.optJSONObject("user");
                    myUserID = userObj != null ? userObj.optString("user_id", "") : "";
                    sseUrl = AppState.BASE_URL + "/api/users/events";
                }

                backoffMs = 2000;
                streamSSE(sseUrl, cookies, isAdmin, myStaffName, myUserID);
            } catch (Exception ignored) {
                // Reconnect with exponential backoff
            }

            if (!running) break;
            sleepInterruptible(backoffMs);
            backoffMs = Math.min(backoffMs * 2, 30000);
        }
    }

    private void streamSSE(String sseUrl, String cookies, boolean isAdmin, String myStaffName, String myUserID) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(sseUrl).openConnection();
        activeConn = conn;
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(70000); // Server pings every 20s
            conn.setRequestProperty("Accept", "text/event-stream");
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("Cookie", cookies);
            conn.setRequestProperty("User-Agent", "WebChatAndroid/1.0");

            int code = conn.getResponseCode();
            if (code != 200) {
                return;
            }

            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                StringBuilder dataBuf = new StringBuilder();
                while (running && (line = br.readLine()) != null) {
                    if (line.isEmpty()) {
                        if (dataBuf.length() > 0) {
                            handleEventJSON(dataBuf.toString(), isAdmin, myStaffName, myUserID);
                            dataBuf.setLength(0);
                        }
                        continue;
                    }
                    if (line.startsWith("data:")) {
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

    private void handleEventJSON(String raw, boolean isAdmin, String myStaffName, String myUserID) {
        try {
            JSONObject ev = new JSONObject(raw);
            String roomToken = ev.optString("room_token", "");
            String roomName = ev.optString("room_name", "舰桥");
            JSONObject msg = ev.optJSONObject("message");
            if (msg == null || roomToken.isEmpty()) return;

            String senderRole = msg.optString("sender_role", "");
            String senderName = msg.optString("sender_name", "新消息");
            String senderId = msg.optString("sender_id", "");

            // Skip self-sent messages
            if (isAdmin && "staff".equals(senderRole) && senderName.equals(myStaffName)) {
                return;
            }
            if (!isAdmin && "customer".equals(senderRole) && !myUserID.isEmpty() && senderId.equals(myUserID)) {
                return;
            }

            // Skip heads-up notification if user is actively viewing this exact room right now
            if (AppState.isForeground && roomToken.equals(AppState.activeRoomToken)) {
                return;
            }

            String content = msg.optString("content", "").trim();
            String attName = msg.optString("attachment_name", "").trim();
            String body = !content.isEmpty() ? content : (!attName.isEmpty() ? ("[附件] " + attName) : "收到一条新消息");
            if (body.length() > 100) {
                body = body.substring(0, 100) + "...";
            }

            postMessageNotification(roomToken, roomName, senderName, body);
        } catch (Exception ignored) {}
    }

    private void postMessageNotification(String roomToken, String roomName, String senderName, String body) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.putExtra(AppState.EXTRA_TARGET_URL, AppState.BASE_URL + "/r/" + roomToken);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int notifId = (Math.abs(roomToken.hashCode()) % 100000) + 2000;
        PendingIntent pi = PendingIntent.getActivity(
                this, notifId, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification notif = new Notification.Builder(this, CHANNEL_MESSAGES)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(roomName + " · " + senderName)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .build();

        nm.notify(notifId, notif);
    }

    private JSONObject fetchJSON(String urlStr, String cookies) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Cookie", cookies);
            conn.setRequestProperty("User-Agent", "WebChatAndroid/1.0");
            if (conn.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            return new JSONObject(sb.toString());
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void sleepInterruptible(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.interrupted();
        }
    }
}
