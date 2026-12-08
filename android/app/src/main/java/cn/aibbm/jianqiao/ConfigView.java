package cn.aibbm.jianqiao;

import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public final class ConfigView extends LinearLayout {
    public interface Callback {
        void onScanQrClick();
        void onReconnectPushClick();
        void onClearCacheClick();
        void onUpdateCheckClick();
        void onLogoutClick();
    }

    private final UiTheme theme;
    private final Callback callback;

    private final TextView avatarView;
    private final TextView nameView;
    private final TextView roleBadgeView;
    private final TextView phoneView;
    private final TextView notifStatusView;
    private final TextView batteryStatusView;
    private final TextView pushStatusView;
    private final TextView cacheSizeView;
    private final TextView versionStatusView;

    public ConfigView(Context ctx, UiTheme theme, Callback callback) {
        super(ctx);
        this.theme = theme;
        this.callback = callback;

        setOrientation(LinearLayout.VERTICAL);
        setBackgroundColor(theme.bgPrimary);

        // Top header bar matching RoomListView
        FrameLayout header = new FrameLayout(ctx);
        header.setBackgroundColor(theme.bgHeader);
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 50)));

        TextView titleTv = new TextView(ctx);
        titleTv.setText("配置");
        titleTv.setTextSize(18);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(theme.textPrimary);
        FrameLayout.LayoutParams tLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.gravity = Gravity.CENTER;
        header.addView(titleTv, tLp);

        View topDiv = new View(ctx);
        topDiv.setBackgroundColor(theme.divider);
        addView(topDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setFillViewport(true);
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 24));
        scroll.addView(body, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 1. Account Card
        LinearLayout accountCard = makeCard(ctx);
        accountCard.setOrientation(LinearLayout.HORIZONTAL);
        accountCard.setGravity(Gravity.CENTER_VERTICAL);
        accountCard.setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 16));
        body.addView(accountCard, makeCardLp(ctx, 0));

        avatarView = new TextView(ctx);
        avatarView.setText("舰桥");
        avatarView.setTextSize(16);
        avatarView.setTypeface(Typeface.DEFAULT_BOLD);
        avatarView.setTextColor(Color.WHITE);
        avatarView.setGravity(Gravity.CENTER);
        avatarView.setBackground(UiTheme.rounded(UiTheme.AVATAR_PALETTE[0], UiTheme.dp(ctx, 12)));
        int avSz = UiTheme.dp(ctx, 50);
        LayoutParams avLp = new LayoutParams(avSz, avSz);
        avLp.rightMargin = UiTheme.dp(ctx, 14);
        accountCard.addView(avatarView, avLp);

        LinearLayout accInfo = new LinearLayout(ctx);
        accInfo.setOrientation(LinearLayout.VERTICAL);
        accountCard.addView(accInfo, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout accNameRow = new LinearLayout(ctx);
        accNameRow.setOrientation(LinearLayout.HORIZONTAL);
        accNameRow.setGravity(Gravity.CENTER_VERTICAL);
        accInfo.addView(accNameRow, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        nameView = new TextView(ctx);
        nameView.setText("已登录");
        nameView.setTextSize(17);
        nameView.setTypeface(Typeface.DEFAULT_BOLD);
        nameView.setTextColor(theme.textPrimary);
        accNameRow.addView(nameView, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        roleBadgeView = new TextView(ctx);
        roleBadgeView.setText("客户");
        roleBadgeView.setTextSize(11);
        roleBadgeView.setTypeface(Typeface.DEFAULT_BOLD);
        roleBadgeView.setPadding(UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 2));
        LayoutParams rbLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rbLp.leftMargin = UiTheme.dp(ctx, 8);
        accNameRow.addView(roleBadgeView, rbLp);

        phoneView = new TextView(ctx);
        phoneView.setText("手机号已验证");
        phoneView.setTextSize(13);
        phoneView.setTextColor(theme.textSecondary);
        LayoutParams phLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phLp.topMargin = UiTheme.dp(ctx, 4);
        accInfo.addView(phoneView, phLp);

        // 2. Notification & Keep-Alive Section
        body.addView(makeSectionTitle(ctx, "消息推送与后台保活"));
        LinearLayout pushCard = makeCard(ctx);
        body.addView(pushCard, makeCardLp(ctx, 0));

        notifStatusView = addSettingRow(ctx, pushCard, "系统通知权限", "允许声音与横幅提醒", "检查中", false, v -> openNotificationSettings(ctx));
        addInnerDivider(ctx, pushCard);
        batteryStatusView = addSettingRow(ctx, pushCard, "后台保活与电池优化", "一键忽略电池优化、小米等厂商自启动与加锁引导", "检查中", false, v -> showKeepAliveWizardDialog(ctx));
        addInnerDivider(ctx, pushCard);
        pushStatusView = addSettingRow(ctx, pushCard, "实时消息通道", "前台与后台长连接状态，点击重连", "在线", true, v -> callback.onReconnectPushClick());

        // 3. Tools & App Management Section
        body.addView(makeSectionTitle(ctx, "应用与工具"));
        LinearLayout appCard = makeCard(ctx);
        body.addView(appCard, makeCardLp(ctx, 0));

        addSettingRow(ctx, appCard, "扫一扫登录电脑端", "扫码授权网页端或 Windows 桌面端", "打开扫码", false, v -> callback.onScanQrClick());
        addInnerDivider(ctx, appCard);
        cacheSizeView = addSettingRow(ctx, appCard, "清理本地附件缓存", "释放已预览的图片与文档缓存", "0 B", false, v -> callback.onClearCacheClick());
        addInnerDivider(ctx, appCard);
        versionStatusView = addSettingRow(ctx, appCard, "检查版本更新", "当前版本 " + resolveVersionName(ctx), "检查更新", false, v -> callback.onUpdateCheckClick());

        // 4. Logout Card
        LinearLayout logoutCard = makeCard(ctx);
        logoutCard.setGravity(Gravity.CENTER);
        logoutCard.setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 14));
        logoutCard.setOnClickListener(v -> callback.onLogoutClick());
        TextView logoutTv = new TextView(ctx);
        logoutTv.setText("退出登录");
        logoutTv.setTextSize(16);
        logoutTv.setTypeface(Typeface.DEFAULT_BOLD);
        logoutTv.setTextColor(theme.badgeRed);
        logoutTv.setGravity(Gravity.CENTER);
        logoutCard.addView(logoutTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(logoutCard, makeCardLp(ctx, UiTheme.dp(ctx, 20)));
    }

    private LinearLayout makeCard(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 12)));
        return card;
    }

    private LayoutParams makeCardLp(Context ctx, int topMarginPx) {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMarginPx;
        return lp;
    }

    private TextView makeSectionTitle(Context ctx, String title) {
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextSize(12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(theme.textSecondary);
        tv.setPadding(UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 6));
        return tv;
    }

    private void addInnerDivider(Context ctx, LinearLayout card) {
        View d = new View(ctx);
        d.setBackgroundColor(theme.divider);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = UiTheme.dp(ctx, 16);
        card.addView(d, lp);
    }

    private TextView addSettingRow(
            Context ctx,
            LinearLayout card,
            String title,
            String subtitle,
            String statusText,
            boolean highlightStatus,
            OnClickListener listener
    ) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 13), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 13));
        row.setOnClickListener(listener);
        card.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        row.addView(left, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(15);
        titleTv.setTextColor(theme.textPrimary);
        left.addView(titleTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(ctx);
            subTv.setText(subtitle);
            subTv.setTextSize(12);
            subTv.setTextColor(theme.textMuted);
            LayoutParams sLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = UiTheme.dp(ctx, 2);
            left.addView(subTv, sLp);
        }

        TextView statusTv = new TextView(ctx);
        statusTv.setText(statusText);
        statusTv.setTextSize(13);
        statusTv.setTextColor(highlightStatus ? theme.accentGreen : theme.textSecondary);
        LayoutParams stLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.leftMargin = UiTheme.dp(ctx, 8);
        row.addView(statusTv, stLp);

        UiIcons.IconView arrow = UiIcons.create(ctx, UiIcons.ICON_CHEVRON_RIGHT, theme.textMuted, 1.6f);
        LayoutParams aLp = new LayoutParams(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 16));
        aLp.leftMargin = UiTheme.dp(ctx, 4);
        row.addView(arrow, aLp);

        return statusTv;
    }

    public void bind(Models.AuthState authState) {
        if (authState != null && authState.authenticated) {
            String display = authState.displayIdentity();
            nameView.setText(display);
            avatarView.setText(Models.avatarText(display));
            if (authState.isAdmin) {
                roleBadgeView.setText("官方管理员");
                roleBadgeView.setTextColor(theme.officialBadgeText);
                roleBadgeView.setBackground(UiTheme.rounded(theme.officialBadgeBg, UiTheme.dp(getContext(), 6)));
                avatarView.setBackground(UiTheme.rounded(UiTheme.AVATAR_PALETTE[0], UiTheme.dp(getContext(), 12)));
            } else {
                roleBadgeView.setText("客户账号");
                roleBadgeView.setTextColor(theme.assistantBadgeText);
                roleBadgeView.setBackground(UiTheme.rounded(theme.assistantBadgeBg, UiTheme.dp(getContext(), 6)));
                avatarView.setBackground(UiTheme.rounded(UiTheme.AVATAR_PALETTE[1], UiTheme.dp(getContext(), 12)));
            }
            String phone = !authState.phoneMasked.isEmpty() ? authState.phoneMasked : authState.phone;
            phoneView.setText(phone != null && !phone.isEmpty() ? ("绑定手机：" + phone) : "当前会话已通过安全认证");
        }
        refreshDynamicStatuses();
    }

    public void refreshDynamicStatuses() {
        Context ctx = getContext();
        boolean notifEnabled = isNotificationsEnabled(ctx);
        notifStatusView.setText(notifEnabled ? "已开启" : "未开启");
        notifStatusView.setTextColor(notifEnabled ? theme.accentGreen : theme.badgeRed);

        boolean batteryIgnored = KeepAliveHelper.isIgnoringBatteryOptimizations(ctx);
        batteryStatusView.setText(batteryIgnored ? "已放行" : "建议设置");
        batteryStatusView.setTextColor(batteryIgnored ? theme.accentGreen : Color.parseColor("#D97706"));

        pushStatusView.setText("实时在线");
        pushStatusView.setTextColor(theme.accentGreen);

        long bytes = FileDownloader.getCacheSizeBytes(ctx);
        cacheSizeView.setText(bytes > 0 ? Models.formatFileSize(bytes) : "0 B");
        versionStatusView.setText("v" + resolveVersionName(ctx));
    }

    private static boolean isNotificationsEnabled(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm == null || nm.areNotificationsEnabled();
        } catch (Exception e) {
            return true;
        }
    }

    private static String resolveVersionName(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.isEmpty()) {
                return pi.versionName;
            }
        } catch (Exception ignored) {}
        return "2.5.11";
    }

    private static void openNotificationSettings(Context ctx) {
        try {
            Intent i = new Intent();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                i.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                i.putExtra(Settings.EXTRA_APP_PACKAGE, ctx.getPackageName());
            } else {
                i.setAction(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + ctx.getPackageName()));
            }
            ctx.startActivity(i);
        } catch (Exception ignored) {
            openAppDetails(ctx);
        }
    }

    private void showKeepAliveWizardDialog(Context ctx) {
        boolean batteryIgnored = KeepAliveHelper.isIgnoringBatteryOptimizations(ctx);
        String[] items = new String[]{
                "1. 一键忽略电池优化（" + (batteryIgnored ? "已放行" : "未放行") + "）",
                "2. 去开启自启动 / 无限制省电（适配小米等机型）",
                "3. 查看多任务加锁提示"
        };
        new AlertDialog.Builder(ctx)
                .setTitle("后台保活与电池优化")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        requestBatteryWhitelist(ctx);
                    } else if (which == 1) {
                        openVendorAutoStartSettings(ctx);
                    } else if (which == 2) {
                        showLockTaskGuideDialog(ctx);
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private static void requestBatteryWhitelist(Context ctx) {
        if (KeepAliveHelper.isIgnoringBatteryOptimizations(ctx)) {
            Toast.makeText(ctx, "已加入电池优化白名单，无需重复设置", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            ctx.startActivity(KeepAliveHelper.buildBatteryWhitelistIntent(ctx.getPackageName()));
            return;
        } catch (Exception ignored) {}
        try {
            ctx.startActivity(KeepAliveHelper.buildBatterySettingsFallbackIntent());
            return;
        } catch (Exception ignored) {}
        openAppDetails(ctx);
    }

    private static void openVendorAutoStartSettings(Context ctx) {
        List<Intent> intents = KeepAliveHelper.buildVendorAutoStartIntents(
                KeepAliveHelper.currentManufacturer(),
                ctx.getPackageName()
        );
        PackageManager pm = ctx.getPackageManager();
        for (int idx = 0; idx < intents.size(); idx++) {
            Intent intent = intents.get(idx);
            try {
                if (pm != null && intent.resolveActivity(pm) != null) {
                    ctx.startActivity(intent);
                    if (idx == intents.size() - 1) {
                        Toast.makeText(ctx, "请在应用信息中将省电策略设为无限制并开启自启动", Toast.LENGTH_LONG).show();
                    }
                    return;
                }
            } catch (Exception ignored) {}
        }
        openAppDetails(ctx);
    }

    private static void showLockTaskGuideDialog(Context ctx) {
        String guide = KeepAliveHelper.buildLockTaskGuideText(KeepAliveHelper.currentManufacturer());
        new AlertDialog.Builder(ctx)
                .setTitle("多任务加锁与保活指引")
                .setMessage(guide)
                .setPositiveButton("我知道了", null)
                .show();
    }

    private static void openAppDetails(Context ctx) {
        try {
            ctx.startActivity(KeepAliveHelper.buildAppDetailsIntent(ctx.getPackageName()));
        } catch (Exception ignored) {}
    }
}
