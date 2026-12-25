package cn.aibbm.jianqiao;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements ForegroundSseClient.Listener {
    // Request codes shared with MainActivity.onActivityResult / onRequestPermissionsResult.
    // NOTE: 1003 is reserved by AppUpdater.REQ_UNKNOWN_APP_SOURCES — keep all REQ_* codes strictly unique.
    static final int REQ_PICK_FILE = 1001;
    static final int REQ_NOTIF_PERMISSION = 1002;
    static final int REQ_CAMERA_CAPTURE = 1004;
    static final int REQ_CAMERA_PERMISSION = 1005;
    static final int REQ_PICK_IMAGE_MULTI = 1006;
    private static final String STATE_PENDING_CAMERA_PATH = "state_pending_camera_path";
    private static final String STATE_PENDING_CAMERA_ROOM = "state_pending_camera_room";
    private static final long AUTO_UPDATE_INTERVAL_MS = 30L * 60L * 1000L;
    private static final int PAGE_LIMIT = 50;
    private static final int BOTTOM_TAB_MESSAGES = 0;
    private static final int BOTTOM_TAB_CONFIG = 1;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioPool = Executors.newFixedThreadPool(4);
    private final ExecutorService sendPool = Executors.newFixedThreadPool(3);
    private LocalCacheDb cacheDb;
    private String downgradedAccountKey = "";
    private boolean offlineToastShown = false;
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
        public void onSubmitSmsLogin(String phone, String code) {
            act.performUnifiedSmsLogin(phone, code);
        }

        @Override
        public void onPhoneChanged(String phone) {
            act.onLoginPhoneChanged(phone);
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
            act.showRoomPinDialog(room);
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
    }

    private static final class ConfigCallbacks implements ConfigView.Callback {
        private final MainActivity act;

        ConfigCallbacks(MainActivity act) {
            this.act = act;
        }

        @Override
        public void onScanQrClick() {
            if (act.authState.authenticated) {
                QrScanActivity.start(act, act.authState.isAdmin);
            }
        }

        @Override
        public void onReconnectPushClick() {
            ChatPushService.startOrReconnect(act.getApplicationContext(), true);
            if (act.authState.authenticated) {
                act.sseClient.start(act.authState.isAdmin);
            }
            Toast.makeText(act, "已重连实时推送通道", Toast.LENGTH_SHORT).show();
            act.configView.refreshDynamicStatuses();
        }

        @Override
        public void onClearCacheClick() {
            act.confirmClearCache();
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
        public void onMoreClick() {
            act.openRoomMembersDialog();
        }

        @Override
        public void onRefreshClick() {
            if (!act.chatView.getRoomToken().isEmpty()) {
                act.syncRoomMessagesIncremental(act.chatView.getRoomToken(), true);
            }
        }

        @Override
        public void onClearCacheClick() {
            act.confirmClearCache();
        }

        @Override
        public void onLoadMoreClick(long beforeId) {
            if (!act.chatView.getRoomToken().isEmpty()) {
                act.loadOlderRoomMessages(act.chatView.getRoomToken(), beforeId);
            }
        }

        @Override
        public void onSendText(String text, long replyToId, String visibility) {
            act.sendText(text, replyToId, visibility);
        }

        @Override
        public void onPickAttachment(int pickKind) {
            act.launchFilePicker(pickKind);
        }

        @Override
        public void onOpenAttachment(Models.ChatMessage msg) {
            String url = msg.resolvedAttachmentUrl(act.chatView.getRoomToken());
            if (!url.isEmpty()) {
                DocumentViewerActivity.openAttachment(act, url, msg.attachmentName, msg.attachmentMime);
                return;
            }
            String localPath = msg.localAttachmentPath != null ? msg.localAttachmentPath.trim() : "";
            if (!localPath.isEmpty()) {
                File f = new File(localPath);
                if (f.isFile()) {
                    DocumentViewerActivity.openLocalFile(act, f, msg.attachmentName, msg.attachmentMime);
                    return;
                }
            }
            Toast.makeText(act, "附件链接不可用", Toast.LENGTH_SHORT).show();
        }

        @Override
        public void onFailedMessageClick(Models.ChatMessage msg) {
            act.showFailedMessageActionDialog(msg);
        }

        @Override
        public void onReadReceiptClick(Models.ChatMessage msg) {
            act.openReadReceiptDialog(msg);
        }

        @Override
        public void onDeleteMessage(Models.ChatMessage msg) {
            act.confirmDeleteMessage(msg);
        }
    }

    private UiTheme theme;
    private FrameLayout rootLayout;
    private ProgressBar bootSpinner;
    private LoginView loginView;
    private LinearLayout mainShell;
    private RoomListView roomListView;
    private ConfigView configView;
    private ChatView chatView;

    // Bottom navigation views
    private UiIcons.IconView navMsgIcon;
    private TextView navMsgLabel;
    private TextView navMsgBadge;
    private UiIcons.IconView navConfigIcon;
    private TextView navConfigLabel;
    private int activeBottomTab = BOTTOM_TAB_MESSAGES;

    private ForegroundSseClient sseClient;
    private Models.AuthState authState = new Models.AuthState();
    private final List<Models.RoomInfo> cachedRooms = new ArrayList<>();
    private String pendingRoomToken = "";
    private String pendingInvitePhone = "";
    private String pendingInviteInput = "";
    private boolean autoLandedSingleRoom = false;
    private boolean nicknameDialogShowing = false;
    private boolean inChatScreen = false;
    private boolean authBootstrapped = false;
    private RoomMembersDialog roomMembersDialog;
    private ReadReceiptDialog readReceiptDialog;
    private final Map<String, List<Models.RoomMember>> roomMembersByToken = new HashMap<>();
    private final Map<String, Models.RoomMember> roomAssistantByToken = new HashMap<>();
    private Runnable pendingPresenceRefreshTask;
    private IncomingShareHelper.StagedSharePayload pendingSharePayload;
    private ShareTargetDialog activeShareTargetDialog;
    private boolean stagingIncomingShare = false;
    private String pendingCameraCapturePath = "";
    private String pendingCameraRoomToken = "";
    private String pendingCameraPermissionRoomToken = "";
    private File deferredCameraCaptureFile;
    private Bitmap deferredCameraFallbackBitmap;
    private String deferredCameraRoomToken = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ApiClient.restoreCookiesFromPrefs(this);
        cacheDb = LocalCacheDb.getInstance(this);
        boolean night = isSystemNightMode();
        theme = new UiTheme(night);

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(theme.bgPrimary);

        loginView = new LoginView(this, theme, new LoginCallbacks(this));
        loginView.setVisibility(View.GONE);
        rootLayout.addView(loginView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Authenticated main shell: content tabs (消息 / 配置) + fixed classic bottom navigation bar
        mainShell = new LinearLayout(this);
        mainShell.setOrientation(LinearLayout.VERTICAL);
        mainShell.setBackgroundColor(theme.bgPrimary);
        mainShell.setVisibility(View.GONE);
        rootLayout.addView(mainShell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout tabContent = new FrameLayout(this);
        mainShell.addView(tabContent, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        roomListView = new RoomListView(this, theme, new RoomListCallbacks(this));
        tabContent.addView(roomListView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        configView = new ConfigView(this, theme, new ConfigCallbacks(this));
        configView.setVisibility(View.GONE);
        tabContent.addView(configView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View navDiv = new View(this);
        navDiv.setBackgroundColor(theme.divider);
        mainShell.addView(navDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout bottomNav = buildBottomNavBar();
        mainShell.addView(bottomNav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 56)));

        chatView = new ChatView(this, theme, new ChatCallbacks(this));
        chatView.setVisibility(View.GONE);
        rootLayout.addView(chatView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        bootSpinner = new ProgressBar(this);
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.gravity = Gravity.CENTER;
        rootLayout.addView(bootSpinner, spLp);

        setContentView(rootLayout);
        applySystemBarTheme(night);
        selectBottomTab(BOTTOM_TAB_MESSAGES);
        requestNotificationPermissionIfNeeded();

        sseClient = new ForegroundSseClient(this, this);
        pendingRoomToken = extractTokenFromIntent(getIntent());
        if (savedInstanceState != null) {
            pendingCameraCapturePath = savedInstanceState.getString(STATE_PENDING_CAMERA_PATH, "");
            pendingCameraRoomToken = savedInstanceState.getString(STATE_PENDING_CAMERA_ROOM, "");
            if ((pendingRoomToken == null || pendingRoomToken.isEmpty())
                    && pendingCameraRoomToken != null && !pendingCameraRoomToken.isEmpty()) {
                pendingRoomToken = pendingCameraRoomToken;
            }
        }
        ioPool.execute(() -> {
            IncomingShareHelper.cleanupStaleCache(getApplicationContext());
            MediaPickerHelper.cleanupStaleCameraCaptures(
                    AttachmentContentProvider.cameraCapturesRoot(getApplicationContext())
            );
        });
        handlePossibleIncomingShare(getIntent());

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

    private LinearLayout buildBottomNavBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(theme.bgBottomBar);

        // Left tab: 消息
        LinearLayout msgTab = new LinearLayout(this);
        msgTab.setOrientation(LinearLayout.VERTICAL);
        msgTab.setGravity(Gravity.CENTER);
        msgTab.setOnClickListener(v -> selectBottomTab(BOTTOM_TAB_MESSAGES));
        bar.addView(msgTab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        FrameLayout msgIconWrap = new FrameLayout(this);
        msgTab.addView(msgIconWrap, new LinearLayout.LayoutParams(UiTheme.dp(this, 44), UiTheme.dp(this, 28)));

        navMsgIcon = UiIcons.create(this, UiIcons.ICON_NAV_MSG, theme.accentGreen, 1.8f);
        FrameLayout.LayoutParams miLp = new FrameLayout.LayoutParams(UiTheme.dp(this, 24), UiTheme.dp(this, 24));
        miLp.gravity = Gravity.CENTER;
        msgIconWrap.addView(navMsgIcon, miLp);

        navMsgBadge = new TextView(this);
        navMsgBadge.setTextSize(10);
        navMsgBadge.setTypeface(Typeface.DEFAULT_BOLD);
        navMsgBadge.setTextColor(Color.WHITE);
        navMsgBadge.setGravity(Gravity.CENTER);
        navMsgBadge.setBackground(UiTheme.rounded(theme.badgeRed, UiTheme.dp(this, 8)));
        navMsgBadge.setMinWidth(UiTheme.dp(this, 16));
        navMsgBadge.setPadding(UiTheme.dp(this, 4), 0, UiTheme.dp(this, 4), 0);
        navMsgBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams mbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 16));
        mbLp.gravity = Gravity.TOP | Gravity.END;
        msgIconWrap.addView(navMsgBadge, mbLp);

        navMsgLabel = new TextView(this);
        navMsgLabel.setText("消息");
        navMsgLabel.setTextSize(11);
        navMsgLabel.setTextColor(theme.accentGreen);
        navMsgLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlLp.topMargin = UiTheme.dp(this, 1);
        msgTab.addView(navMsgLabel, mlLp);

        // Right tab: 配置
        LinearLayout cfgTab = new LinearLayout(this);
        cfgTab.setOrientation(LinearLayout.VERTICAL);
        cfgTab.setGravity(Gravity.CENTER);
        cfgTab.setOnClickListener(v -> selectBottomTab(BOTTOM_TAB_CONFIG));
        bar.addView(cfgTab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        FrameLayout cfgIconWrap = new FrameLayout(this);
        cfgTab.addView(cfgIconWrap, new LinearLayout.LayoutParams(UiTheme.dp(this, 44), UiTheme.dp(this, 28)));

        navConfigIcon = UiIcons.create(this, UiIcons.ICON_NAV_CONFIG, theme.textSecondary, 1.8f);
        FrameLayout.LayoutParams ciLp = new FrameLayout.LayoutParams(UiTheme.dp(this, 24), UiTheme.dp(this, 24));
        ciLp.gravity = Gravity.CENTER;
        cfgIconWrap.addView(navConfigIcon, ciLp);

        navConfigLabel = new TextView(this);
        navConfigLabel.setText("配置");
        navConfigLabel.setTextSize(11);
        navConfigLabel.setTextColor(theme.textSecondary);
        navConfigLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clLp.topMargin = UiTheme.dp(this, 1);
        cfgTab.addView(navConfigLabel, clLp);

        return bar;
    }

    private void selectBottomTab(int tab) {
        activeBottomTab = tab;
        boolean isMsg = tab == BOTTOM_TAB_MESSAGES;
        roomListView.setVisibility(isMsg ? View.VISIBLE : View.GONE);
        configView.setVisibility(isMsg ? View.GONE : View.VISIBLE);

        navMsgIcon.setIconColor(isMsg ? theme.accentGreen : theme.textSecondary);
        navMsgLabel.setTextColor(isMsg ? theme.accentGreen : theme.textSecondary);
        navMsgLabel.setTypeface(isMsg ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);

        navConfigIcon.setIconColor(!isMsg ? theme.accentGreen : theme.textSecondary);
        navConfigLabel.setTextColor(!isMsg ? theme.accentGreen : theme.textSecondary);
        navConfigLabel.setTypeface(!isMsg ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);

        if (!isMsg) {
            configView.bind(authState);
        }
    }

    private void downgradeStaleSendingOnce(String accountKey) {
        if (accountKey == null || accountKey.isEmpty()) return;
        if (accountKey.equals(downgradedAccountKey)) return;
        downgradedAccountKey = accountKey;
        cacheDb.downgradeAllSendingToFailed(accountKey, "发送中断，请点击重试");
    }

    private void bootstrapAuth() {
        Models.AuthState cachedIdentity = ApiClient.loadCachedAuthIdentity(this);
        if (cachedIdentity != null && cachedIdentity.authenticated) {
            // Instant offline-capable cold start: enter main shell with SQLite cache immediately,
            // then validate session online in background (only 401 kicks back to login).
            bootSpinner.setVisibility(View.GONE);
            authBootstrapped = true;
            authState = cachedIdentity;
            enterAuthenticatedApp(cachedIdentity);

            ioPool.execute(() -> {
                ApiClient.AuthFetchResult res = ApiClient.fetchAuthStateDetailed(MainActivity.this);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (res.decision == LocalSyncPolicy.AuthBootDecision.EXPIRED_401) {
                        handleAuthExpired("登录状态已过期，请重新登录");
                        return;
                    }
                    if (res.decision == LocalSyncPolicy.AuthBootDecision.ONLINE_OK && res.state.authenticated) {
                        offlineToastShown = false;
                        authState = res.state;
                        configView.bind(authState);
                        if (!res.state.isAdmin && !res.state.userRooms.isEmpty()) {
                            cachedRooms.clear();
                            cachedRooms.addAll(res.state.userRooms);
                            renderRoomList();
                            final String accKey = authState.accountKey();
                            final List<Models.RoomInfo> snapshot = new ArrayList<>(res.state.userRooms);
                            ioPool.execute(() -> cacheDb.replaceRooms(accKey, snapshot));
                        }
                        refreshRooms(false);
                        if (inChatScreen && !chatView.getRoomToken().isEmpty()) {
                            syncRoomMessagesIncremental(chatView.getRoomToken(), false);
                        }
                    } else if (res.decision == LocalSyncPolicy.AuthBootDecision.OFFLINE_CACHE_OK) {
                        if (!offlineToastShown) {
                            offlineToastShown = true;
                            Toast.makeText(MainActivity.this, "当前网络不可用，已加载本地离线缓存", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            });
            return;
        }

        if (!ApiClient.hasAnySession(this)) {
            bootSpinner.setVisibility(View.GONE);
            authBootstrapped = true;
            authState = new Models.AuthState();
            showLoginScreen();
            if (pendingSharePayload != null && !pendingSharePayload.isEmpty()) {
                Toast.makeText(MainActivity.this, "请先登录舰桥，登录后自动继续发送", Toast.LENGTH_LONG).show();
            }
            return;
        }

        bootSpinner.setVisibility(View.VISIBLE);
        ioPool.execute(() -> {
            ApiClient.AuthFetchResult res = ApiClient.fetchAuthStateDetailed(MainActivity.this);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                bootSpinner.setVisibility(View.GONE);
                authBootstrapped = true;
                if (res.decision == LocalSyncPolicy.AuthBootDecision.EXPIRED_401) {
                    handleAuthExpired("登录状态已过期，请重新登录");
                    return;
                }
                authState = res.state;
                if (res.state.authenticated) {
                    enterAuthenticatedApp(res.state);
                } else {
                    showLoginScreen();
                    if (pendingSharePayload != null && !pendingSharePayload.isEmpty()) {
                        Toast.makeText(MainActivity.this, "请先登录舰桥，登录后自动继续发送", Toast.LENGTH_LONG).show();
                    }
                }
            });
        });
    }

    private void showLoginScreen() {
        inChatScreen = false;
        autoLandedSingleRoom = false;
        pendingInvitePhone = "";
        pendingInviteInput = "";
        AppState.activeRoomToken = "";
        dismissRoomMembersDialog();
        dismissReadReceiptDialog();
        roomMembersByToken.clear();
        roomAssistantByToken.clear();
        sseClient.stop();
        loginView.setVisibility(View.VISIBLE);
        mainShell.setVisibility(View.GONE);
        chatView.setVisibility(View.GONE);
    }

    private void onLoginPhoneChanged(String phone) {
        String clean = phone != null ? phone.trim() : "";
        if (!pendingInvitePhone.isEmpty() && !pendingInvitePhone.equals(clean)) {
            pendingInvitePhone = "";
            pendingInviteInput = "";
        }
    }

    private void enterAuthenticatedApp(Models.AuthState st) {
        configView.bind(st);
        loginView.setVisibility(View.GONE);
        if (!inChatScreen) {
            mainShell.setVisibility(View.VISIBLE);
            chatView.setVisibility(View.GONE);
        }
        ChatPushService.startOrReconnect(getApplicationContext(), true);
        PushKeepAliveJobService.schedule(getApplicationContext());
        sseClient.start(st.isAdmin);

        String accKey = st.accountKey();
        downgradeStaleSendingOnce(accKey);

        if (!st.isAdmin && !st.userRooms.isEmpty()) {
            cachedRooms.clear();
            cachedRooms.addAll(st.userRooms);
            renderRoomList();
            final List<Models.RoomInfo> snapshot = new ArrayList<>(st.userRooms);
            ioPool.execute(() -> cacheDb.replaceRooms(accKey, snapshot));
        } else if (cachedRooms.isEmpty()) {
            List<Models.RoomInfo> localRooms = cacheDb.loadRooms(accKey);
            if (!localRooms.isEmpty()) {
                cachedRooms.clear();
                cachedRooms.addAll(localRooms);
                // Do not reconcile system notifications against potentially stale offline cache;
                // refreshRooms() right below will reconcile once authoritative server state arrives.
                renderRoomList(false);
            }
        }

        if (pendingSharePayload != null && !pendingSharePayload.isEmpty()) {
            if (!st.isAdmin && st.needNickname) {
                showNicknameOnboardingDialog();
            } else {
                showPendingShareTargetDialog();
            }
            refreshRooms(false);
            return;
        }

        if (pendingRoomToken != null && !pendingRoomToken.isEmpty()) {
            String tok = pendingRoomToken;
            pendingRoomToken = "";
            autoLandedSingleRoom = true;
            openRoom(tok, "", "");
            if (!st.isAdmin && st.needNickname) {
                showNicknameOnboardingDialog();
            }
            flushDeferredCameraCaptureIfReady();
            refreshRooms(false);
            return;
        }

        LoginOnboardingPolicy.PostLoginLanding initialLanding =
                LoginOnboardingPolicy.resolvePostLoginLanding(st.isAdmin, st.needNickname, cachedRooms);
        if (initialLanding.getAction() == LoginOnboardingPolicy.LandingAction.PROMPT_NICKNAME) {
            showNicknameOnboardingDialog();
        } else if (initialLanding.getAction() == LoginOnboardingPolicy.LandingAction.OPEN_SINGLE_ROOM
                && initialLanding.getSingleRoom() != null
                && !autoLandedSingleRoom) {
            autoLandedSingleRoom = true;
            Models.RoomInfo target = initialLanding.getSingleRoom();
            openRoom(target.token, target.displayName(), target.customerPhone);
        }

        flushDeferredCameraCaptureIfReady();
        refreshRooms(false);
    }

    private void tryApplySingleRoomLanding() {
        if (isFinishing() || isDestroyed()) return;
        if (!authState.authenticated || inChatScreen || autoLandedSingleRoom || nicknameDialogShowing) {
            return;
        }
        LoginOnboardingPolicy.PostLoginLanding landing =
                LoginOnboardingPolicy.resolvePostLoginLanding(authState.isAdmin, authState.needNickname, cachedRooms);
        if (landing.getAction() == LoginOnboardingPolicy.LandingAction.PROMPT_NICKNAME) {
            showNicknameOnboardingDialog();
        } else if (landing.getAction() == LoginOnboardingPolicy.LandingAction.OPEN_SINGLE_ROOM
                && landing.getSingleRoom() != null) {
            autoLandedSingleRoom = true;
            Models.RoomInfo target = landing.getSingleRoom();
            openRoom(target.token, target.displayName(), target.customerPhone);
        }
    }

    private void showInviteRoomUrlDialog(String phone, String initialError) {
        if (isFinishing() || isDestroyed()) return;

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = UiTheme.dp(this, 20);
        container.setPadding(pad, UiTheme.dp(this, 12), pad, UiTheme.dp(this, 4));

        TextView desc = new TextView(this);
        desc.setText("该手机号尚未绑定项目，请粘贴收到的专属项目/房间链接后获取验证码：");
        desc.setTextSize(13);
        desc.setTextColor(theme.textSecondary);
        container.addView(desc);

        EditText urlInput = new EditText(this);
        urlInput.setHint("https://chat.aibbm.cn/r/xxxx");
        urlInput.setTextSize(14);
        urlInput.setSingleLine(true);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setTextColor(theme.textPrimary);
        urlInput.setHintTextColor(theme.textMuted);
        urlInput.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, 1, UiTheme.dp(this, 8)));
        urlInput.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 10), UiTheme.dp(this, 12), UiTheme.dp(this, 10));
        if (phone.equals(pendingInvitePhone) && !pendingInviteInput.isEmpty()) {
            urlInput.setText(pendingInviteInput);
            urlInput.setSelection(pendingInviteInput.length());
        }
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inputLp.topMargin = UiTheme.dp(this, 12);
        container.addView(urlInput, inputLp);

        TextView errTv = new TextView(this);
        errTv.setTextSize(12);
        errTv.setTextColor(theme.badgeRed);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = UiTheme.dp(this, 8);
        if (initialError != null && !initialError.trim().isEmpty()) {
            errTv.setText(initialError.trim());
            errTv.setVisibility(View.VISIBLE);
        } else {
            errTv.setVisibility(View.GONE);
        }
        container.addView(errTv, errLp);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("绑定专属项目链接")
                .setView(container)
                .setPositiveButton("确认并发送验证码", null)
                .setNegativeButton("取消", null)
                .create();

        dialog.setOnShowListener(d -> {
            Button okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (okBtn == null) return;
            okBtn.setOnClickListener(v -> {
                String rawUrl = urlInput.getText() != null ? urlInput.getText().toString().trim() : "";
                String token = LoginOnboardingPolicy.extractRoomTokenFromInput(rawUrl);
                if (rawUrl.isEmpty() || token.isEmpty()) {
                    errTv.setText("请粘贴有效的专属房间链接（如 https://chat.aibbm.cn/r/xxxx）");
                    errTv.setVisibility(View.VISIBLE);
                    return;
                }
                errTv.setVisibility(View.GONE);
                okBtn.setEnabled(false);
                okBtn.setText("发送中...");
                loginView.setSmsSending(true);
                ioPool.execute(() -> {
                    try {
                        Models.SmsSendResult res = ApiClient.sendUserSmsCode(MainActivity.this, phone, rawUrl);
                        uiHandler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            loginView.setSmsSending(false);
                            int cd = res.effectiveCooldownSeconds();
                            if (cd > 0) {
                                loginView.startSmsCooldown(cd);
                            }
                            if (res.ok) {
                                pendingInvitePhone = phone;
                                pendingInviteInput = rawUrl;
                                dialog.dismiss();
                                String masked = !res.phoneMasked.isEmpty() ? res.phoneMasked : phone;
                                int mins = Math.max(1, res.expiresIn / 60);
                                loginView.showInfo("已关联项目，验证码已发送至 " + masked + "，" + mins + " 分钟内有效");
                            } else {
                                okBtn.setEnabled(true);
                                okBtn.setText("确认并发送验证码");
                                errTv.setText(res.errorMessage != null && !res.errorMessage.isEmpty()
                                        ? res.errorMessage
                                        : "项目链接无效或已归档，请核对后重新输入");
                                errTv.setVisibility(View.VISIBLE);
                            }
                        });
                    } catch (Exception e) {
                        uiHandler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            loginView.setSmsSending(false);
                            okBtn.setEnabled(true);
                            okBtn.setText("确认并发送验证码");
                            errTv.setText("网络异常：" + e.getMessage());
                            errTv.setVisibility(View.VISIBLE);
                        });
                    }
                });
            });
        });
        dialog.show();
    }

    private void showNicknameOnboardingDialog() {
        if (isFinishing() || isDestroyed() || nicknameDialogShowing) return;
        nicknameDialogShowing = true;

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = UiTheme.dp(this, 20);
        container.setPadding(pad, UiTheme.dp(this, 12), pad, UiTheme.dp(this, 4));

        TextView desc = new TextView(this);
        desc.setText("首次登录请设置您的称呼或昵称，方便项目成员识别您（1~32 字符，不可含完整手机号）：");
        desc.setTextSize(13);
        desc.setTextColor(theme.textSecondary);
        container.addView(desc);

        EditText nickInput = new EditText(this);
        nickInput.setHint("例如：王总 / 李老师");
        nickInput.setTextSize(15);
        nickInput.setSingleLine(true);
        nickInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(LoginOnboardingPolicy.MAX_NICKNAME_LENGTH)});
        nickInput.setTextColor(theme.textPrimary);
        nickInput.setHintTextColor(theme.textMuted);
        nickInput.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, 1, UiTheme.dp(this, 8)));
        nickInput.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 10), UiTheme.dp(this, 12), UiTheme.dp(this, 10));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inputLp.topMargin = UiTheme.dp(this, 12);
        container.addView(nickInput, inputLp);

        TextView errTv = new TextView(this);
        errTv.setTextSize(12);
        errTv.setTextColor(theme.badgeRed);
        errTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = UiTheme.dp(this, 8);
        container.addView(errTv, errLp);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("设置您的称呼 / 昵称")
                .setView(container)
                .setCancelable(false)
                .setPositiveButton("保存并进入", null)
                .create();
        dialog.setCanceledOnTouchOutside(false);

        dialog.setOnDismissListener(d -> nicknameDialogShowing = false);
        dialog.setOnShowListener(d -> {
            Button okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (okBtn == null) return;
            okBtn.setOnClickListener(v -> {
                String raw = nickInput.getText() != null ? nickInput.getText().toString() : "";
                LoginOnboardingPolicy.NicknameValidationResult vr = LoginOnboardingPolicy.validateNicknameInput(raw);
                if (!vr.getValid()) {
                    errTv.setText(vr.getErrorMessage());
                    errTv.setVisibility(View.VISIBLE);
                    return;
                }
                errTv.setVisibility(View.GONE);
                okBtn.setEnabled(false);
                okBtn.setText("保存中...");
                ioPool.execute(() -> {
                    try {
                        Models.NicknameUpdateResult res = ApiClient.updateUserNickname(MainActivity.this, vr.getNormalized());
                        uiHandler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            if (res.ok) {
                                authState.nickname = res.nickname;
                                authState.needNickname = false;
                                configView.bind(authState);
                                roomListView.setSelfMentionNames(authState.selfMentionNames());
                                chatView.setSelfMentionNames(authState.selfMentionNames());
                                dialog.dismiss();
                                Toast.makeText(MainActivity.this, "称呼已保存：" + res.nickname, Toast.LENGTH_SHORT).show();
                                if (pendingSharePayload != null && !pendingSharePayload.isEmpty()) {
                                    showPendingShareTargetDialog();
                                } else {
                                    tryApplySingleRoomLanding();
                                }
                            } else {
                                okBtn.setEnabled(true);
                                okBtn.setText("保存并进入");
                                errTv.setText(res.errorMessage);
                                errTv.setVisibility(View.VISIBLE);
                            }
                        });
                    } catch (Exception e) {
                        uiHandler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            okBtn.setEnabled(true);
                            okBtn.setText("保存并进入");
                            errTv.setText("网络异常：" + e.getMessage());
                            errTv.setVisibility(View.VISIBLE);
                        });
                    }
                });
            });
        });
        dialog.show();
    }

    private void performRequestSmsCode(String phone) {
        String inviteToUse = phone.equals(pendingInvitePhone) ? pendingInviteInput : "";
        loginView.setSmsSending(true);
        ioPool.execute(() -> {
            try {
                Models.SmsSendResult res = ApiClient.sendUserSmsCode(MainActivity.this, phone, inviteToUse);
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
                        LoginOnboardingPolicy.SmsSendErrorKind kind =
                                LoginOnboardingPolicy.classifySmsSendError(res.httpStatus, res.code, res.reason);
                        if (kind == LoginOnboardingPolicy.SmsSendErrorKind.NEED_INVITE_URL) {
                            showInviteRoomUrlDialog(phone, "");
                        } else if (kind == LoginOnboardingPolicy.SmsSendErrorKind.INVALID_INVITE_URL) {
                            showInviteRoomUrlDialog(phone, res.errorMessage);
                        } else {
                            loginView.showError(res.errorMessage);
                        }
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

    private void performUnifiedSmsLogin(String phone, String code) {
        String inviteToUse = phone.equals(pendingInvitePhone) ? pendingInviteInput : "";
        loginView.setLoading(true);
        ioPool.execute(() -> {
            try {
                Models.SmsLoginResult res = ApiClient.userSmsLogin(MainActivity.this, phone, code, "", inviteToUse);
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
                if (st.authenticated && res.authState.needNickname && !st.needNickname) {
                    finalState.needNickname = true;
                }
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    loginView.setLoading(false);
                    if (finalState.authenticated) {
                        pendingInvitePhone = "";
                        pendingInviteInput = "";
                        autoLandedSingleRoom = false;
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
        StealthModeHelper.clearAll(getApplicationContext());
        ChatPushService.cancelAllMessageNotifications(getApplicationContext());
        ioPool.execute(() -> {
            cacheDb.clearAll();
            LocalCacheDb.clearOutboxDir(getApplicationContext());
        });
        downgradedAccountKey = "";
        offlineToastShown = false;
        PushKeepAliveJobService.cancel(getApplicationContext());
        authState = new Models.AuthState();
        cachedRooms.clear();
        ChatPushService.startOrReconnect(getApplicationContext(), true);
        showLoginScreen();
        loginView.showError(message != null && !message.trim().isEmpty() ? message : "登录状态已过期，请重新登录");
    }

    private void confirmClearCache() {
        long bytes = FileDownloader.getCacheSizeBytes(this);
        String msg = bytes > 0
                ? ("当前本地附件缓存占用 " + Models.formatFileSize(bytes) + "，确定清理吗？")
                : "当前缓存已为空，确定清理内存缩略图缓存吗？";
        new AlertDialog.Builder(this)
                .setTitle("清理本地缓存")
                .setMessage(msg)
                .setPositiveButton("清理", (d, w) -> {
                    int n = FileDownloader.clearCache(getApplicationContext());
                    chatView.clearMemoryThumbCache();
                    configView.refreshDynamicStatuses();
                    Toast.makeText(this, "缓存已清理（移除 " + n + " 个文件）", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("退出登录")
                .setMessage("确定要退出当前账号吗？")
                .setPositiveButton("退出", (d, w) -> {
                    boolean wasAdmin = authState.isAdmin;
                    StealthModeHelper.clearAll(getApplicationContext());
                    ChatPushService.cancelAllMessageNotifications(getApplicationContext());
                    ioPool.execute(() -> {
                        ApiClient.logout(MainActivity.this, wasAdmin);
                        cacheDb.clearAll();
                        LocalCacheDb.clearOutboxDir(getApplicationContext());
                        uiHandler.post(() -> {
                            downgradedAccountKey = "";
                            offlineToastShown = false;
                            authState = new Models.AuthState();
                            cachedRooms.clear();
                            selectBottomTab(BOTTOM_TAB_MESSAGES);
                            PushKeepAliveJobService.cancel(getApplicationContext());
                            ChatPushService.cancelAllMessageNotifications(getApplicationContext());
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
        final String accKey = authState.accountKey();
        final boolean adminFlag = authState.isAdmin;
        ioPool.execute(() -> {
            try {
                List<Models.RoomInfo> rooms = ApiClient.fetchRooms(MainActivity.this, adminFlag);
                cacheDb.replaceRooms(accKey, rooms);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    offlineToastShown = false;
                    cachedRooms.clear();
                    cachedRooms.addAll(rooms);
                    renderRoomList();
                    if (activeShareTargetDialog != null && activeShareTargetDialog.isShowing()) {
                        activeShareTargetDialog.updateRooms(cachedRooms, ApiClient.getPinnedRoomOrder(MainActivity.this));
                    }
                    if (pendingSharePayload != null && !pendingSharePayload.isEmpty()) {
                        if (activeShareTargetDialog == null || !activeShareTargetDialog.isShowing()) {
                            if (authState.authenticated && (authState.isAdmin || !authState.needNickname)) {
                                showPendingShareTargetDialog();
                            }
                        }
                    } else {
                        tryApplySingleRoomLanding();
                    }
                    if (showToast) {
                        Toast.makeText(MainActivity.this, "会话列表已刷新", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> handleAuthExpired(e.getMessage()));
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (showToast) {
                        String reason = ChatSendStateHelper.sanitizeFailReason(e.getMessage());
                        Toast.makeText(MainActivity.this, "刷新失败（" + reason + "），已保留本地缓存", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void showRoomPinDialog(Models.RoomInfo room) {
        if (room == null || room.token == null || room.token.isEmpty()) return;
        if (isFinishing() || isDestroyed()) return;
        boolean alreadyPinned = RoomListSortHelper.isPinned(ApiClient.getPinnedRoomOrder(this), room.token);
        RoomListSortHelper.PinConfirmDialogSpec spec =
                RoomListSortHelper.buildPinConfirmDialogSpec(room.displayName(), alreadyPinned);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(spec.getTitle())
                .setMessage(spec.getMessage())
                .setNegativeButton(spec.getNegativeLabel(), null)
                .setPositiveButton(spec.getPositiveLabel(), (d, which) -> {
                    boolean nowPinned = ApiClient.togglePinnedRoom(MainActivity.this, room.token);
                    Toast.makeText(MainActivity.this, nowPinned ? "已置顶聊天" : "已取消置顶", Toast.LENGTH_SHORT).show();
                    renderRoomList();
                })
                .create();
        dialog.show();
        Button posBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (posBtn != null) {
            posBtn.setTextColor(theme.accentGreen);
            posBtn.setTypeface(Typeface.DEFAULT_BOLD);
        }
        Button negBtn = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (negBtn != null) {
            negBtn.setTextColor(theme.textSecondary);
        }
    }

    private void renderRoomList() {
        renderRoomList(true);
    }

    private void renderRoomList(boolean reconcileNotifications) {
        List<String> pinnedOrder = ApiClient.getPinnedRoomOrder(this);
        roomListView.setSelfMentionNames(authState.selfMentionNames());
        roomListView.updateRooms(cachedRooms, pinnedOrder);
        int totalUnread = RoomListSortHelper.countTotalUnread(cachedRooms);
        if (totalUnread > 0) {
            navMsgBadge.setText(Models.formatUnreadBadge(totalUnread));
            navMsgBadge.setVisibility(View.VISIBLE);
        } else {
            navMsgBadge.setVisibility(View.GONE);
        }
        if (reconcileNotifications) {
            ChatPushService.reconcileRoomNotifications(this, cachedRooms);
        }
    }

    private void applySentMessageToCachedRooms(String roomToken, Models.ChatMessage sent) {
        if (roomToken == null || roomToken.isEmpty() || sent == null) return;
        final String accKey = authState.accountKey();
        for (Models.RoomInfo r : cachedRooms) {
            if (roomToken.equals(r.token)) {
                RoomListSortHelper.applyMessageUpdate(r, sent, System.currentTimeMillis());
                r.applyReadMonotonic(sent.id, 0);
                renderRoomList();
                final Models.RoomInfo updatedRoom = r;
                ioPool.execute(() -> cacheDb.upsertRoom(accKey, updatedRoom));
                return;
            }
        }
    }

    private void openRoom(String roomToken, String titleHint, String subtitleHint) {
        if (roomToken == null || roomToken.isEmpty()) return;
        inChatScreen = true;
        AppState.activeRoomToken = roomToken;
        ChatPushService.cancelRoomNotification(this, roomToken);

        String title = titleHint;
        String subtitle = subtitleHint;
        String botNameHint = ChatMentionHelper.DEFAULT_BOT_NAME;
        int cachedMemberCount = 0;
        for (Models.RoomInfo r : cachedRooms) {
            if (roomToken.equals(r.token)) {
                if (title == null || title.isEmpty()) {
                    title = r.displayName();
                    subtitle = r.customerPhone;
                }
                botNameHint = r.effectiveBotName();
                cachedMemberCount = Math.max(0, r.memberCount);
                break;
            }
        }
        dismissRoomMembersDialog();
        dismissReadReceiptDialog();
        chatView.configure(roomToken, title != null && !title.isEmpty() ? title : "会话", subtitle, authState.isAdmin);
        if (authState.isAdmin) {
            List<Models.RoomMember> cachedMembers = roomMembersByToken.get(roomToken);
            Models.RoomMember cachedAssistant = roomAssistantByToken.get(roomToken);
            if (cachedMembers != null || cachedAssistant != null) {
                chatView.setRoomMembers(cachedMembers, cachedAssistant);
            }
        }
        if (cachedMemberCount > 0) {
            chatView.updateRoomMemberCount(cachedMemberCount);
        }
        chatView.setBotName(botNameHint);
        chatView.setSelfMentionNames(authState.selfMentionNames());

        // Instant SQLite cache render (latest ~50 server msgs + all local pending/failed msgs)
        String accKey = authState.accountKey();
        downgradeStaleSendingOnce(accKey);
        List<Models.ChatMessage> localCached = cacheDb.loadLatestMessages(accKey, roomToken, PAGE_LIMIT);
        LocalCacheDb.SyncMeta syncMeta = cacheDb.getSyncMeta(accKey, roomToken);
        chatView.setMessages(localCached, true);
        long oldestLocalServer = ChatSendStateHelper.extractOldestServerId(localCached);
        boolean hasOlderInDb = oldestLocalServer > 0L
                && !cacheDb.loadOlderServerMessages(accKey, roomToken, oldestLocalServer, 1).isEmpty();
        chatView.setHasMore(!localCached.isEmpty() && (hasOlderInDb || syncMeta.hasMoreHistory));

        loginView.setVisibility(View.GONE);
        mainShell.setVisibility(View.GONE);
        chatView.setVisibility(View.VISIBLE);

        ioPool.execute(() -> {
            try {
                Models.RoomInfo info = ApiClient.fetchRoomInfo(MainActivity.this, roomToken);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (info.memberCount > 0) {
                        applyRoomMemberCountsToCache(roomToken, info.memberCount, info.onlineCount);
                    }
                    if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                        chatView.updateRoomMeta(info.displayName(), info.effectiveBotName(), info.memberCount);
                        if (roomMembersDialog != null && roomMembersDialog.isShowing()
                                && roomToken.equals(roomMembersDialog.getRoomToken())) {
                            roomMembersDialog.setRoomName(info.displayName());
                        }
                    }
                });
            } catch (Exception ignored) {}
        });
        syncRoomMessagesIncremental(roomToken, false);
        if (authState.isAdmin) {
            // Non-blocking background prefetch of customer read cursors for admin read-receipt badges
            loadRoomMembersAsync(roomToken, true);
        }
    }

    private void closeChatToRoomList() {
        inChatScreen = false;
        AppState.activeRoomToken = "";
        dismissRoomMembersDialog();
        dismissReadReceiptDialog();
        chatView.hideMentionPanel();
        chatView.hidePlusPanel();
        chatView.clearActiveChoiceDraft();
        chatView.setVisibility(View.GONE);
        mainShell.setVisibility(View.VISIBLE);
        refreshRooms(false);
    }

    private void applyRoomMemberCountsToCache(String roomToken, int memberCount, int onlineCount) {
        if (roomToken == null || roomToken.isEmpty() || memberCount < 0) return;
        for (Models.RoomInfo r : cachedRooms) {
            if (roomToken.equals(r.token)) {
                r.memberCount = memberCount;
                r.onlineCount = Math.max(0, onlineCount);
                break;
            }
        }
    }

    private void cancelPendingPresenceRefresh() {
        if (pendingPresenceRefreshTask != null) {
            uiHandler.removeCallbacks(pendingPresenceRefreshTask);
            pendingPresenceRefreshTask = null;
        }
    }

    private void dismissRoomMembersDialog() {
        cancelPendingPresenceRefresh();
        if (roomMembersDialog != null) {
            roomMembersDialog.dismiss();
            roomMembersDialog = null;
        }
    }

    private void dismissReadReceiptDialog() {
        if (readReceiptDialog != null) {
            readReceiptDialog.dismiss();
            readReceiptDialog = null;
        }
    }

    private void openReadReceiptDialog(Models.ChatMessage msg) {
        if (!authState.isAdmin || msg == null || msg.id <= 0L || isFinishing() || isDestroyed()) return;
        String token = chatView.getRoomToken();
        if (token == null || token.isEmpty()) return;
        dismissReadReceiptDialog();
        ReadReceiptDialog dlg = new ReadReceiptDialog(
                this,
                theme,
                token,
                msg,
                () -> {
                    if (readReceiptDialog != null && token.equals(readReceiptDialog.getRoomToken())) {
                        readReceiptDialog = null;
                    }
                }
        );
        readReceiptDialog = dlg;
        List<Models.RoomMember> members = roomMembersByToken.get(token);
        Models.RoomMember assistant = roomAssistantByToken.get(token);
        dlg.updateMembers(members != null ? members : new ArrayList<>(), assistant);
        dlg.show();
        if (members == null && assistant == null) {
            loadRoomMembersAsync(token, true);
        }
    }

    private void openRoomMembersDialog() {
        String token = chatView.getRoomToken();
        if (token == null || token.isEmpty() || isFinishing() || isDestroyed()) return;
        dismissRoomMembersDialog();
        RoomMembersDialog dlg = new RoomMembersDialog(
                this,
                theme,
                token,
                chatView.getRoomBaseTitle(),
                authState != null && authState.isAdmin,
                new RoomMembersDialog.Listener() {
                    @Override
                    public void onRefreshMembersOnly() {
                        loadRoomMembersAsync(token, false);
                    }

                    @Override
                    public void onRefreshSessionAndMembers() {
                        syncRoomMessagesIncremental(token, true);
                        loadRoomMembersAsync(token, false);
                        Toast.makeText(MainActivity.this, "正在刷新会话与成员状态...", Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onClearCache() {
                        chatView.clearMemoryThumbCache();
                        confirmClearCache();
                    }

                    @Override
                    public void onDismissed() {
                        cancelPendingPresenceRefresh();
                        if (roomMembersDialog != null && token.equals(roomMembersDialog.getRoomToken())) {
                            roomMembersDialog = null;
                        }
                    }
                }
        );
        roomMembersDialog = dlg;
        dlg.show();
        loadRoomMembersAsync(token, false);
    }

    private void loadRoomMembersAsync(String roomToken, boolean silent) {
        if (roomToken == null || roomToken.isEmpty()) return;
        if (!silent && roomMembersDialog != null && roomMembersDialog.isShowing()
                && roomToken.equals(roomMembersDialog.getRoomToken())) {
            roomMembersDialog.setLoading(true);
        }
        ioPool.execute(() -> {
            try {
                Models.RoomMembersResult res = ApiClient.fetchRoomMembers(MainActivity.this, roomToken);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (res.ok) {
                        if (authState.isAdmin) {
                            List<Models.RoomMember> prevMembers = roomMembersByToken.get(roomToken);
                            List<Models.RoomMember> membersCopy = new ArrayList<>(
                                    ReadReceiptHelper.mergeRoomMembersReadCursors(prevMembers, res.members)
                            );
                            Models.RoomMember prevAssistant = roomAssistantByToken.get(roomToken);
                            Models.RoomMember mergedAssistant =
                                    ReadReceiptHelper.mergeAssistantReadCursor(prevAssistant, res.assistant);
                            roomMembersByToken.put(roomToken, membersCopy);
                            if (mergedAssistant != null) {
                                roomAssistantByToken.put(roomToken, mergedAssistant);
                            } else {
                                roomAssistantByToken.remove(roomToken);
                            }
                            if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                                chatView.setRoomMembers(membersCopy, mergedAssistant);
                            }
                            if (readReceiptDialog != null && readReceiptDialog.isShowing()
                                    && roomToken.equals(readReceiptDialog.getRoomToken())) {
                                readReceiptDialog.updateMembers(membersCopy, mergedAssistant);
                            }
                        }
                        applyRoomMemberCountsToCache(roomToken, res.totalCount, res.onlineCount);
                        if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                            chatView.updateRoomMemberCount(res.totalCount);
                        }
                        if (roomMembersDialog != null && roomMembersDialog.isShowing()
                                && roomToken.equals(roomMembersDialog.getRoomToken())) {
                            roomMembersDialog.updateData(res);
                        }
                    } else if (!silent && roomMembersDialog != null && roomMembersDialog.isShowing()
                            && roomToken.equals(roomMembersDialog.getRoomToken())) {
                        roomMembersDialog.showError(res.errorMessage);
                    }
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> {
                    dismissRoomMembersDialog();
                    handleAuthExpired(e.getMessage());
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!silent && roomMembersDialog != null && roomMembersDialog.isShowing()
                            && roomToken.equals(roomMembersDialog.getRoomToken())) {
                        roomMembersDialog.showError("成员信息加载失败，请点击重试");
                    }
                });
            }
        });
    }

    private void syncRoomMessagesIncremental(String roomToken, boolean manualRefresh) {
        if (roomToken == null || roomToken.isEmpty() || !authState.authenticated) return;
        final String accKey = authState.accountKey();
        ioPool.execute(() -> {
            try {
                LocalCacheDb.SyncMeta meta = cacheDb.getSyncMeta(accKey, roomToken);
                LocalSyncPolicy.SyncPlan plan = LocalSyncPolicy.planRoomSync(meta.maxServerId);

                List<Models.ChatMessage> fetched = new ArrayList<>();
                boolean isFallbackFull = false;
                boolean initialFull = (plan.getMode() == LocalSyncPolicy.SyncMode.INITIAL_FULL);

                if (plan.getMode() == LocalSyncPolicy.SyncMode.INCREMENTAL_AFTER_ID) {
                    long cursorAfterId = plan.getAfterId();
                    for (int page = 1; page <= plan.getMaxPages(); page++) {
                        List<Models.ChatMessage> batch = ApiClient.fetchMessages(
                                MainActivity.this,
                                roomToken,
                                plan.getLimit(),
                                0L,
                                cursorAfterId
                        );
                        if (!batch.isEmpty()) {
                            fetched.addAll(batch);
                            long batchMax = ChatSendStateHelper.extractLatestServerId(batch);
                            if (batchMax > cursorAfterId) {
                                cursorAfterId = batchMax;
                            }
                        }
                        LocalSyncPolicy.IncrementalStepAction step = LocalSyncPolicy.nextIncrementalStep(
                                batch.size(),
                                plan.getLimit(),
                                page,
                                plan.getMaxPages()
                        );
                        if (step == LocalSyncPolicy.IncrementalStepAction.DONE) {
                            break;
                        } else if (step == LocalSyncPolicy.IncrementalStepAction.FALLBACK_FULL_LATEST) {
                            fetched = ApiClient.fetchMessages(MainActivity.this, roomToken, PAGE_LIMIT, 0L, 0L);
                            isFallbackFull = true;
                            break;
                        }
                    }
                } else {
                    fetched = ApiClient.fetchMessages(MainActivity.this, roomToken, PAGE_LIMIT, 0L, 0L);
                }

                if (!fetched.isEmpty()) {
                    cacheDb.upsertServerMessages(accKey, roomToken, fetched);
                }
                if (initialFull || isFallbackFull) {
                    cacheDb.updateHasMoreHistory(accKey, roomToken, fetched.size() >= PAGE_LIMIT);
                }

                final List<Models.ChatMessage> finalFetched = fetched;
                final LocalCacheDb.SyncMeta updatedMeta = cacheDb.getSyncMeta(accKey, roomToken);
                final boolean forceBottom = initialFull || isFallbackFull;

                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!inChatScreen || !roomToken.equals(chatView.getRoomToken())) return;
                    offlineToastShown = false;
                    if (!finalFetched.isEmpty()) {
                        chatView.mergeServerMessages(finalFetched, forceBottom);
                    }
                    long oldestId = chatView.getOldestMessageId();
                    boolean hasOlderLocal = oldestId > 0L
                            && !cacheDb.loadOlderServerMessages(accKey, roomToken, oldestId, 1).isEmpty();
                    chatView.setHasMore(oldestId > 0L && (hasOlderLocal || updatedMeta.hasMoreHistory));

                    long latestId = chatView.getLatestMessageId();
                    if (latestId > 0L) {
                        markRoomReadAsync(roomToken, latestId);
                    }
                    if (manualRefresh) {
                        Toast.makeText(MainActivity.this, "消息已同步", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> handleAuthExpired(e.getMessage()));
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (manualRefresh) {
                        String reason = ChatSendStateHelper.sanitizeFailReason(e.getMessage());
                        Toast.makeText(MainActivity.this, "当前离线，显示本地缓存（" + reason + "）", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void loadOlderRoomMessages(String roomToken, long beforeId) {
        if (roomToken == null || roomToken.isEmpty() || !authState.authenticated) return;
        if (beforeId <= 0L) {
            chatView.setHasMore(false);
            return;
        }
        final String accKey = authState.accountKey();
        ioPool.execute(() -> {
            List<Models.ChatMessage> localOlder = cacheDb.loadOlderServerMessages(accKey, roomToken, beforeId, PAGE_LIMIT);
            LocalCacheDb.SyncMeta meta = cacheDb.getSyncMeta(accKey, roomToken);
            LocalSyncPolicy.HistoryLoadSource source = LocalSyncPolicy.planOlderHistoryLoad(
                    localOlder.size(),
                    PAGE_LIMIT,
                    meta.hasMoreHistory
            );

            if (source == LocalSyncPolicy.HistoryLoadSource.LOCAL_ONLY) {
                long newOldest = ChatSendStateHelper.extractOldestServerId(localOlder);
                boolean stillMoreLocal = newOldest > 0L
                        && !cacheDb.loadOlderServerMessages(accKey, roomToken, newOldest, 1).isEmpty();
                boolean hasMore = stillMoreLocal || meta.hasMoreHistory;
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!inChatScreen || !roomToken.equals(chatView.getRoomToken())) return;
                    chatView.prependMessages(localOlder);
                    chatView.setHasMore(hasMore);
                });
                return;
            }

            try {
                List<Models.ChatMessage> remote = ApiClient.fetchMessages(MainActivity.this, roomToken, PAGE_LIMIT, beforeId, 0L);
                if (!remote.isEmpty()) {
                    cacheDb.upsertServerMessages(accKey, roomToken, remote);
                }
                boolean hasMore = remote.size() >= PAGE_LIMIT;
                cacheDb.updateHasMoreHistory(accKey, roomToken, hasMore);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!inChatScreen || !roomToken.equals(chatView.getRoomToken())) return;
                    chatView.prependMessages(remote);
                    chatView.setHasMore(hasMore);
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> handleAuthExpired(e.getMessage()));
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!inChatScreen || !roomToken.equals(chatView.getRoomToken())) return;
                    if (!localOlder.isEmpty()) {
                        chatView.prependMessages(localOlder);
                        Toast.makeText(MainActivity.this, "当前离线，已加载本地历史消息", Toast.LENGTH_SHORT).show();
                    } else {
                        String reason = ChatSendStateHelper.sanitizeFailReason(e.getMessage());
                        Toast.makeText(MainActivity.this, "加载历史消息失败：" + reason, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void markRoomReadAsync(String roomToken, long lastReadMsgId) {
        if (roomToken == null || roomToken.isEmpty() || lastReadMsgId <= 0L) return;
        ChatPushService.cancelRoomNotification(this, roomToken);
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
                    if (synced.unreadCount <= 0) {
                        ChatPushService.cancelRoomNotification(MainActivity.this, roomToken);
                    }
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

    private void sendText(String text, long replyToId, String visibility) {
        String roomToken = chatView.getRoomToken();
        if (roomToken.isEmpty() || text == null || text.trim().isEmpty()) return;

        final String safeVisibility = (authState.isAdmin
                && visibility != null
                && Models.ChatMessage.VISIBILITY_ADMIN_ONLY.equalsIgnoreCase(visibility.trim()))
                ? Models.ChatMessage.VISIBILITY_ADMIN_ONLY
                : Models.ChatMessage.VISIBILITY_PUBLIC;

        // WeChat-style optimistic send: append immediately, clear input, never lock composer
        Models.ChatMessage optimistic = ChatSendStateHelper.createOptimisticTextMessage(
                roomToken,
                text,
                authState,
                Models.nowIsoUtc()
        );
        optimistic.replyToId = replyToId;
        optimistic.visibility = safeVisibility;
        chatView.clearInput();
        chatView.appendOptimisticMessage(optimistic);

        final String accKey = authState.accountKey();
        final boolean asStaff = authState.isAdmin;
        sendPool.execute(() -> {
            cacheDb.upsertLocalMessage(accKey, optimistic);
            dispatchTextSend(accKey, optimistic, asStaff);
        });
    }

    private void confirmDeleteMessage(Models.ChatMessage msg) {
        if (!authState.isAdmin || msg == null || msg.id <= 0L || isFinishing() || isDestroyed()) return;
        final String roomToken = (msg.roomToken != null && !msg.roomToken.isEmpty())
                ? msg.roomToken
                : chatView.getRoomToken();
        if (roomToken == null || roomToken.isEmpty()) return;
        final long messageId = msg.id;

        new AlertDialog.Builder(this)
                .setTitle("删除消息")
                .setMessage("确定永久删除这条消息吗？删除后所有人将无法看到。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> executeDeleteMessage(roomToken, messageId))
                .show();
    }

    private void executeDeleteMessage(String roomToken, long messageId) {
        if (!authState.isAdmin || roomToken == null || roomToken.isEmpty() || messageId <= 0L) return;
        ioPool.execute(() -> {
            try {
                ApiClient.deleteRoomMessage(MainActivity.this, roomToken, messageId);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    applyMessageDeletedLocally(roomToken, messageId);
                    Toast.makeText(MainActivity.this, "消息已删除", Toast.LENGTH_SHORT).show();
                });
            } catch (ApiClient.AuthExpiredException e) {
                uiHandler.post(() -> handleAuthExpired(e.getMessage()));
            } catch (Throwable e) {
                String err = ChatSendStateHelper.sanitizeFailReason(e.getMessage());
                uiHandler.post(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(MainActivity.this, "删除失败：" + err, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void applyMessageDeletedLocally(String roomToken, long messageId) {
        if (roomToken == null || roomToken.isEmpty() || messageId <= 0L) return;
        final String accKey = authState.accountKey();
        if (!accKey.isEmpty()) {
            ioPool.execute(() -> cacheDb.deleteMessage(accKey, roomToken, messageId));
        }
        if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
            chatView.removeMessageById(messageId);
        }
        if (readReceiptDialog != null && readReceiptDialog.isShowing()
                && readReceiptDialog.getMessage() != null
                && readReceiptDialog.getMessage().id == messageId) {
            dismissReadReceiptDialog();
        }
        for (Models.RoomInfo r : cachedRooms) {
            if (roomToken.equals(r.token) && r.lastMessageId == messageId) {
                refreshRooms(false);
                break;
            }
        }
    }

    private void dispatchTextSend(String accKey, Models.ChatMessage localMsg, boolean asStaff) {
        final String roomToken = localMsg.roomToken;
        final String localId = localMsg.localId;
        try {
            Models.ChatMessage sent = ApiClient.sendTextMessage(
                    MainActivity.this,
                    roomToken,
                    localMsg.content,
                    asStaff,
                    localMsg.replyToId,
                    localMsg.visibility
            );
            if (sent != null) {
                cacheDb.replaceLocalWithServerMessage(accKey, roomToken, localId, sent);
            } else {
                cacheDb.deleteLocalMessage(accKey, roomToken, localId);
            }
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (sent != null) {
                    if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                        chatView.replaceLocalMessageWithServer(localId, sent);
                    }
                    applySentMessageToCachedRooms(roomToken, sent);
                    markRoomReadAsync(roomToken, sent.id);
                } else if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                    chatView.removeLocalMessage(localId);
                    syncRoomMessagesIncremental(roomToken, false);
                }
            });
        } catch (ApiClient.AuthExpiredException e) {
            uiHandler.post(() -> handleAuthExpired(e.getMessage()));
        } catch (Throwable e) {
            String reason = ChatSendStateHelper.sanitizeFailReason(e.getMessage());
            cacheDb.markLocalMessageFailed(accKey, roomToken, localId, reason);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                    chatView.markLocalMessageState(localId, Models.ChatMessage.STATE_FAILED, reason);
                }
            });
        }
    }

    private void launchFilePicker(int pickKind) {
        chatView.hidePlusPanel();
        if (pickKind == ChatComposerState.PICK_CAMERA) {
            requestCameraPermissionAndCapture();
            return;
        }
        if (pickKind == ChatComposerState.PICK_IMAGE) {
            launchGalleryMultiPicker();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(ChatComposerState.mimeTypeForPickKind(pickKind));
        try {
            startActivityForResult(Intent.createChooser(intent, ChatComposerState.chooserTitleForPickKind(pickKind)), REQ_PICK_FILE);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    private void launchGalleryMultiPicker() {
        if (MediaPickerHelper.shouldUseAndroidPhotoPicker(Build.VERSION.SDK_INT)) {
            try {
                int platformMax = ChatComposerState.MAX_MULTI_PICK_COUNT;
                if (Build.VERSION.SDK_INT >= 33) {
                    platformMax = MediaStore.getPickImagesMaxLimit();
                }
                Intent photoPicker = MediaPickerHelper.buildPhotoPickerIntent(platformMax);
                startActivityForResult(photoPicker, REQ_PICK_IMAGE_MULTI);
                return;
            } catch (ActivityNotFoundException ignored) {
                // Smooth fallback for customized ROMs without system Photo Picker
            } catch (Throwable ignored) {
                // Fallback to ACTION_GET_CONTENT multi-select
            }
        }
        Intent fallback = MediaPickerHelper.buildLegacyGalleryMultiPickIntent();
        try {
            startActivityForResult(
                    Intent.createChooser(fallback, ChatComposerState.chooserTitleForPickKind(ChatComposerState.PICK_IMAGE)),
                    REQ_PICK_IMAGE_MULTI
            );
        } catch (Exception e) {
            Toast.makeText(this, "无法打开相册选择器", Toast.LENGTH_SHORT).show();
        }
    }

    private void requestCameraPermissionAndCapture() {
        String roomToken = chatView.getRoomToken();
        if (roomToken == null || roomToken.isEmpty()) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            launchSystemCameraCapture(roomToken);
            return;
        }
        pendingCameraPermissionRoomToken = roomToken;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_PERMISSION);
    }

    private void launchSystemCameraCapture(String targetRoomToken) {
        String roomToken = (targetRoomToken != null && !targetRoomToken.isEmpty())
                ? targetRoomToken
                : chatView.getRoomToken();
        if (roomToken == null || roomToken.isEmpty()) return;

        final String previousPath = pendingCameraCapturePath;
        pendingCameraCapturePath = "";
        pendingCameraRoomToken = "";
        ioPool.execute(() -> {
            if (previousPath != null && !previousPath.isEmpty()) {
                LocalCacheDb.deleteOutboxFileQuietly(previousPath);
            }
            MediaPickerHelper.cleanupStaleCameraCaptures(
                    AttachmentContentProvider.cameraCapturesRoot(getApplicationContext())
            );
        });

        File captureDir = AttachmentContentProvider.cameraCapturesRoot(this);
        String tempFileName = MediaPickerHelper.generateCameraTempFileName(System.currentTimeMillis());
        File captureFile = new File(captureDir, tempFileName);
        Uri outputUri = AttachmentContentProvider.uriForCameraCapture(tempFileName);

        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, outputUri);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("output", outputUri));

        pendingCameraCapturePath = captureFile.getAbsolutePath();
        pendingCameraRoomToken = roomToken;
        try {
            startActivityForResult(intent, REQ_CAMERA_CAPTURE);
        } catch (ActivityNotFoundException e) {
            pendingCameraCapturePath = "";
            pendingCameraRoomToken = "";
            LocalCacheDb.deleteOutboxFileQuietly(captureFile.getAbsolutePath());
            Toast.makeText(this, "未检测到可用相机应用", Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            pendingCameraCapturePath = "";
            pendingCameraRoomToken = "";
            LocalCacheDb.deleteOutboxFileQuietly(captureFile.getAbsolutePath());
            Toast.makeText(this, "无法启动相机，请重试", Toast.LENGTH_SHORT).show();
        }
    }

    private void showCameraPermissionSettingsDialog() {
        if (isFinishing() || isDestroyed()) return;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("需要相机权限")
                .setMessage("拍摄并发送照片需要开启相机权限，请前往系统设置开启。")
                .setPositiveButton("前往设置", (d, which) -> {
                    try {
                        startActivity(KeepAliveHelper.buildAppDetailsIntent(getPackageName()));
                    } catch (Exception ignored) {
                        Toast.makeText(MainActivity.this, "请在系统设置中手动开启相机权限", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("取消", null)
                .create();
        dialog.show();
        Button posBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (posBtn != null) {
            posBtn.setTextColor(theme.accentGreen);
            posBtn.setTypeface(Typeface.DEFAULT_BOLD);
        }
    }

    private void uploadAttachmentUrisBatch(List<Uri> uris) {
        final String roomToken = chatView.getRoomToken();
        if (uris == null || uris.isEmpty() || roomToken.isEmpty()) return;
        chatView.hidePlusPanel();

        final String accKey = authState.accountKey();
        final boolean asStaff = authState.isAdmin;
        final Models.AuthState authSnapshot = authState;
        final String sendVisibility = chatView.resolveCurrentSendVisibility();
        final List<Uri> uriSnapshot = new ArrayList<>(uris);

        sendPool.execute(() -> {
            final List<Models.ChatMessage> stagedMessages = new ArrayList<>(uriSnapshot.size());
            int skippedCount = 0;

            for (int i = 0; i < uriSnapshot.size(); i++) {
                Uri uri = uriSnapshot.get(i);
                if (uri == null) {
                    skippedCount++;
                    continue;
                }
                String localId = ChatSendStateHelper.generateLocalId();
                try {
                    String rawName = queryFileName(uri);
                    String mime = getContentResolver().getType(uri);
                    if (mime == null || mime.isEmpty()) {
                        mime = AppState.resolveMimeType(rawName, "image/jpeg");
                    }
                    String fileName = "attachment".equals(rawName)
                            ? AttachmentShareHelper.ensureDisplayNameWithExtension("image_" + (i + 1), mime)
                            : AttachmentShareHelper.ensureDisplayNameWithExtension(rawName, mime);
                    File outboxFile;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        outboxFile = LocalCacheDb.stageOutboxAttachment(MainActivity.this, localId, fileName, in);
                    }
                    Models.ChatMessage optimistic = ChatSendStateHelper.createOptimisticAttachmentMessage(
                            roomToken,
                            fileName,
                            mime,
                            outboxFile.length(),
                            outboxFile.getAbsolutePath(),
                            authSnapshot,
                            Models.nowIsoUtc(),
                            localId
                    );
                    optimistic.visibility = sendVisibility;
                    cacheDb.upsertLocalMessage(accKey, optimistic);
                    stagedMessages.add(optimistic);
                } catch (Throwable ignored) {
                    skippedCount++;
                }
            }

            final int finalSkipped = skippedCount;
            final List<Models.ChatMessage> uiBatch = new ArrayList<>(stagedMessages);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                    for (Models.ChatMessage optimistic : uiBatch) {
                        chatView.appendOptimisticMessage(optimistic);
                    }
                }
                if (finalSkipped > 0) {
                    Toast.makeText(
                            MainActivity.this,
                            MediaPickerHelper.formatBatchSkipNotice(finalSkipped, uiBatch.size()),
                            Toast.LENGTH_LONG
                    ).show();
                }
            });

            for (Models.ChatMessage optimistic : stagedMessages) {
                if (isFinishing() || isDestroyed()) break;
                boolean authExpired = dispatchAttachmentSend(accKey, optimistic, asStaff);
                if (authExpired) {
                    break;
                }
            }
        });
    }

    private void uploadCameraCaptureResult(String targetRoomToken, File capturedFile, Bitmap fallbackBitmap) {
        final String roomToken = (targetRoomToken != null && !targetRoomToken.isEmpty())
                ? targetRoomToken
                : chatView.getRoomToken();
        if (roomToken == null || roomToken.isEmpty()) {
            if (capturedFile != null) {
                LocalCacheDb.deleteOutboxFileQuietly(capturedFile.getAbsolutePath());
            }
            return;
        }
        chatView.hidePlusPanel();

        final String accKey = authState.accountKey();
        final boolean asStaff = authState.isAdmin;
        final Models.AuthState authSnapshot = authState;

        sendPool.execute(() -> {
            String localId = ChatSendStateHelper.generateLocalId();
            String displayName = MediaPickerHelper.formatCameraDisplayName(System.currentTimeMillis());
            String mime = "image/jpeg";
            File outboxFile;
            try {
                if (capturedFile != null && capturedFile.isFile() && capturedFile.length() > 0L) {
                    outboxFile = MediaPickerHelper.stageCameraCaptureWithExifFix(
                            MainActivity.this,
                            capturedFile,
                            localId,
                            displayName
                    );
                } else if (fallbackBitmap != null) {
                    outboxFile = MediaPickerHelper.stageBitmapToOutbox(
                            MainActivity.this,
                            fallbackBitmap,
                            localId,
                            displayName
                    );
                } else {
                    throw new IllegalStateException("未获取到拍摄照片");
                }
            } catch (Throwable e) {
                String reason = ChatSendStateHelper.sanitizeFailReason(e.getMessage());
                uiHandler.post(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(MainActivity.this, "处理拍摄照片失败：" + reason, Toast.LENGTH_SHORT).show();
                    }
                });
                return;
            } finally {
                if (capturedFile != null) {
                    LocalCacheDb.deleteOutboxFileQuietly(capturedFile.getAbsolutePath());
                }
            }

            Models.ChatMessage optimistic = ChatSendStateHelper.createOptimisticAttachmentMessage(
                    roomToken,
                    displayName,
                    mime,
                    outboxFile.length(),
                    outboxFile.getAbsolutePath(),
                    authSnapshot,
                    Models.nowIsoUtc(),
                    localId
            );
            if (authSnapshot.isAdmin && roomToken.equals(chatView.getRoomToken())) {
                optimistic.visibility = chatView.resolveCurrentSendVisibility();
            }
            cacheDb.upsertLocalMessage(accKey, optimistic);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                    chatView.appendOptimisticMessage(optimistic);
                }
            });
            dispatchAttachmentSend(accKey, optimistic, asStaff);
        });
    }

    private void flushDeferredCameraCaptureIfReady() {
        if (!authState.authenticated || authState.accountKey().isEmpty()) return;
        File file = deferredCameraCaptureFile;
        Bitmap bmp = deferredCameraFallbackBitmap;
        String room = deferredCameraRoomToken;
        if (file == null && bmp == null) return;
        deferredCameraCaptureFile = null;
        deferredCameraFallbackBitmap = null;
        deferredCameraRoomToken = "";
        uploadCameraCaptureResult(room, file, bmp);
    }

    @SuppressWarnings("deprecation")
    private static Bitmap extractCameraFallbackBitmap(Intent data) {
        if (data == null) return null;
        Bundle extras = data.getExtras();
        if (extras == null) return null;
        Object raw = extras.get("data");
        return (raw instanceof Bitmap) ? (Bitmap) raw : null;
    }

    private void uploadAttachmentUri(Uri uri) {
        final String roomToken = chatView.getRoomToken();
        if (uri == null || roomToken.isEmpty()) return;
        chatView.hidePlusPanel();

        final String accKey = authState.accountKey();
        final boolean asStaff = authState.isAdmin;
        final Models.AuthState authSnapshot = authState;
        final String sendVisibility = chatView.resolveCurrentSendVisibility();
        sendPool.execute(() -> {
            String localId = ChatSendStateHelper.generateLocalId();
            File outboxFile;
            String fileName;
            String mime;
            try {
                fileName = queryFileName(uri);
                mime = getContentResolver().getType(uri);
                if (mime == null || mime.isEmpty()) {
                    mime = AppState.resolveMimeType(fileName, "application/octet-stream");
                }
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    outboxFile = LocalCacheDb.stageOutboxAttachment(MainActivity.this, localId, fileName, in);
                }
            } catch (Throwable e) {
                String reason = ChatSendStateHelper.sanitizeFailReason(e.getMessage());
                uiHandler.post(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(MainActivity.this, "读取附件失败：" + reason, Toast.LENGTH_SHORT).show();
                    }
                });
                return;
            }

            Models.ChatMessage optimistic = ChatSendStateHelper.createOptimisticAttachmentMessage(
                    roomToken,
                    fileName,
                    mime,
                    outboxFile.length(),
                    outboxFile.getAbsolutePath(),
                    authSnapshot,
                    Models.nowIsoUtc(),
                    localId
            );
            optimistic.visibility = sendVisibility;
            cacheDb.upsertLocalMessage(accKey, optimistic);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                    chatView.appendOptimisticMessage(optimistic);
                }
            });
            dispatchAttachmentSend(accKey, optimistic, asStaff);
        });
    }

    private boolean dispatchAttachmentSend(String accKey, Models.ChatMessage localMsg, boolean asStaff) {
        final String roomToken = localMsg.roomToken;
        final String localId = localMsg.localId;
        final String localPath = localMsg.localAttachmentPath;
        try {
            File file = (localPath != null && !localPath.isEmpty()) ? new File(localPath) : null;
            if (file == null || !file.isFile()) {
                throw new IllegalStateException("原临时文件已失效，请重新选择发送");
            }
            Models.ChatMessage sent = ApiClient.sendFileMessage(
                    MainActivity.this,
                    roomToken,
                    localMsg.attachmentName,
                    localMsg.attachmentMime,
                    file,
                    asStaff,
                    localMsg.visibility
            );
            LocalCacheDb.deleteOutboxFileQuietly(localPath);
            if (sent != null) {
                cacheDb.replaceLocalWithServerMessage(accKey, roomToken, localId, sent);
            } else {
                cacheDb.deleteLocalMessage(accKey, roomToken, localId);
            }
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (sent != null) {
                    if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                        chatView.replaceLocalMessageWithServer(localId, sent);
                    }
                    applySentMessageToCachedRooms(roomToken, sent);
                    markRoomReadAsync(roomToken, sent.id);
                } else if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                    chatView.removeLocalMessage(localId);
                    syncRoomMessagesIncremental(roomToken, false);
                }
            });
            return false;
        } catch (ApiClient.AuthExpiredException e) {
            uiHandler.post(() -> handleAuthExpired(e.getMessage()));
            return true;
        } catch (Throwable e) {
            String reason = ChatSendStateHelper.sanitizeFailReason(e.getMessage());
            cacheDb.markLocalMessageFailed(accKey, roomToken, localId, reason);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                    chatView.markLocalMessageState(localId, Models.ChatMessage.STATE_FAILED, reason);
                }
            });
            return false;
        }
    }

    private void showFailedMessageActionDialog(Models.ChatMessage msg) {
        if (msg == null || isFinishing() || isDestroyed()) return;
        String detail = (msg.failReason != null && !msg.failReason.trim().isEmpty())
                ? msg.failReason.trim()
                : "网络异常，消息未送达";
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("消息发送失败")
                .setMessage(detail)
                .setPositiveButton("重新发送", (d, which) -> retryFailedMessage(msg))
                .setNeutralButton("删除", (d, which) -> deleteFailedMessage(msg))
                .setNegativeButton("取消", null)
                .create();
        dialog.show();
        Button posBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (posBtn != null) {
            posBtn.setTextColor(theme.accentGreen);
            posBtn.setTypeface(Typeface.DEFAULT_BOLD);
        }
        Button neutralBtn = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (neutralBtn != null) {
            neutralBtn.setTextColor(Color.parseColor("#FA5151"));
        }
    }

    private void retryFailedMessage(Models.ChatMessage msg) {
        if (msg == null || msg.localId == null || msg.localId.isEmpty()) return;
        if (msg.hasAttachment()) {
            String lp = msg.localAttachmentPath != null ? msg.localAttachmentPath.trim() : "";
            if (lp.isEmpty() || !new File(lp).isFile()) {
                Toast.makeText(this, "原临时文件已失效，请重新选择发送", Toast.LENGTH_LONG).show();
                return;
            }
        }
        msg.sendState = Models.ChatMessage.STATE_SENDING;
        msg.failReason = "";
        chatView.markLocalMessageState(msg.localId, Models.ChatMessage.STATE_SENDING, "");

        final String accKey = authState.accountKey();
        final boolean asStaff = authState.isAdmin;
        sendPool.execute(() -> {
            cacheDb.markLocalMessageSending(accKey, msg.roomToken, msg.localId);
            if (msg.hasAttachment()) {
                dispatchAttachmentSend(accKey, msg, asStaff);
            } else {
                dispatchTextSend(accKey, msg, asStaff);
            }
        });
    }

    private void deleteFailedMessage(Models.ChatMessage msg) {
        if (msg == null || msg.localId == null || msg.localId.isEmpty()) return;
        chatView.removeLocalMessage(msg.localId);
        final String accKey = authState.accountKey();
        final String roomToken = msg.roomToken;
        final String localId = msg.localId;
        final String localPath = msg.localAttachmentPath;
        ioPool.execute(() -> {
            cacheDb.deleteLocalMessage(accKey, roomToken, localId);
            LocalCacheDb.deleteOutboxFileQuietly(localPath);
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

        final String accKey = authState.accountKey();
        boolean viewingThisRoom = inChatScreen && roomToken.equals(chatView.getRoomToken());
        if (viewingThisRoom) {
            ChatSendStateHelper.MergeIncomingResult mergeRes = chatView.mergeIncomingSseMessage(message, false);
            final String matchedLocalId = mergeRes.getMatchedLocalId();
            final String matchedLocalAttPath = mergeRes.getMatchedLocalAttachmentPath();
            if (matchedLocalId != null && !matchedLocalId.isEmpty()) {
                ioPool.execute(() -> {
                    cacheDb.replaceLocalWithServerMessage(accKey, roomToken, matchedLocalId, message);
                    LocalCacheDb.deleteOutboxFileQuietly(matchedLocalAttPath);
                });
            } else {
                ioPool.execute(() -> cacheDb.upsertServerMessage(accKey, roomToken, message));
            }
            markRoomReadAsync(roomToken, message.id);
        } else {
            ioPool.execute(() -> cacheDb.upsertServerMessage(accKey, roomToken, message));
        }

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
        RoomListSortHelper.applyMessageUpdate(target, message, System.currentTimeMillis());

        boolean isSelfOrStaffOwn = (authState.isAdmin && "staff".equalsIgnoreCase(message.senderRole))
                || (!authState.isAdmin && "customer".equalsIgnoreCase(message.senderRole) && !authState.userId.isEmpty() && message.senderId.equals(authState.userId));
        boolean alreadyRead = message.id > 0L && message.id <= target.lastReadMsgId;
        if (RoomListSortHelper.shouldIncrementUnreadForMessage(viewingThisRoom, isSelfOrStaffOwn, alreadyRead, message)) {
            target.unreadCount += 1;
        } else if (viewingThisRoom) {
            target.applyReadMonotonic(message.id, 0);
        }

        renderRoomList();
        final Models.RoomInfo updatedTarget = target;
        ioPool.execute(() -> cacheDb.upsertRoom(accKey, updatedTarget));
    }

    @Override
    public void onMessageDeletedEvent(String roomToken, long messageId) {
        if (isFinishing() || isDestroyed()) return;
        applyMessageDeletedLocally(roomToken, messageId);
    }

    @Override
    public void onReadEvent(String roomToken, long lastReadMsgId, int unreadCount) {
        if (isFinishing() || isDestroyed()) return;
        if (unreadCount <= 0 && roomToken != null && !roomToken.isEmpty()) {
            ChatPushService.cancelRoomNotification(this, roomToken);
        }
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
    public void onReadReceiptEvent(Models.ReadReceiptEvent event) {
        if (isFinishing() || isDestroyed() || !authState.isAdmin || event == null) return;
        String roomToken = event.roomToken != null ? event.roomToken.trim() : "";
        if (roomToken.isEmpty()) return;

        if (RoomMembersHelper.isAiRole(event.role) || "ai:assistant".equals(event.memberId)) {
            Models.RoomMember prevAssistant = roomAssistantByToken.get(roomToken);
            ReadReceiptHelper.AssistantApplyResult applied =
                    ReadReceiptHelper.applyReadReceiptToAssistant(prevAssistant, event);
            List<Models.RoomMember> existingMembers = roomMembersByToken.get(roomToken);
            if (applied.getChanged() && applied.getAssistant() != null) {
                Models.RoomMember updatedAssistant = applied.getAssistant();
                roomAssistantByToken.put(roomToken, updatedAssistant);
                if (existingMembers != null) {
                    if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                        chatView.setRoomMembers(existingMembers, updatedAssistant);
                    }
                    if (readReceiptDialog != null && readReceiptDialog.isShowing()
                            && roomToken.equals(readReceiptDialog.getRoomToken())) {
                        readReceiptDialog.updateMembers(existingMembers, updatedAssistant);
                    }
                }
            }
            if ((!applied.getMatched() || existingMembers == null)
                    && inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                loadRoomMembersAsync(roomToken, true);
            }
            return;
        }

        List<Models.RoomMember> existing = roomMembersByToken.get(roomToken);
        if (existing != null) {
            ReadReceiptHelper.ApplyResult applied = ReadReceiptHelper.applyReadReceiptToMembers(existing, event);
            if (applied.getChanged()) {
                List<Models.RoomMember> updated = new ArrayList<>(applied.getMembers());
                roomMembersByToken.put(roomToken, updated);
                Models.RoomMember assistant = roomAssistantByToken.get(roomToken);
                if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                    chatView.setRoomMembers(updated, assistant);
                }
                if (readReceiptDialog != null && readReceiptDialog.isShowing()
                        && roomToken.equals(readReceiptDialog.getRoomToken())) {
                    readReceiptDialog.updateMembers(updated, assistant);
                }
            }
            if (!applied.getMatched() && inChatScreen && roomToken.equals(chatView.getRoomToken())) {
                loadRoomMembersAsync(roomToken, true);
            }
        } else if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
            loadRoomMembersAsync(roomToken, true);
        }
    }

    @Override
    public void onPresenceEvent(String roomToken, int totalCount, int onlineCount, int offlineCount) {
        if (isFinishing() || isDestroyed() || roomToken == null || roomToken.isEmpty()) return;
        applyRoomMemberCountsToCache(roomToken, totalCount, onlineCount);
        if (inChatScreen && roomToken.equals(chatView.getRoomToken())) {
            chatView.updateRoomMemberCount(totalCount);
            if (roomMembersDialog != null && roomMembersDialog.isShowing()
                    && roomToken.equals(roomMembersDialog.getRoomToken())) {
                cancelPendingPresenceRefresh();
                pendingPresenceRefreshTask = () -> {
                    pendingPresenceRefreshTask = null;
                    if (!isFinishing() && !isDestroyed()
                            && roomMembersDialog != null && roomMembersDialog.isShowing()
                            && roomToken.equals(roomMembersDialog.getRoomToken())) {
                        loadRoomMembersAsync(roomToken, true);
                    }
                };
                uiHandler.postDelayed(pendingPresenceRefreshTask, 500L);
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
        if (handlePossibleIncomingShare(intent)) {
            return;
        }
        String token = extractTokenFromIntent(intent);
        if (!token.isEmpty()) {
            if (authState.authenticated) {
                openRoom(token, "", "");
            } else {
                pendingRoomToken = token;
            }
        }
    }

    private boolean handlePossibleIncomingShare(Intent intent) {
        IncomingShareHelper.RawShareRequest raw = IncomingShareHelper.extractFromIntent(intent);
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        IncomingShareHelper.clearConsumedShareIntent(intent);
        if (stagingIncomingShare) {
            Toast.makeText(this, "正在准备分享内容，请稍候...", Toast.LENGTH_SHORT).show();
            return true;
        }
        stagingIncomingShare = true;
        Toast.makeText(this, "正在读取分享内容...", Toast.LENGTH_SHORT).show();
        ioPool.execute(() -> {
            IncomingShareHelper.StagedSharePayload staged =
                    IncomingShareHelper.stageIncomingShare(getApplicationContext(), raw);
            uiHandler.post(() -> {
                stagingIncomingShare = false;
                if (isFinishing() || isDestroyed()) {
                    IncomingShareHelper.cleanupStagedPayload(staged);
                    return;
                }
                if (staged == null || staged.isEmpty()) {
                    Toast.makeText(MainActivity.this, "无法读取分享的文件内容，请重试", Toast.LENGTH_LONG).show();
                    return;
                }
                replacePendingSharePayload(staged);
                if (staged.getSkippedCount() > 0) {
                    Toast.makeText(
                            MainActivity.this,
                            "已忽略 " + staged.getSkippedCount() + " 个不可读取的文件",
                            Toast.LENGTH_SHORT
                    ).show();
                }
                if (authState.authenticated) {
                    if (!authState.isAdmin && authState.needNickname) {
                        showNicknameOnboardingDialog();
                    } else {
                        showPendingShareTargetDialog();
                        if (cachedRooms.isEmpty()) {
                            refreshRooms(false);
                        }
                    }
                } else if (authBootstrapped) {
                    Toast.makeText(MainActivity.this, "请先登录舰桥，登录后自动继续发送", Toast.LENGTH_LONG).show();
                }
            });
        });
        return true;
    }

    private void replacePendingSharePayload(IncomingShareHelper.StagedSharePayload next) {
        IncomingShareHelper.StagedSharePayload old = pendingSharePayload;
        pendingSharePayload = next;
        if (old != null && old != next) {
            IncomingShareHelper.cleanupStagedPayload(old);
        }
    }

    private void dismissShareTargetDialogOnly() {
        if (activeShareTargetDialog != null) {
            activeShareTargetDialog.dismissCompleted();
            activeShareTargetDialog = null;
        }
    }

    private void showPendingShareTargetDialog() {
        if (isFinishing() || isDestroyed()) return;
        IncomingShareHelper.StagedSharePayload payload = pendingSharePayload;
        if (payload == null || payload.isEmpty()) return;

        dismissShareTargetDialogOnly();
        ShareTargetDialog dlg = new ShareTargetDialog(
                this,
                theme,
                payload,
                cachedRooms,
                ApiClient.getPinnedRoomOrder(this),
                new ShareTargetDialog.Listener() {
                    @Override
                    public void onConfirmSend(Models.RoomInfo room) {
                        sendPendingShareToRoom(room);
                    }

                    @Override
                    public void onRequestRefreshRooms() {
                        refreshRooms(true);
                    }

                    @Override
                    public void onCancelled() {
                        activeShareTargetDialog = null;
                        IncomingShareHelper.StagedSharePayload toClean = pendingSharePayload;
                        pendingSharePayload = null;
                        if (toClean != null) {
                            ioPool.execute(() -> IncomingShareHelper.cleanupStagedPayload(toClean));
                        }
                    }
                }
        );
        activeShareTargetDialog = dlg;
        dlg.show();
    }

    private void sendPendingShareToRoom(Models.RoomInfo targetRoom) {
        IncomingShareHelper.StagedSharePayload payload = pendingSharePayload;
        if (targetRoom == null || targetRoom.token == null || targetRoom.token.isEmpty()
                || payload == null || payload.isEmpty()) {
            dismissShareTargetDialogOnly();
            return;
        }

        final String roomToken = targetRoom.token;
        final String roomName = targetRoom.displayName();
        final int totalItems = payload.totalSendItemCount();

        ioPool.execute(() -> {
            int sentCount = 0;
            int failCount = 0;
            String lastError = "";
            Models.ChatMessage lastSentMsg = null;

            List<IncomingShareHelper.StagedShareFile> files = payload.getFiles();
            for (int i = 0; i < files.size(); i++) {
                final int step = i + 1;
                uiHandler.post(() -> {
                    if (activeShareTargetDialog != null && activeShareTargetDialog.isShowing()) {
                        String tip = totalItems > 1
                                ? ("正在发送 (" + step + "/" + totalItems + ")...")
                                : "正在发送文件...";
                        activeShareTargetDialog.setSendingState(true, tip);
                    }
                });
                IncomingShareHelper.StagedShareFile sf = files.get(i);
                try {
                    Models.ChatMessage sent = ApiClient.sendFileMessage(
                            MainActivity.this,
                            roomToken,
                            sf.getDisplayName(),
                            sf.getMimeType(),
                            sf.getFile(),
                            authState.isAdmin
                    );
                    sentCount++;
                    if (sent != null) {
                        lastSentMsg = sent;
                        cacheDb.upsertServerMessage(authState.accountKey(), roomToken, sent);
                    }
                } catch (ApiClient.AuthExpiredException e) {
                    uiHandler.post(() -> {
                        dismissShareTargetDialogOnly();
                        handleAuthExpired(e.getMessage());
                        Toast.makeText(MainActivity.this, "登录后将自动继续发送", Toast.LENGTH_LONG).show();
                    });
                    return;
                } catch (Throwable e) {
                    failCount++;
                    lastError = e.getMessage() != null ? e.getMessage() : "网络异常";
                }
            }

            String text = payload.getSharedText();
            if (text != null && !text.trim().isEmpty()) {
                final int step = files.size() + 1;
                uiHandler.post(() -> {
                    if (activeShareTargetDialog != null && activeShareTargetDialog.isShowing()) {
                        String tip = totalItems > 1
                                ? ("正在发送 (" + step + "/" + totalItems + ")...")
                                : "正在发送文本...";
                        activeShareTargetDialog.setSendingState(true, tip);
                    }
                });
                try {
                    Models.ChatMessage sent = ApiClient.sendTextMessage(
                            MainActivity.this,
                            roomToken,
                            text.trim(),
                            authState.isAdmin
                    );
                    sentCount++;
                    if (sent != null) {
                        lastSentMsg = sent;
                        cacheDb.upsertServerMessage(authState.accountKey(), roomToken, sent);
                    }
                } catch (ApiClient.AuthExpiredException e) {
                    uiHandler.post(() -> {
                        dismissShareTargetDialogOnly();
                        handleAuthExpired(e.getMessage());
                        Toast.makeText(MainActivity.this, "登录后将自动继续发送", Toast.LENGTH_LONG).show();
                    });
                    return;
                } catch (Throwable e) {
                    failCount++;
                    lastError = e.getMessage() != null ? e.getMessage() : "网络异常";
                }
            }

            IncomingShareHelper.cleanupStagedPayload(payload);
            final int finalSent = sentCount;
            final int finalFail = failCount;
            final String finalErr = lastError;
            final Models.ChatMessage finalLastMsg = lastSentMsg;

            uiHandler.post(() -> {
                pendingSharePayload = null;
                dismissShareTargetDialogOnly();
                if (isFinishing() || isDestroyed()) return;

                if (finalLastMsg != null) {
                    applySentMessageToCachedRooms(roomToken, finalLastMsg);
                }
                if (finalSent > 0) {
                    openRoom(roomToken, targetRoom.displayName(), targetRoom.customerPhone);
                }

                if (finalFail == 0 && finalSent > 0) {
                    Toast.makeText(MainActivity.this, "已发送至 " + roomName, Toast.LENGTH_SHORT).show();
                } else if (finalSent > 0) {
                    Toast.makeText(
                            MainActivity.this,
                            "已发送 " + finalSent + " 项，失败 " + finalFail + " 项：" + finalErr,
                            Toast.LENGTH_LONG
                    ).show();
                } else {
                    Toast.makeText(
                            MainActivity.this,
                            "发送失败：" + (finalErr.isEmpty() ? "请稍后重试" : finalErr),
                            Toast.LENGTH_LONG
                    ).show();
                }
            });
        });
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
            if (inChatScreen && !chatView.getRoomToken().isEmpty()) {
                ChatPushService.cancelRoomNotification(this, chatView.getRoomToken());
                syncRoomMessagesIncremental(chatView.getRoomToken(), false);
            }
            configView.refreshDynamicStatuses();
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
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingCameraCapturePath != null && !pendingCameraCapturePath.isEmpty()) {
            outState.putString(STATE_PENDING_CAMERA_PATH, pendingCameraCapturePath);
        }
        if (pendingCameraRoomToken != null && !pendingCameraRoomToken.isEmpty()) {
            outState.putString(STATE_PENDING_CAMERA_ROOM, pendingCameraRoomToken);
        }
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (savedInstanceState != null) {
            String savedPath = savedInstanceState.getString(STATE_PENDING_CAMERA_PATH, "");
            String savedRoom = savedInstanceState.getString(STATE_PENDING_CAMERA_ROOM, "");
            if (savedPath != null && !savedPath.isEmpty()) {
                pendingCameraCapturePath = savedPath;
            }
            if (savedRoom != null && !savedRoom.isEmpty()) {
                pendingCameraRoomToken = savedRoom;
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA_PERMISSION) {
            String targetRoom = pendingCameraPermissionRoomToken;
            pendingCameraPermissionRoomToken = "";
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                launchSystemCameraCapture(targetRoom);
            } else if (!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                showCameraPermissionSettingsDialog();
            } else {
                Toast.makeText(this, "未获得相机权限，无法拍摄照片", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppUpdater.REQ_UNKNOWN_APP_SOURCES) {
            AppUpdater.onUnknownSourcesResult(this);
            return;
        }
        if (requestCode == REQ_PICK_IMAGE_MULTI) {
            if (resultCode == RESULT_OK) {
                MediaPickerHelper.PickedAndroidUriResult picked = MediaPickerHelper.extractUrisFromResultIntent(
                        data,
                        ChatComposerState.MAX_MULTI_PICK_COUNT
                );
                if (picked.getTruncated()) {
                    Toast.makeText(
                            this,
                            MediaPickerHelper.formatMultiPickLimitNotice(ChatComposerState.MAX_MULTI_PICK_COUNT),
                            Toast.LENGTH_LONG
                    ).show();
                }
                if (!picked.getUris().isEmpty()) {
                    uploadAttachmentUrisBatch(picked.getUris());
                } else {
                    Toast.makeText(this, "未获取到所选图片，请重试", Toast.LENGTH_SHORT).show();
                }
            }
            return;
        }
        if (requestCode == REQ_CAMERA_CAPTURE) {
            final String capturePath = pendingCameraCapturePath;
            final String captureRoom = pendingCameraRoomToken;
            pendingCameraCapturePath = "";
            pendingCameraRoomToken = "";

            if (resultCode != RESULT_OK) {
                if (capturePath != null && !capturePath.isEmpty()) {
                    ioPool.execute(() -> LocalCacheDb.deleteOutboxFileQuietly(capturePath));
                }
                return;
            }

            File capturedFile = (capturePath != null && !capturePath.isEmpty()) ? new File(capturePath) : null;
            boolean hasPrimaryFile = capturedFile != null && capturedFile.isFile() && capturedFile.length() > 0L;
            Bitmap fallbackBitmap = hasPrimaryFile ? null : extractCameraFallbackBitmap(data);

            if (!hasPrimaryFile && fallbackBitmap == null) {
                if (capturedFile != null) {
                    final String emptyPath = capturedFile.getAbsolutePath();
                    ioPool.execute(() -> LocalCacheDb.deleteOutboxFileQuietly(emptyPath));
                }
                Toast.makeText(this, "未获取到拍摄照片，请重试", Toast.LENGTH_SHORT).show();
                return;
            }

            String targetRoom = (captureRoom != null && !captureRoom.isEmpty())
                    ? captureRoom
                    : chatView.getRoomToken();
            if (!authState.authenticated || authState.accountKey().isEmpty()) {
                deferredCameraCaptureFile = hasPrimaryFile ? capturedFile : null;
                deferredCameraFallbackBitmap = fallbackBitmap;
                deferredCameraRoomToken = targetRoom;
                if ((pendingRoomToken == null || pendingRoomToken.isEmpty())
                        && targetRoom != null && !targetRoom.isEmpty()) {
                    pendingRoomToken = targetRoom;
                }
                return;
            }
            uploadCameraCaptureResult(targetRoom, hasPrimaryFile ? capturedFile : null, fallbackBitmap);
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
        if (activeBottomTab == BOTTOM_TAB_CONFIG) {
            selectBottomTab(BOTTOM_TAB_MESSAGES);
            return;
        }
        if (roomListView.handleBackPress()) {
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
        int bgColor = Color.parseColor(isDark ? "#181818" : "#EDEDED");
        int navColor = Color.parseColor(isDark ? "#181818" : "#F7F7F7");
        Window w = getWindow();
        if (w == null) return;
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(bgColor);
        w.setNavigationBarColor(navColor);
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                WindowInsetsController controller = w.getInsetsController();
                if (controller != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    controller.setSystemBarsAppearance(isDark ? 0 : mask, mask);
                }
            } catch (Throwable ignored) {}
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
        dismissRoomMembersDialog();
        dismissShareTargetDialogOnly();
        IncomingShareHelper.StagedSharePayload leftover = pendingSharePayload;
        pendingSharePayload = null;
        if (leftover != null) {
            IncomingShareHelper.cleanupStagedPayload(leftover);
        }
        uiHandler.removeCallbacksAndMessages(null);
        sseClient.stop();
        chatView.destroy();
        ioPool.shutdownNow();
        sendPool.shutdownNow();
        super.onDestroy();
    }
}
