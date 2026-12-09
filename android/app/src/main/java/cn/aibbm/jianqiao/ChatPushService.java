package cn.aibbm.jianqiao;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.service.notification.StatusBarNotification;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ChatPushService extends Service {
    public static final String ACTION_START = "cn.aibbm.jianqiao.ACTION_START";
    public static final String ACTION_RECONNECT = "cn.aibbm.jianqiao.ACTION_RECONNECT";

    private static final String CHANNEL_SERVICE = NotificationSyncHelper.CHANNEL_SERVICE;
    private static final String CHANNEL_MESSAGES = NotificationSyncHelper.CHANNEL_MESSAGES;
    private static final int FOREGROUND_NOTIF_ID = NotificationSyncHelper.FOREGROUND_NOTIF_ID;

    private volatile boolean running = false;
    private volatile boolean immediateReconnect = false;
    private volatile HttpURLConnection activeConn = null;
    private Thread workerThread = null;
    private ConnectivityManager.NetworkCallback networkCallback = null;
    private final AtomicBoolean seenInitialNetwork = new AtomicBoolean(false);

    public static void startOrReconnect(Context ctx, boolean reconnect) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        if (ApiClient.hasAnySession(appCtx)) {
            PushKeepAliveJobService.schedule(appCtx);
        }
        Intent intent = new Intent(appCtx, ChatPushService.class);
        intent.setAction(reconnect ? ACTION_RECONNECT : ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appCtx.startForegroundService(intent);
            } else {
                appCtx.startService(intent);
            }
        } catch (Throwable ignored) {
            // Safely handle Android 12+ ForegroundServiceStartNotAllowedException
        }
    }

    /**
     * Cancels the system status-bar message notification associated with [roomToken].
     * Never touches [FOREGROUND_NOTIF_ID].
     */
    public static void cancelRoomNotification(Context ctx, String roomToken) {
        if (ctx == null) return;
        int notifId = NotificationSyncHelper.notificationIdForRoom(roomToken);
        if (notifId < NotificationSyncHelper.MESSAGE_NOTIF_ID_MIN || notifId == FOREGROUND_NOTIF_ID) {
            return;
        }
        try {
            NotificationManager nm = (NotificationManager) ctx.getApplicationContext()
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(notifId);
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Cancels all active chat message notifications while strictly preserving the foreground
     * keep-alive service notification (FOREGROUND_NOTIF_ID = 1001 / CHANNEL_SERVICE).
     * Never calls NotificationManager.cancelAll().
     */
    public static void cancelAllMessageNotifications(Context ctx) {
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getApplicationContext()
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            StatusBarNotification[] active = nm.getActiveNotifications();
            if (active == null || active.length == 0) return;
            for (StatusBarNotification sbn : active) {
                if (sbn == null) continue;
                int id = sbn.getId();
                Notification notif = sbn.getNotification();
                String channelId = notif != null ? notif.getChannelId() : null;
                if (NotificationSyncHelper.isMessageNotification(id, channelId)) {
                    nm.cancel(sbn.getTag(), id);
                }
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Reconciles active message notifications against the synced room list:
     * cancels notifications for all rooms with zero unread count, and when total unread is 0
     * sweeps any orphaned message notifications (e.g. archived/removed rooms).
     */
    public static void reconcileRoomNotifications(Context ctx, List<Models.RoomInfo> rooms) {
        if (ctx == null || rooms == null || rooms.isEmpty()) return;
        List<String> toCancel = NotificationSyncHelper.roomsToCancelOnSync(rooms);
        for (String roomToken : toCancel) {
            cancelRoomNotification(ctx, roomToken);
        }
        if (NotificationSyncHelper.shouldCancelAllMessageNotifications(rooms)) {
            cancelAllMessageNotifications(ctx);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannels();
        registerNetworkCallback();
        if (ApiClient.hasAnySession(this)) {
            PushKeepAliveJobService.schedule(this);
        }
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
            immediateReconnect = true;
            interruptConnection();
        }
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        try {
            if (ApiClient.hasAnySession(this)) {
                PushKeepAliveJobService.schedule(this);
                startOrReconnect(this, false);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onDestroy() {
        running = false;
        unregisterNetworkCallback();
        interruptConnection();
        if (workerThread != null) {
            workerThread.interrupt();
        }
        super.onDestroy();
    }

    private void registerNetworkCallback() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            seenInitialNetwork.set(false);
            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    if (!seenInitialNetwork.getAndSet(true)) {
                        return;
                    }
                    if (running) {
                        immediateReconnect = true;
                        interruptConnection();
                    }
                }
            };
            cm.registerDefaultNetworkCallback(cb);
            networkCallback = cb;
        } catch (Throwable ignored) {}
    }

    private void unregisterNetworkCallback() {
        ConnectivityManager.NetworkCallback cb = networkCallback;
        networkCallback = null;
        if (cb == null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                cm.unregisterNetworkCallback(cb);
            }
        } catch (Throwable ignored) {}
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
                NotificationManager.IMPORTANCE_LOW
        );
        svcCh.setDescription("保持与舰桥的实时连接，以便及时推送新消息");
        svcCh.setShowBadge(false);
        svcCh.setSound(null, null);
        svcCh.enableVibration(false);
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

        Notification.Builder nb = new Notification.Builder(this, CHANNEL_SERVICE)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("舰桥")
                .setContentText("已保持在线，新消息将实时提醒")
                .setContentIntent(pi)
                .setOngoing(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            nb.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        Notification notif = nb.build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(FOREGROUND_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING);
        } else {
            startForeground(FOREGROUND_NOTIF_ID, notif);
        }
    }

    private void runLoop() {
        long backoffMs = KeepAliveHelper.INITIAL_RECONNECT_BACKOFF_MS;
        while (running) {
            try {
                String adminToken = ApiClient.getAdminSessionToken(this);
                String userToken = ApiClient.getUserSessionToken(this);
                boolean isAdmin = !adminToken.isEmpty();
                boolean isUser = !isAdmin && !userToken.isEmpty();

                if (!isAdmin && !isUser) {
                    // Not logged in yet; sleep quietly until onAuthChanged wakes us
                    sleepInterruptible(12000);
                    continue;
                }

                String myStaffName = "";
                String myUserID = "";
                String sseUrl;
                if (isAdmin) {
                    JSONObject me = fetchJSON(AppState.BASE_URL + "/api/admin/me");
                    if (me == null || !me.optBoolean("authenticated", false)) {
                        sleepInterruptible(10000);
                        continue;
                    }
                    myStaffName = me.optString("staff_name", "");
                    sseUrl = AppState.BASE_URL + "/api/admin/events";
                } else {
                    JSONObject me = fetchJSON(AppState.BASE_URL + "/api/users/me");
                    if (me == null || !me.optBoolean("authenticated", false)) {
                        sleepInterruptible(10000);
                        continue;
                    }
                    JSONObject userObj = me.optJSONObject("user");
                    myUserID = userObj != null ? userObj.optString("user_id", "") : "";
                    sseUrl = AppState.BASE_URL + "/api/users/events";
                }

                sseUrl = RoomMembersHelper.appendClientTypeQuery(sseUrl, RoomMembersHelper.CLIENT_TYPE_ANDROID);
                backoffMs = KeepAliveHelper.INITIAL_RECONNECT_BACKOFF_MS;
                streamSSE(sseUrl, isAdmin, myStaffName, myUserID);
            } catch (Exception ignored) {
                // Reconnect with exponential backoff
            }

            if (!running) break;
            if (immediateReconnect) {
                immediateReconnect = false;
                backoffMs = KeepAliveHelper.INITIAL_RECONNECT_BACKOFF_MS;
                continue;
            }
            sleepInterruptible(backoffMs);
            if (immediateReconnect) {
                immediateReconnect = false;
                backoffMs = KeepAliveHelper.INITIAL_RECONNECT_BACKOFF_MS;
            } else {
                backoffMs = KeepAliveHelper.nextReconnectBackoffMs(backoffMs);
            }
        }
    }

    private void streamSSE(String sseUrl, boolean isAdmin, String myStaffName, String myUserID) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(sseUrl).openConnection();
        activeConn = conn;
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(70000); // Server pings every 20s
            conn.setRequestProperty("Accept", "text/event-stream");
            conn.setRequestProperty("Cache-Control", "no-cache");
            ApiClient.applyAuthHeaders(this, conn);
            conn.setRequestProperty("User-Agent", "WebChatAndroid/2.0");

            int code = conn.getResponseCode();
            if (code != 200) {
                return;
            }

            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                String eventType = "message";
                StringBuilder dataBuf = new StringBuilder();
                while (running && (line = br.readLine()) != null) {
                    if (line.isEmpty()) {
                        if (dataBuf.length() > 0) {
                            handleEventJSON(eventType, dataBuf.toString(), isAdmin, myStaffName, myUserID);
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

    private void handleEventJSON(String eventType, String raw, boolean isAdmin, String myStaffName, String myUserID) {
        try {
            String cancelRoomToken = NotificationSyncHelper.parseReadEventRoomToCancel(eventType, raw);
            if (!cancelRoomToken.isEmpty()) {
                cancelRoomNotification(this, cancelRoomToken);
                return;
            }
            if ("read".equalsIgnoreCase(eventType)
                    || "read_receipt".equalsIgnoreCase(eventType)
                    || "message_deleted".equalsIgnoreCase(eventType)
                    || "presence".equalsIgnoreCase(eventType)) {
                return;
            }

            JSONObject ev = new JSONObject(raw);
            String roomToken = ev.optString("room_token", "");
            String roomName = ev.optString("room_name", "舰桥");
            JSONObject msg = ev.optJSONObject("message");
            if (msg == null || roomToken.isEmpty()) return;

            String senderRole = msg.optString("sender_role", "");
            String msgType = msg.optString("msg_type", "");
            String senderName = msg.optString("sender_name", "新消息");
            String senderId = msg.optString("sender_id", "");

            // Silently ignore system notice events (do not trigger heads-up push popups)
            if (KeepAliveHelper.isSystemNoticeEvent(senderRole, msgType)) {
                return;
            }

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

            String rawContent = msg.optString("content", "").trim();
            String content = MarkdownPreviewFormatter.formatPreview(rawContent);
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
        int notifId = NotificationSyncHelper.notificationIdForRoom(roomToken);
        if (notifId < NotificationSyncHelper.MESSAGE_NOTIF_ID_MIN || notifId == FOREGROUND_NOTIF_ID) {
            return;
        }

        PowerManager.WakeLock wakeLock = null;
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jianqiao:PushNotifyLock");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire(KeepAliveHelper.NOTIFY_WAKELOCK_TIMEOUT_MS);
            }
        } catch (Throwable ignored) {}

        try {
            Intent openIntent = new Intent(this, MainActivity.class);
            openIntent.putExtra(AppState.EXTRA_TARGET_URL, AppState.BASE_URL + "/r/" + roomToken);
            openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);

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
        } finally {
            if (wakeLock != null) {
                try {
                    if (wakeLock.isHeld()) {
                        wakeLock.release();
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    private JSONObject fetchJSON(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            ApiClient.applyAuthHeaders(this, conn);
            conn.setRequestProperty("User-Agent", "WebChatAndroid/2.0");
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
