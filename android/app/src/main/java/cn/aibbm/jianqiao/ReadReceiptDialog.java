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
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Admin-only bottom sheet dialog showing per-message customer read / unread lists
 * with real-time updates when SSE read_receipt events arrive.
 */
public final class ReadReceiptDialog {
    public interface Listener {
        void onDismissed();
    }

    private final Context ctx;
    private final UiTheme theme;
    private final Dialog dialog;
    private final String roomToken;
    private final Models.ChatMessage message;
    private final LinearLayout sectionsContainer;

    public ReadReceiptDialog(
            Context ctx,
            UiTheme theme,
            String roomToken,
            Models.ChatMessage message,
            Listener listener
    ) {
        this.ctx = ctx;
        this.theme = theme;
        this.roomToken = roomToken != null ? roomToken : "";
        this.message = message;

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
        titleTv.setText("消息已读详情");
        titleTv.setTextSize(17);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(theme.textPrimary);
        titleCol.addView(titleTv);

        TextView previewTv = new TextView(ctx);
        previewTv.setText(buildMessagePreview(message));
        previewTv.setTextSize(12);
        previewTv.setTextColor(theme.textSecondary);
        previewTv.setSingleLine(true);
        previewTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(previewTv);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button closeBtn = new Button(ctx);
        closeBtn.setText("关闭");
        closeBtn.setTextSize(13);
        closeBtn.setAllCaps(false);
        closeBtn.setTextColor(theme.textPrimary);
        closeBtn.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 8)));
        closeBtn.setPadding(UiTheme.dp(ctx, 12), 0, UiTheme.dp(ctx, 12), 0);
        closeBtn.setMinWidth(0);
        closeBtn.setMinimumWidth(0);
        closeBtn.setMinHeight(0);
        closeBtn.setMinimumHeight(0);
        closeBtn.setOnClickListener(v -> dismiss());
        header.addView(closeBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 32)));
        sheet.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View topDiv = new View(ctx);
        topDiv.setBackgroundColor(theme.divider);
        sheet.addView(topDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Scrollable sections body
        ScrollView scroll = new ScrollView(ctx);
        int maxScrollH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.56f);

        sectionsContainer = new LinearLayout(ctx);
        sectionsContainer.setOrientation(LinearLayout.VERTICAL);
        int pad = UiTheme.dp(ctx, 14);
        sectionsContainer.setPadding(pad, UiTheme.dp(ctx, 4), pad, UiTheme.dp(ctx, 16));
        scroll.addView(sectionsContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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

    public Models.ChatMessage getMessage() {
        return message;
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

    public void updateMembers(List<Models.RoomMember> members) {
        updateMembers(members, null);
    }

    public void updateMembers(List<Models.RoomMember> members, Models.RoomMember assistant) {
        ReadReceiptHelper.MessageReadSummary summary =
                ReadReceiptHelper.computeMessageReadSummary(message, members, assistant);
        sectionsContainer.removeAllViews();

        if (summary.getMode() == ReadReceiptHelper.SummaryMode.ASSISTANT && summary.getAssistantStatus() != null) {
            addAssistantSection("项目助手阅读状态", summary.getAssistantStatus());
            return;
        }

        addSection(
                "已读 (" + summary.getReadCount() + ")",
                theme.accentGreen,
                summary.getReadMembers(),
                true,
                "暂无客户阅读此消息"
        );
        addSection(
                "未读 (" + summary.getUnreadCount() + ")",
                theme.textSecondary,
                summary.getUnreadMembers(),
                false,
                "所有客户均已阅读"
        );
        if (summary.getAssistantStatus() != null) {
            addAssistantSection("项目助手", summary.getAssistantStatus());
        }
    }

    private void addAssistantSection(String heading, ReadReceiptHelper.AssistantReadStatus st) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 12)));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = UiTheme.dp(ctx, 12);

        TextView headerTv = new TextView(ctx);
        headerTv.setText(heading);
        headerTv.setTextSize(13);
        headerTv.setTypeface(Typeface.DEFAULT_BOLD);
        headerTv.setTextColor(st.isRead() ? theme.accentGreen : theme.textSecondary);
        headerTv.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 8));
        card.addView(headerTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View div = new View(ctx);
        div.setBackgroundColor(theme.divider);
        card.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        card.addView(buildMemberRow(st.getAssistant(), st.isRead()));
        sectionsContainer.addView(card, cardLp);
    }

    private void addSection(
            String heading,
            int titleColor,
            List<Models.RoomMember> list,
            boolean isReadGroup,
            String emptyHint
    ) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 12)));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = UiTheme.dp(ctx, 12);

        TextView headerTv = new TextView(ctx);
        headerTv.setText(heading);
        headerTv.setTextSize(13);
        headerTv.setTypeface(Typeface.DEFAULT_BOLD);
        headerTv.setTextColor(titleColor);
        headerTv.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 8));
        card.addView(headerTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View div = new View(ctx);
        div.setBackgroundColor(theme.divider);
        card.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        if (list == null || list.isEmpty()) {
            TextView emptyTv = new TextView(ctx);
            emptyTv.setText(emptyHint);
            emptyTv.setTextSize(13);
            emptyTv.setTextColor(theme.textMuted);
            emptyTv.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 12));
            card.addView(emptyTv);
        } else {
            for (int i = 0; i < list.size(); i++) {
                Models.RoomMember m = list.get(i);
                if (i > 0) {
                    View rowDiv = new View(ctx);
                    rowDiv.setBackgroundColor(theme.divider);
                    LinearLayout.LayoutParams rdLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
                    rdLp.leftMargin = UiTheme.dp(ctx, 52);
                    card.addView(rowDiv, rdLp);
                }
                card.addView(buildMemberRow(m, isReadGroup));
            }
        }

        sectionsContainer.addView(card, cardLp);
    }

    private View buildMemberRow(Models.RoomMember m, boolean isReadGroup) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 10));

        String displayName = (m.name != null && !m.name.trim().isEmpty()) ? m.name.trim() : "客户";
        ChatAvatarHelper.AvatarSpec av = ChatAvatarHelper.resolve(displayName, m.role, false);
        TextView avatarTv = new TextView(ctx);
        avatarTv.setText(av.getLabel());
        avatarTv.setTextSize(12);
        avatarTv.setTypeface(Typeface.DEFAULT_BOLD);
        avatarTv.setTextColor(Color.WHITE);
        avatarTv.setGravity(Gravity.CENTER);
        avatarTv.setBackground(UiTheme.rounded(av.getColorArgb(), UiTheme.dp(ctx, 7)));
        int sz = UiTheme.dp(ctx, 30);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(sz, sz);
        avLp.rightMargin = UiTheme.dp(ctx, 10);
        row.addView(avatarTv, avLp);

        TextView nameTv = new TextView(ctx);
        nameTv.setText(displayName);
        nameTv.setTextSize(14);
        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
        nameTv.setTextColor(theme.textPrimary);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(nameTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView rightTv = new TextView(ctx);
        if (isReadGroup) {
            String formatted = ReadReceiptHelper.formatReadAt(m.readAt);
            rightTv.setText(formatted.isEmpty() ? "已读" : formatted);
            rightTv.setTextColor(theme.textSecondary);
        } else {
            rightTv.setText("暂未阅读");
            rightTv.setTextColor(theme.textMuted);
        }
        rightTv.setTextSize(12);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.leftMargin = UiTheme.dp(ctx, 8);
        row.addView(rightTv, rLp);

        return row;
    }

    private static String buildMessagePreview(Models.ChatMessage msg) {
        if (msg == null) return "消息内容";
        String text = MarkdownPreviewFormatter.formatPreview(msg.content);
        if (text != null && !text.trim().isEmpty()) {
            String clean = text.trim();
            return clean.length() > 60 ? (clean.substring(0, 60) + "...") : clean;
        }
        if (msg.hasAttachment()) {
            String att = (msg.attachmentName != null && !msg.attachmentName.trim().isEmpty())
                    ? msg.attachmentName.trim()
                    : "附件";
            return "[附件] " + att;
        }
        return "消息内容";
    }
}
