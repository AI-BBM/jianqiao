package cn.aibbm.jianqiao;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

/**
 * WeChat-style bottom sheet dialog showing room member counts (total / online / offline),
 * grouped online & offline human members, separate AI assistant row,
 * and preserved room actions (refresh session & clear cache).
 */
public final class RoomMembersDialog {
    public interface Listener {
        void onRefreshMembersOnly();
        void onRefreshSessionAndMembers();
        void onClearCache();
        void onDismissed();
    }

    private final Context ctx;
    private final UiTheme theme;
    private final boolean isAdmin;
    private final Listener listener;
    private final Dialog dialog;

    private final TextView subtitleView;
    private final Button refreshBtn;
    private final TextView totalValueView;
    private final TextView onlineValueView;
    private final TextView offlineValueView;
    private final LinearLayout stateBox;
    private final ProgressBar loadingBar;
    private final TextView stateTextView;
    private final Button retryBtn;
    private final LinearLayout sectionsContainer;

    private boolean hasLoadedOnce = false;
    private String roomToken = "";

    public RoomMembersDialog(Context ctx, UiTheme theme, String roomToken, String roomName, Listener listener) {
        this(ctx, theme, roomToken, roomName, false, listener);
    }

    public RoomMembersDialog(Context ctx, UiTheme theme, String roomToken, String roomName, boolean isAdmin, Listener listener) {
        this.ctx = ctx;
        this.theme = theme;
        this.isAdmin = isAdmin;
        this.roomToken = roomToken != null ? roomToken : "";
        this.listener = listener;

        dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (listener != null) listener.onDismissed();
        });

        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(theme.bgPrimary);
        float r = UiTheme.dp(ctx, 16);
        sheetBg.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        sheet.setBackground(sheetBg);

        // Top drag handle pill
        LinearLayout handleWrap = new LinearLayout(ctx);
        handleWrap.setGravity(Gravity.CENTER);
        handleWrap.setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 2));
        View handlePill = new View(ctx);
        handlePill.setBackground(UiTheme.rounded(theme.divider, UiTheme.dp(ctx, 3)));
        handleWrap.addView(handlePill, new LinearLayout.LayoutParams(UiTheme.dp(ctx, 36), UiTheme.dp(ctx, 4)));
        sheet.addView(handleWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Header bar
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(ctx);
        titleTv.setText("聊天室信息");
        titleTv.setTextSize(17);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(theme.textPrimary);
        titleCol.addView(titleTv);

        subtitleView = new TextView(ctx);
        subtitleView.setText(roomName != null && !roomName.trim().isEmpty() ? roomName.trim() : "会话");
        subtitleView.setTextSize(12);
        subtitleView.setTextColor(theme.textSecondary);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(subtitleView);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        refreshBtn = makeSmallHeaderButton("刷新", v -> {
            if (listener != null) listener.onRefreshMembersOnly();
        });
        LinearLayout.LayoutParams refLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 32));
        refLp.rightMargin = UiTheme.dp(ctx, 6);
        header.addView(refreshBtn, refLp);

        Button closeBtn = makeSmallHeaderButton("关闭", v -> dismiss());
        header.addView(closeBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 32)));
        sheet.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View topDiv = new View(ctx);
        topDiv.setBackgroundColor(theme.divider);
        sheet.addView(topDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Scrollable middle area
        ScrollView scroll = new ScrollView(ctx);
        scroll.setFillViewport(false);
        int maxScrollH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.56f);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = UiTheme.dp(ctx, 14);
        body.setPadding(pad, UiTheme.dp(ctx, 12), pad, UiTheme.dp(ctx, 12));

        // 3-column summary stats card
        LinearLayout statsCard = new LinearLayout(ctx);
        statsCard.setOrientation(LinearLayout.HORIZONTAL);
        statsCard.setGravity(Gravity.CENTER_VERTICAL);
        statsCard.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 12)));
        statsCard.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 14));

        totalValueView = createStatColumn(statsCard, "已加入", theme.textPrimary);
        addVerticalStatDivider(statsCard);
        onlineValueView = createStatColumn(statsCard, "在线", theme.accentGreen);
        addVerticalStatDivider(statsCard);
        offlineValueView = createStatColumn(statsCard, "离线", theme.textMuted);

        body.addView(statsCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Loading / Error state container
        stateBox = new LinearLayout(ctx);
        stateBox.setOrientation(LinearLayout.VERTICAL);
        stateBox.setGravity(Gravity.CENTER);
        stateBox.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 12)));
        stateBox.setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 22), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 22));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = UiTheme.dp(ctx, 12);

        loadingBar = new ProgressBar(ctx);
        stateBox.addView(loadingBar, new LinearLayout.LayoutParams(UiTheme.dp(ctx, 28), UiTheme.dp(ctx, 28)));

        stateTextView = new TextView(ctx);
        stateTextView.setText("正在加载成员列表...");
        stateTextView.setTextSize(13);
        stateTextView.setTextColor(theme.textSecondary);
        stateTextView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = UiTheme.dp(ctx, 8);
        stateBox.addView(stateTextView, stLp);

        retryBtn = new Button(ctx);
        retryBtn.setText("重新加载");
        retryBtn.setTextSize(13);
        retryBtn.setAllCaps(false);
        retryBtn.setTextColor(Color.WHITE);
        retryBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 8)));
        retryBtn.setPadding(UiTheme.dp(ctx, 18), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 18), UiTheme.dp(ctx, 6));
        retryBtn.setMinHeight(0);
        retryBtn.setMinimumHeight(0);
        retryBtn.setVisibility(View.GONE);
        retryBtn.setOnClickListener(v -> {
            if (listener != null) listener.onRefreshMembersOnly();
        });
        LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 34));
        rtLp.topMargin = UiTheme.dp(ctx, 10);
        stateBox.addView(retryBtn, rtLp);
        body.addView(stateBox, sbLp);

        // Dynamic member sections container
        sectionsContainer = new LinearLayout(ctx);
        sectionsContainer.setOrientation(LinearLayout.VERTICAL);
        sectionsContainer.setVisibility(View.GONE);
        body.addView(sectionsContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll.addView(body, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scroll.setLayoutParams(scrollLp);

        // Wrap ScrollView inside a height-capped FrameLayout so very large member lists scroll smoothly
        FrameLayout scrollCap = new FrameLayout(ctx) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxHSpec = MeasureSpec.makeMeasureSpec(maxScrollH, MeasureSpec.AT_MOST);
                super.onMeasure(widthMeasureSpec, maxHSpec);
            }
        };
        scrollCap.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sheet.addView(scrollCap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Bottom actions (preserving all legacy '...' menu actions)
        View botDiv = new View(ctx);
        botDiv.setBackgroundColor(theme.divider);
        sheet.addView(botDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout footer = new LinearLayout(ctx);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setBackgroundColor(theme.bgCard);
        footer.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 14));

        Button refreshSessionBtn = makeFooterActionButton("刷新当前会话", true, v -> {
            if (listener != null) listener.onRefreshSessionAndMembers();
        });
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(0, UiTheme.dp(ctx, 40), 1f);
        rsLp.rightMargin = UiTheme.dp(ctx, 10);
        footer.addView(refreshSessionBtn, rsLp);

        Button clearCacheBtn = makeFooterActionButton("清理图片与附件缓存", false, v -> {
            dismiss();
            if (listener != null) listener.onClearCache();
        });
        footer.addView(clearCacheBtn, new LinearLayout.LayoutParams(0, UiTheme.dp(ctx, 40), 1f));

        sheet.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    public String getRoomToken() {
        return roomToken;
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void show() {
        dialog.show();
    }

    public void dismiss() {
        if (dialog.isShowing()) {
            try {
                dialog.dismiss();
            } catch (Exception ignored) {}
        }
    }

    public void setRoomName(String name) {
        if (name != null && !name.trim().isEmpty()) {
            subtitleView.setText(name.trim());
        }
    }

    public void setLoading(boolean loading) {
        refreshBtn.setEnabled(!loading);
        refreshBtn.setAlpha(loading ? 0.5f : 1.0f);
        if (loading && !hasLoadedOnce) {
            stateBox.setVisibility(View.VISIBLE);
            loadingBar.setVisibility(View.VISIBLE);
            retryBtn.setVisibility(View.GONE);
            stateTextView.setText("正在加载成员列表...");
            sectionsContainer.setVisibility(View.GONE);
        }
    }

    public void showError(String message) {
        refreshBtn.setEnabled(true);
        refreshBtn.setAlpha(1.0f);
        String msg = (message != null && !message.trim().isEmpty())
                ? message.trim()
                : "成员信息加载失败，请点击重试";
        if (!hasLoadedOnce) {
            stateBox.setVisibility(View.VISIBLE);
            loadingBar.setVisibility(View.GONE);
            retryBtn.setVisibility(View.VISIBLE);
            stateTextView.setText(msg);
            sectionsContainer.setVisibility(View.GONE);
        }
    }

    public void updateData(Models.RoomMembersResult data) {
        if (data == null) return;
        hasLoadedOnce = true;
        refreshBtn.setEnabled(true);
        refreshBtn.setAlpha(1.0f);

        totalValueView.setText(String.valueOf(data.totalCount));
        onlineValueView.setText(String.valueOf(data.onlineCount));
        offlineValueView.setText(String.valueOf(data.offlineCount));

        stateBox.setVisibility(View.GONE);
        sectionsContainer.setVisibility(View.VISIBLE);
        sectionsContainer.removeAllViews();

        RoomMembersHelper.GroupedMembers grouped = RoomMembersHelper.groupAndSortMembers(data.members);
        List<Models.RoomMember> onlineList = grouped.getOnlineMembers();
        List<Models.RoomMember> offlineList = grouped.getOfflineMembers();

        addMemberSection("在线成员 (" + onlineList.size() + ")", null, onlineList, true, "暂无真人成员在线");
        addMemberSection("离线成员 (" + offlineList.size() + ")", null, offlineList, false, "暂无离线成员");
        if (data.assistant != null) {
            addAssistantSection(data.assistant);
        }
    }

    private void addMemberSection(
            String heading,
            String note,
            List<Models.RoomMember> members,
            boolean onlineGroup,
            String emptyHint
    ) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 12)));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = UiTheme.dp(ctx, 12);

        addSectionHeader(card, heading, note);

        if (members == null || members.isEmpty()) {
            TextView emptyTv = new TextView(ctx);
            emptyTv.setText(emptyHint);
            emptyTv.setTextSize(12.5f);
            emptyTv.setTextColor(theme.textMuted);
            emptyTv.setGravity(Gravity.CENTER);
            emptyTv.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 14));
            card.addView(emptyTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            for (int i = 0; i < members.size(); i++) {
                if (i > 0) {
                    View div = new View(ctx);
                    div.setBackgroundColor(theme.divider);
                    LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 1);
                    dLp.leftMargin = UiTheme.dp(ctx, 62);
                    card.addView(div, dLp);
                }
                card.addView(buildMemberRow(members.get(i), onlineGroup, false));
            }
        }

        sectionsContainer.addView(card, cardLp);
    }

    private void addAssistantSection(Models.RoomMember assistant) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 12)));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = UiTheme.dp(ctx, 12);

        addSectionHeader(card, "常驻助手", "不计入真人人数");
        card.addView(buildMemberRow(assistant, assistant.online, true));
        sectionsContainer.addView(card, cardLp);
    }

    private void addSectionHeader(LinearLayout card, String heading, String note) {
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(theme.bgSection);
        head.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 8));

        TextView headTv = new TextView(ctx);
        headTv.setText(heading);
        headTv.setTextSize(12.5f);
        headTv.setTypeface(Typeface.DEFAULT_BOLD);
        headTv.setTextColor(theme.textSecondary);
        head.addView(headTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (note != null && !note.isEmpty()) {
            TextView noteTv = new TextView(ctx);
            noteTv.setText(note);
            noteTv.setTextSize(11f);
            noteTv.setTextColor(theme.textMuted);
            head.addView(noteTv);
        }
        card.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View div = new View(ctx);
        div.setBackgroundColor(theme.divider);
        card.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
    }

    private View buildMemberRow(Models.RoomMember member, boolean isOnline, boolean isAssistant) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 10));

        ChatAvatarHelper.AvatarSpec avatarSpec = ChatAvatarHelper.resolve(
                member.name,
                isAssistant ? "ai" : member.role,
                member.isSelf
        );

        FrameLayout avatarWrap = new FrameLayout(ctx);
        int avSz = UiTheme.dp(ctx, 38);
        TextView avatarTv = new TextView(ctx);
        avatarTv.setText(avatarSpec.getLabel());
        avatarTv.setTextSize(13f);
        avatarTv.setTypeface(Typeface.DEFAULT_BOLD);
        avatarTv.setTextColor(Color.WHITE);
        avatarTv.setGravity(Gravity.CENTER);
        avatarTv.setBackground(UiTheme.rounded(avatarSpec.getColorArgb(), UiTheme.dp(ctx, 8)));
        if (!isOnline && !isAssistant) {
            avatarTv.setAlpha(0.62f);
        }
        avatarWrap.addView(avatarTv, new FrameLayout.LayoutParams(avSz, avSz));

        View dot = new View(ctx);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(isOnline ? theme.accentGreen : Color.parseColor("#9CA3AF"));
        dotBg.setStroke(UiTheme.dp(ctx, 2), theme.bgCard);
        dot.setBackground(dotBg);
        int dotSz = UiTheme.dp(ctx, 11);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dotSz, dotSz);
        dotLp.gravity = Gravity.BOTTOM | Gravity.END;
        avatarWrap.addView(dot, dotLp);

        LinearLayout.LayoutParams avWrapLp = new LinearLayout.LayoutParams(avSz, avSz);
        avWrapLp.rightMargin = UiTheme.dp(ctx, 11);
        row.addView(avatarWrap, avWrapLp);

        LinearLayout infoCol = new LinearLayout(ctx);
        infoCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nameRow = new LinearLayout(ctx);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);

        int maxNamePx = Math.max(
                UiTheme.dp(ctx, 130),
                ctx.getResources().getDisplayMetrics().widthPixels - UiTheme.dp(ctx, 195)
        );
        TextView nameTv = new TextView(ctx);
        nameTv.setText(member.name != null && !member.name.isEmpty() ? member.name : "成员");
        nameTv.setTextSize(14.5f);
        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
        nameTv.setTextColor(isOnline || isAssistant ? theme.textPrimary : theme.textSecondary);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setMaxWidth(maxNamePx);
        nameRow.addView(nameTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (isAssistant) {
            nameRow.addView(makeBadge("常驻服务", theme.assistantBadgeBg, theme.assistantBadgeText), makeBadgeLp());
        } else {
            if (RoomMembersHelper.isOfficialRole(member.role)) {
                nameRow.addView(makeBadge("官方", theme.officialBadgeBg, theme.officialBadgeText), makeBadgeLp());
            }
            if (member.isSelf) {
                nameRow.addView(makeBadge("我", theme.bgSection, theme.textSecondary), makeBadgeLp());
            }
        }
        infoCol.addView(nameRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView subTv = new TextView(ctx);
        if (isAssistant) {
            subTv.setText("随时响应项目需求与消息协作");
            subTv.setTextColor(theme.textMuted);
        } else if (isOnline) {
            subTv.setText("在线");
            subTv.setTextColor(theme.accentGreen);
        } else {
            String rel = RoomMembersHelper.formatLastSeen(member.lastSeenAt, System.currentTimeMillis());
            subTv.setText(rel.isEmpty() ? "离线" : (rel + "活跃"));
            subTv.setTextColor(theme.textMuted);
        }
        subTv.setTextSize(12f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);

        List<String> clientLabels = isAssistant
                ? Collections.emptyList()
                : RoomMembersHelper.resolveMemberClientTypeLabels(member, isAdmin);
        if (clientLabels.isEmpty()) {
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = UiTheme.dp(ctx, 2);
            infoCol.addView(subTv, subLp);
        } else {
            FlowRowLayout subFlow = new FlowRowLayout(ctx, UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 4));
            subFlow.addView(subTv, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            for (String label : clientLabels) {
                subFlow.addView(makeClientPill(label, isOnline), new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            LinearLayout.LayoutParams flowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flowLp.topMargin = UiTheme.dp(ctx, 3);
            infoCol.addView(subFlow, flowLp);
        }

        row.addView(infoCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private TextView makeClientPill(String label, boolean isOnline) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(10.5f);
        tv.setSingleLine(true);
        if (isOnline) {
            int bg = Color.argb(32, Color.red(theme.accentGreen), Color.green(theme.accentGreen), Color.blue(theme.accentGreen));
            int border = Color.argb(72, Color.red(theme.accentGreen), Color.green(theme.accentGreen), Color.blue(theme.accentGreen));
            tv.setTextColor(theme.accentGreen);
            tv.setBackground(UiTheme.roundedBordered(bg, border, 1, UiTheme.dp(ctx, 10)));
        } else {
            tv.setTextColor(theme.textMuted);
            tv.setBackground(UiTheme.roundedBordered(theme.bgSection, theme.divider, 1, UiTheme.dp(ctx, 10)));
        }
        tv.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 1));
        return tv;
    }

    private static final class FlowRowLayout extends ViewGroup {
        private final int hGap;
        private final int vGap;

        FlowRowLayout(Context context, int hGap, int vGap) {
            super(context);
            this.hGap = hGap;
            this.vGap = vGap;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int maxWidth = widthMode == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE
                    : Math.max(0, MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight());

            int x = 0;
            int y = 0;
            int rowHeight = 0;
            int measuredWidth = 0;
            int count = getChildCount();

            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int childWSpec = widthMode == MeasureSpec.UNSPECIFIED
                        ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                        : MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST);
                child.measure(childWSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + hGap + cw > maxWidth) {
                    y += rowHeight + vGap;
                    x = cw;
                    rowHeight = ch;
                } else {
                    if (x > 0) x += hGap;
                    x += cw;
                    rowHeight = Math.max(rowHeight, ch);
                }
                measuredWidth = Math.max(measuredWidth, x);
            }

            int totalHeight = y + rowHeight + getPaddingTop() + getPaddingBottom();
            int finalWidth = widthMode == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(widthMeasureSpec)
                    : Math.min(measuredWidth + getPaddingLeft() + getPaddingRight(),
                            widthMode == MeasureSpec.AT_MOST ? MeasureSpec.getSize(widthMeasureSpec) : Integer.MAX_VALUE);
            setMeasuredDimension(finalWidth, resolveSize(totalHeight, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxWidth = Math.max(0, (r - l) - getPaddingLeft() - getPaddingRight());
            int startX = getPaddingLeft();
            int x = 0;
            int y = getPaddingTop();
            int rowStart = 0;
            int rowHeight = 0;
            int count = getChildCount();

            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + hGap + cw > maxWidth) {
                    layoutRow(rowStart, i, startX, y, rowHeight);
                    y += rowHeight + vGap;
                    x = cw;
                    rowHeight = ch;
                    rowStart = i;
                } else {
                    if (x > 0) x += hGap;
                    x += cw;
                    rowHeight = Math.max(rowHeight, ch);
                }
            }
            if (rowStart < count) {
                layoutRow(rowStart, count, startX, y, rowHeight);
            }
        }

        private void layoutRow(int from, int to, int startX, int rowTop, int rowHeight) {
            int curX = startX;
            for (int i = from; i < to; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int childTop = rowTop + Math.max(0, (rowHeight - ch) / 2);
                child.layout(curX, childTop, curX + cw, childTop + ch);
                curX += cw + hGap;
            }
        }
    }

    private TextView makeBadge(String text, int bgColor, int textColor) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(textColor);
        tv.setBackground(UiTheme.rounded(bgColor, UiTheme.dp(ctx, 4)));
        tv.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 1));
        return tv;
    }

    private LinearLayout.LayoutParams makeBadgeLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = UiTheme.dp(ctx, 6);
        return lp;
    }

    private TextView createStatColumn(LinearLayout parent, String label, int valueColor) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);

        TextView valTv = new TextView(ctx);
        valTv.setText("—");
        valTv.setTextSize(21f);
        valTv.setTypeface(Typeface.DEFAULT_BOLD);
        valTv.setTextColor(valueColor);
        valTv.setGravity(Gravity.CENTER);
        col.addView(valTv);

        TextView labTv = new TextView(ctx);
        labTv.setText(label);
        labTv.setTextSize(12f);
        labTv.setTextColor(theme.textMuted);
        labTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lLp.topMargin = UiTheme.dp(ctx, 3);
        col.addView(labTv, lLp);

        parent.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return valTv;
    }

    private void addVerticalStatDivider(LinearLayout parent) {
        View div = new View(ctx);
        div.setBackgroundColor(theme.divider);
        parent.addView(div, new LinearLayout.LayoutParams(1, UiTheme.dp(ctx, 28)));
    }

    private Button makeSmallHeaderButton(String text, View.OnClickListener listener) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextSize(12f);
        b.setAllCaps(false);
        b.setTextColor(theme.textPrimary);
        b.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 8)));
        b.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 2));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setOnClickListener(listener);
        return b;
    }

    private Button makeFooterActionButton(String text, boolean primary, View.OnClickListener listener) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextSize(13f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.WHITE : theme.textPrimary);
        b.setBackground(primary
                ? UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 9))
                : UiTheme.roundedBordered(theme.bgSection, theme.divider, 1, UiTheme.dp(ctx, 9)));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setOnClickListener(listener);
        return b;
    }
}
