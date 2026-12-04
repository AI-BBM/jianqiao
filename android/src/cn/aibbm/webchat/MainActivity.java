package cn.aibbm.webchat;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements ForegroundSseClient.Listener {
    private static final int REQ_PICK_FILE = 1001;
    private static final int REQ_NOTIF_PERMISSION = 1002;
    private static final long AUTO_UPDATE_INTERVAL_MS = 30L * 60L * 1000L;
    private static final int PAGE_LIMIT = 50;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioPool = Executors.newFixedThreadPool(3);
    private long lastUpdateCheckMs = 0L;
    private final Runnable periodicUpdateTask = new PeriodicUpdateTask(this);

    private static final class PeriodicUpdateTask implements Runnable {
        private final MainActivity act;

        PeriodicUpdateTask(MainActivity act) {
            this.act = act;
        }

        @Override
        public void run() {
            if (!act.isFinishing() && !act.isDestroyed()) {
                act.lastUpdateCheckMs = System.currentTimeMillis();
                AppUpdater.checkForUpdate(act, false);
                act.uiHandler.postDelayed(this, AUTO_UPDATE_INTERVAL_MS);
            }
        }
    }

    private static final class LoginCallbacks implements LoginView.Callback {
        private final MainActivity act;

        LoginCallbacks(MainActivity act) {
            this.act = act;
        }

        @Override
        public void onRequestSmsCode(String phone) {
            act.performRequestSmsCode(phone);
        }

        @Override
        public void onSubmitUserSms(String phone, String code, String nickname) {
            act.performUserSmsLogin(phone, code, nickname);
        }

        @Override
        public void onSubmitAdmin(String staffName, String password) {
            act.performAdminLogin(staffName, password);
        }
    }

    private static final class RoomListCallbacks implements RoomListView.Callback {
        private final MainActivity act;

        RoomListCallbacks(MainActivity act) {
            this.act = act;
        }

        @Override
        public void onRoomClick(Models.RoomInfo room) {
            act.openRoom(room.token, room.displayName(), room.customerPhone);
        }

        @Override
        public void onRoomLongClick(Models.RoomInfo room) {
            boolean pinned = ApiClient.togglePinnedRoom(act, room.token);
            Toast.makeText(act, pinned ? "已置入常用会话" : "已取消常用置顶", Toast.LENGTH_SHORT).show();
            act.renderRoomList();
        }

        @Override
        public void onScanQrClick() {
            if (act.authState.authenticated) {
                QrScanActivity.start(act, act.authState.isAdmin);
            }
        }

        @Override
        public void onRefreshClick() {
            act.refreshRooms(true);
        }

        @Override
        public void onUpdateCheckClick() {
            AppUpdater.checkForUpdate(act, true);
        }

        @Override
        public void onLogoutClick() {
            act.confirmLogout();
        }
    }

    private static final class ChatCallbacks implements ChatView.Callback {
        private final MainActivity act;

        ChatCallbacks(MainActivity act) {
            this.act = act;
        }

        @Override
        public void onBackClick() {
            act.closeChatToRoomList();
        }

        @Override
        public void onRefreshClick() {
            if (!act.chatView.getRoomToken().isEmpty()) {
                act.loadRoomMessages(act.chatView.getRoomToken(), 0L, false);
            }
        }

        @Override
        public void onLoadMoreClick(long beforeId) {
            if (!act.chatView.getRoomToken().isEmpty()) {
                act.loadRoomMessages(act.chatView.getRoomToken(), beforeId, true);
            }
        }

        @Override
        public void onSendText(String text) {
            act.sendText(text);
        }

        @Override
        public void onPickAttachment(int pickKind) {
            act.launchFilePicker(pickKind);
        }

        @Override
        public void onOpenAttachment(Models.ChatMessage msg) {
            String url = msg.resolvedAttachmentUrl(act.chatView.getRoomToken());
            if (url.isEmpty()) {
                Toast.makeText(act, "附件链接不可用", Toast.LENGTH_SHORT).show();
                return;
            }
            DocumentViewerActivity.openAttachment(act, url, msg.attachmentName, msg.attachmentMime);
        }
    }

    private UiTheme theme;
    private FrameLayout rootLayout;
    private ProgressBar bootSpinner;
    private LoginView loginView;
    private RoomListView roomListView;
    private ChatView chatView;
    private ForegroundSseClient sseClient;

    private Models.AuthState authState = new Models.AuthState();
    private final List<Models.RoomInfo> cachedRooms = new ArrayList<>();
    private String pendingRoomToken = "";
    private boolean inChatScreen = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ApiClient.restoreCookiesFromPrefs(this);
        boolean night = isSystemNightMode();
        theme = new UiTheme(night);

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(theme.bgPrimary);

        loginView = new LoginView(this, theme, new LoginCallbacks(this));
        loginView.setVisibility(View.GONE);
        rootLayout.addView(loginView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        roomListView = new RoomListView(this, theme, new RoomListCallbacks(this));
        roomListView.setVisibility(View.GONE);
        rootLayout.addView(roomListView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        chatView = new ChatView(this, theme, new ChatCallbacks(this));
        chatView.setVisibility(View.GONE);
        rootLayout.addView(chatView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        bootSpinner = new ProgressBar(this);
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.gravity = Gravity.CENTER;
        rootLayout.addView(bootSpinner, spLp);

        setContentView(rootLayout);
        applySystemBarTheme(night);
        requestNotificationPermissionIfNeeded();

        sseClient = new ForegroundSseClient(this, this);
        pendingRoomToken = extractTokenFromIntent(getIntent());

        ChatPushService.startOrReconnect(this, false);
        AppUpdater.cleanupStaleApks(getApplicationContext());
        uiHandler.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed()) {
                lastUpdateCheckMs = System.currentTimeMillis();
                AppUpdater.checkForUpdate(MainActivity.this, false);
            }
        }, 1500L);
        uiHandler.postDelayed(periodicUpdateTask, AUTO_UPDATE_INTERVAL_MS);

        bootstrapAuth();
    }

    private void bootstrapAuth() {
        bootSpinner.setVisibility(View.VISIBLE);
        ioPool.execute(() -> {
            Models.AuthState st = ApiClient.fetchAuthState(MainActivity.this);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                bootSpinner.setVisibility(View.GONE);
                authState = st;
                if (st.authenticated) {
                    enterAuthenticatedApp(st);
                } else {
                    showLoginScreen();
                }
            });
        });
    }

    private void showLoginScreen() {
        inChatScreen = false;
        AppState.activeRoomToken = "";
        sseClient.stop();
        loginView.setVisibility(View.VISIBLE);
        roomListView.setVisibility(View.GONE);
        chatView.setVisibility(View.GONE);
    }

    private void enterAuthenticatedApp(Models.AuthState st) {
        roomListView.setIdentity(st.displayIdentity());
        loginView.setVisibility(View.GONE);
        if (!inChatScreen) {
            roomListView.setVisibility(View.VISIBLE);
            chatView.setVisibility(View.GONE);
        }
        ChatPushService.startOrReconnect(getApplicationContext(), true);
        sseClient.start(st.isAdmin);

        if (!st.isAdmin && !st.userRooms.isEmpty()) {
            cachedRooms.clear();
            cachedRooms.addAll(st.userRooms);
            renderRoomList();
        }
        refreshRooms(false);

        if (pendingRoomToken != null && !pendingRoomToken.isEmpty()) {
            String tok = pendingRoomToken;
            pendingRoomToken = "";
            openRoom(tok, "", "");
        }
    }

    private void performRequestSmsCode(String phone) {
        loginView.setSmsSending(true);
        ioPool.execute(() -> {
            try {
                Models.SmsSendResult res = ApiClient.sendUserSmsCode(MainActivity.this, phone);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    loginView.setSmsSending(false);
                    int cd = res.effectiveCooldownSeconds();
                    if (cd > 0) {
                        loginView.startSmsCooldown(cd);
                    }
                    if (res.ok) {
                        String masked = !res.phoneMasked.isEmpty() ? res.phoneMasked : phone;
                        int mins = Math.max(1, res.expiresIn / 60);
                        loginView.showInfo("验证码已发送至 " + masked + "，" + mins + " 分钟内有效");
                    } else {
                        loginView.showError(res.errorMessage);
                    }
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    loginView.setSmsSending(false);
                    loginView.showError("网络异常：" + e.getMessage());
                });
            }
        });
    }

    private void performUserSmsLogin(String phone, String code, String nickname) {
        loginView.setLoading(true);
        ioPool.execute(() -> {
            try {
                Models.SmsLoginResult res = ApiClient.userSmsLogin(MainActivity.this, phone, code, nickname);
                if (!res.ok) {
                    uiHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        loginView.setLoading(false);
                        loginView.showError(res.errorMessage);
                    });
                    return;
                }
                Models.AuthState st = ApiClient.fetchAuthState(MainActivity.this);
                final Models.AuthState finalState = st.authenticated ? st : res.authState;
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    loginView.setLoading(false);
                    if (finalState.authenticated) {
                        authState = finalState;
                        enterAuthenticatedApp(finalState);
                    } else {
                        loginView.showError("登录凭证校验失败，请重试");
                    }
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    loginView.setLoading(false);
                    loginView.showError("网络异常：" + e.getMessage());
                });
            }
        });
    }

    private void handleAuthExpired(String message) {
        if (isFinishing() || isDestroyed()) return;
        ApiClient.clearSession(this);
        authState = new Models.AuthState();
        cachedRooms.clear();
        ChatPushService.startOrReconnect(getApplicationContext(), true);
        showLoginScreen();
        loginView.showError(message != null && !message.trim().isEmpty() ? message : "登录状态已过期，请重新登录");
    }

    private void performAdminLogin(String staffName, String password) {
        loginView.setLoading(true);
        ioPool.execute(() -> {
            try {
                ApiClient.HttpResult res = ApiClient.adminLogin(MainActivity.this, staffName, password);
                if (!res.isOk()) {
                    String err = res.optErrorMessage("管理员登录失败");
                    uiHandler.post(() -> {
                        loginView.setLoading(false);
                        loginView.showError(err);
                    });
                    return;
                }
                Models.AuthState st = ApiClient.fetchAuthState(MainActivity.this);
                uiHandler.post(() -> {
                    loginView.setLoading(false);
                    if (st.authenticated) {
                        authState = st;
                        enterAuthenticatedApp(st);
                    } else {
                        loginView.showError("管理员会话校验失败，请重试");
                    }
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    loginView.setLoading(false);
                    loginView.showError("网络异常：" + e.getMessage());
                });
            }
        });
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("退出登录")
                .setMessage("确定要退出当前账号吗？")
                .setPositiveButton("退出", (d, w) -> {
                    boolean wasAdmin = authState.isAdmin;
                    ioPool.execute(() -> {
                        ApiClient.logout(MainActivity.this, wasAdmin);
                        uiHandler.post(() -> {
                            authState = new Models.AuthState();
                            cachedRooms.clear();
                            ChatPushService.startOrReconnect(getApplicationContext(), true);
                            showLoginScreen();
                        });
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void refreshRooms(boolean showToast) {
        if (!authState.authenticated) return;
        ioPool.execute(() -> {
            try {
                List<Models.RoomInfo> rooms = ApiClient.fetchRooms(MainActivity.this, authState.isAdmin);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    cachedRooms.clear();
                    cachedRooms.addAll(rooms);
                    renderRoomList();
                    if (showToast) {
                        Toast.makeText(MainActivity.this, "会话列表已刷新", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> handleAuthExpired(e.getMessage()));
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (showToast) {
                        Toast.makeText(MainActivity.this, e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void renderRoomList() {
        Set<String> pinned = ApiClient.getPinnedRoomTokens(this);
        roomListView.updateRooms(cachedRooms, pinned);
    }

    private void openRoom(String roomToken, String titleHint, String subtitleHint) {
        if (roomToken == null || roomToken.isEmpty()) return;
        inChatScreen = true;
        AppState.activeRoomToken = roomToken;

        String title = titleHint;
        String subtitle = subtitleHint;
        if (title == null || title.isEmpty()) {
            for (Models.RoomInfo r : cachedRooms) {
                if (roomToken.equals(r.token)) {
                    title = r.displayName();
                    subtitle = r.customerPhone;
                    break;
                }
            }
        }
        chatView.configure(roomToken, title != null && !title.isEmpty() ? title : "会话", subtitle, authState.isAdmin);
        chatView.setMessages(new ArrayList<>(), false);
        chatView.setHasMore(false);

        loginView.setVisibility(View.GONE);
        roomListView.setVisibility(View.GONE);
        chatView.setVisibility(View.VISIBLE);

        // Fetch latest room info & history
        ioPool.execute(() -> {
            try {
                Models.RoomInfo info = ApiClient.fetchRoomInfo(MainActivity.this, roomToken);
                uiHandler.post(() -> {
                    if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                        chatView.configure(roomToken, info.displayName(), info.customerPhone, authState.isAdmin);
                    }
                });
            } catch (Exception ignored) {}
        });
        loadRoomMessages(roomToken, 0L, false);
    }

    private void closeChatToRoomList() {
        inChatScreen = false;
        AppState.activeRoomToken = "";
        chatView.hidePlusPanel();
        chatView.setVisibility(View.GONE);
        roomListView.setVisibility(View.VISIBLE);
        refreshRooms(false);
    }

    private void loadRoomMessages(String roomToken, long beforeId, boolean prepend) {
        ioPool.execute(() -> {
            try {
                List<Models.ChatMessage> list = ApiClient.fetchMessages(MainActivity.this, roomToken, PAGE_LIMIT, beforeId, 0L);
                uiHandler.post(() -> {
                    if (!inChatScreen || !roomToken.equals(chatView.getRoomToken())) return;
                    if (prepend) {
                        chatView.prependMessages(list);
                        chatView.setHasMore(list.size() >= PAGE_LIMIT);
                    } else {
                        chatView.setMessages(list, true);
                        chatView.setHasMore(list.size() >= PAGE_LIMIT);
                        long latestId = chatView.getLatestMessageId();
                        markRoomReadAsync(roomToken, latestId);
                    }
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> handleAuthExpired(e.getMessage()));
            } catch (Exception e) {
                uiHandler.post(() -> Toast.makeText(MainActivity.this, "加载消息失败：" + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void markRoomReadAsync(String roomToken, long lastReadMsgId) {
        if (roomToken == null || roomToken.isEmpty()) return;
        // Optimistically clear local unread count monotonically
        for (Models.RoomInfo r : cachedRooms) {
            if (roomToken.equals(r.token)) {
                r.applyReadMonotonic(lastReadMsgId, 0);
                break;
            }
        }
        renderRoomList();
        ioPool.execute(() -> {
            Models.ReadSyncResult synced = ApiClient.markRoomRead(MainActivity.this, authState.isAdmin, roomToken, lastReadMsgId);
            if (synced != null && synced.ok) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    for (Models.RoomInfo r : cachedRooms) {
                        if (roomToken.equals(r.token)) {
                            if (r.applyReadMonotonic(synced.lastReadMsgId, synced.unreadCount)) {
                                renderRoomList();
                            }
                            break;
                        }
                    }
                });
            }
        });
    }

    private void sendText(String text) {
        String roomToken = chatView.getRoomToken();
        if (roomToken.isEmpty()) return;
        chatView.setSending(true);
        ioPool.execute(() -> {
            try {
                Models.ChatMessage sent = ApiClient.sendTextMessage(MainActivity.this, roomToken, text, authState.isAdmin);
                uiHandler.post(() -> {
                    chatView.setSending(false);
                    chatView.clearInput();
                    if (sent != null) {
                        chatView.appendOrUpdateMessage(sent);
                        markRoomReadAsync(roomToken, sent.id);
                    } else {
                        loadRoomMessages(roomToken, 0L, false);
                    }
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> {
                    chatView.setSending(false);
                    handleAuthExpired(e.getMessage());
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    chatView.setSending(false);
                    Toast.makeText(MainActivity.this, "发送失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void launchFilePicker(int pickKind) {
        chatView.hidePlusPanel();
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(ChatComposerState.mimeTypeForPickKind(pickKind));
        try {
            startActivityForResult(Intent.createChooser(intent, ChatComposerState.chooserTitleForPickKind(pickKind)), REQ_PICK_FILE);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    private void uploadAttachmentUri(Uri uri) {
        String roomToken = chatView.getRoomToken();
        if (uri == null || roomToken.isEmpty()) return;
        chatView.hidePlusPanel();
        chatView.setSending(true);
        Toast.makeText(this, "正在发送附件...", Toast.LENGTH_SHORT).show();
        ioPool.execute(() -> {
            try {
                String fileName = queryFileName(uri);
                String mime = getContentResolver().getType(uri);
                if (mime == null || mime.isEmpty()) {
                    mime = AppState.resolveMimeType(fileName, "application/octet-stream");
                }
                byte[] data;
                try (InputStream in = getContentResolver().openInputStream(uri);
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    if (in == null) throw new IllegalStateException("无法读取所选文件");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        bos.write(buf, 0, n);
                    }
                    data = bos.toByteArray();
                }
                Models.ChatMessage sent = ApiClient.sendFileMessage(MainActivity.this, roomToken, fileName, mime, data, authState.isAdmin);
                uiHandler.post(() -> {
                    chatView.setSending(false);
                    if (sent != null) {
                        chatView.appendOrUpdateMessage(sent);
                        markRoomReadAsync(roomToken, sent.id);
                    } else {
                        loadRoomMessages(roomToken, 0L, false);
                    }
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> {
                    chatView.setSending(false);
                    handleAuthExpired(e.getMessage());
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    chatView.setSending(false);
                    Toast.makeText(MainActivity.this, "附件发送失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private String queryFileName(Uri uri) {
        String name = "attachment";
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String v = c.getString(0);
                if (v != null && !v.trim().isEmpty()) {
                    name = v.trim();
                }
            }
        } catch (Exception ignored) {}
        return name;
    }

    @Override
    public void onMessageEvent(String roomToken, String roomName, Models.ChatMessage message) {
        if (isFinishing() || isDestroyed()) return;

        boolean viewingThisRoom = inChatScreen && roomToken.equals(chatView.getRoomToken());
        if (viewingThisRoom) {
            chatView.appendOrUpdateMessage(message);
            markRoomReadAsync(roomToken, message.id);
        }

        // Update cached room entry for instant badge & preview refresh
        Models.RoomInfo target = null;
        for (Models.RoomInfo r : cachedRooms) {
            if (roomToken.equals(r.token)) {
                target = r;
                break;
            }
        }
        if (target == null) {
            refreshRooms(false);
            return;
        }
        String preview = (message.content != null && !message.content.trim().isEmpty())
                ? message.content.trim()
                : (message.hasAttachment() ? ("[附件] " + message.attachmentName) : "新消息");
        target.lastPreview = preview;
        target.lastSenderName = message.senderName;
        target.lastSenderRole = message.senderRole;
        target.lastSenderId = message.senderId;
        target.lastMessageAt = message.createdAt;
        target.lastMessageId = Math.max(target.lastMessageId, message.id);
        target.messageCount += 1;

        boolean isSelfOrStaffOwn = (authState.isAdmin && "staff".equalsIgnoreCase(message.senderRole))
                || (!authState.isAdmin && "customer".equalsIgnoreCase(message.senderRole) && !authState.userId.isEmpty() && message.senderId.equals(authState.userId));
        boolean alreadyRead = message.id > 0L && message.id <= target.lastReadMsgId;
        if (!viewingThisRoom && !isSelfOrStaffOwn && !alreadyRead) {
            target.unreadCount += 1;
        } else if (viewingThisRoom) {
            target.applyReadMonotonic(message.id, 0);
        }

        // Move updated room to top of list
        cachedRooms.remove(target);
        cachedRooms.add(0, target);
        renderRoomList();
    }

    @Override
    public void onReadEvent(String roomToken, long lastReadMsgId, int unreadCount) {
        if (isFinishing() || isDestroyed()) return;
        for (Models.RoomInfo r : cachedRooms) {
            if (roomToken.equals(r.token)) {
                if (r.applyReadMonotonic(lastReadMsgId, unreadCount)) {
                    renderRoomList();
                }
                return;
            }
        }
    }

    @Override
    public void onAuthExpired() {
        handleAuthExpired("登录状态已过期，请重新登录");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String token = extractTokenFromIntent(intent);
        if (!token.isEmpty()) {
            if (authState.authenticated) {
                openRoom(token, "", "");
            } else {
                pendingRoomToken = token;
            }
        }
    }

    private String extractTokenFromIntent(Intent intent) {
        if (intent == null) return "";
        String extraUrl = intent.getStringExtra(AppState.EXTRA_TARGET_URL);
        if (extraUrl != null && !extraUrl.isEmpty()) {
            return AppState.extractRoomToken(extraUrl);
        }
        Uri data = intent.getData();
        if (data != null) {
            return AppState.extractRoomToken(data.toString());
        }
        return "";
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERMISSION);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppState.isForeground = true;
        if (authState.authenticated) {
            sseClient.start(authState.isAdmin);
            refreshRooms(false);
        }
        AppUpdater.resumePendingInstallIfAuthorized(this);
        long now = System.currentTimeMillis();
        if (lastUpdateCheckMs > 0L && now - lastUpdateCheckMs >= AUTO_UPDATE_INTERVAL_MS) {
            lastUpdateCheckMs = now;
            AppUpdater.checkForUpdate(this, false);
        }
    }

    @Override
    protected void onPause() {
        AppState.isForeground = false;
        sseClient.stop();
        ApiClient.flushCookies();
        super.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppUpdater.REQ_UNKNOWN_APP_SOURCES) {
            AppUpdater.onUnknownSourcesResult(this);
            return;
        }
        if (requestCode == REQ_PICK_FILE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                uploadAttachmentUri(uri);
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (inChatScreen) {
            if (chatView.handleBackPress()) {
                return;
            }
            closeChatToRoomList();
            return;
        }
        moveTaskToBack(true);
    }

    private boolean isSystemNightMode() {
        int uiMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void applySystemBarTheme(boolean isDark) {
        int bgColor = Color.parseColor(isDark ? "#111111" : "#EDEDED");
        int navColor = Color.parseColor(isDark ? "#191919" : "#F7F7F7");
        Window w = getWindow();
        if (w == null) return;
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(bgColor);
        w.setNavigationBarColor(navColor);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = w.getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(isDark ? 0 : mask, mask);
            }
        } else {
            View decor = w.getDecorView();
            if (decor != null) {
                int flags = decor.getSystemUiVisibility();
                if (isDark) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= 27) {
                        flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                } else {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= 27) {
                        flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                }
                decor.setSystemUiVisibility(flags);
            }
        }
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        if (loginView != null) loginView.destroy();
        if (sseClient != null) sseClient.stop();
        if (chatView != null) chatView.destroy();
        ioPool.shutdownNow();
        super.onDestroy();
    }
}
