package cn.aibbm.jianqiao;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * WeChat-style bottom sheet for choosing a target Jianqiao room when receiving shared files/text
 * from WeChat or other Android apps. Includes search filter, pinned-first sorting,
 * anti-misclick confirmation dialog, and upload progress feedback.
 */
public final class ShareTargetDialog {
    public interface Listener {
        void onConfirmSend(Models.RoomInfo room);
        void onRequestRefreshRooms();
        void onCancelled();
    }

    private final Context ctx;
    private final UiTheme theme;
    private final IncomingShareHelper.StagedSharePayload payload;
    private final IncomingShareHelper.ShareSummary summary;
    private final Listener listener;
    private final Dialog dialog;

    private final List<Models.RoomInfo> allRooms = new ArrayList<>();
    private final List<String> pinnedOrder = new ArrayList<>();
    private final List<Models.RoomInfo> filteredRooms = new ArrayList<>();

    private final EditText searchEdit;
    private final Button clearSearchBtn;
    private final ListView listView;
    private final LinearLayout emptyBox;
    private final TextView emptyTextView;
    private final Button refreshBtn;
    private final LinearLayout sendingOverlay;
    private final TextView sendingStatusView;
    private final Button cancelHeaderBtn;
    private final RoomPickAdapter adapter;

    private boolean sendingInProgress = false;
    private boolean confirmedSendStarted = false;

    public ShareTargetDialog(
            Context ctx,
            UiTheme theme,
            IncomingShareHelper.StagedSharePayload payload,
            List<Models.RoomInfo> initialRooms,
            List<String> initialPinnedOrder,
            Listener listener
    ) {
        this.ctx = ctx;
        this.theme = theme;
        this.payload = payload;
        this.summary = IncomingShareHelper.formatShareSummary(payload.getFiles(), payload.getSharedText());
        this.listener = listener;

        dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (!confirmedSendStarted && listener != null) {
                listener.onCancelled();
            }
        });

        FrameLayout rootFrame = new FrameLayout(ctx);

        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(theme.bgPrimary);
        float r = UiTheme.dp(ctx, 16);
        sheetBg.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        sheet.setBackground(sheetBg);

        // Top handle pill
        LinearLayout handleWrap = new LinearLayout(ctx);
        handleWrap.setGravity(Gravity.CENTER);
        handleWrap.setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 2));
        View pill = new View(ctx);
        pill.setBackground(UiTheme.rounded(theme.divider, UiTheme.dp(ctx, 3)));
        handleWrap.addView(pill, new LinearLayout.LayoutParams(UiTheme.dp(ctx, 36), UiTheme.dp(ctx, 4)));
        sheet.addView(handleWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Header
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10));

        TextView titleTv = new TextView(ctx);
        titleTv.setText("发送到舰桥聊天室");
        titleTv.setTextSize(17);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(theme.textPrimary);
        header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        cancelHeaderBtn = new Button(ctx);
        cancelHeaderBtn.setText("取消");
        cancelHeaderBtn.setTextSize(13);
        cancelHeaderBtn.setAllCaps(false);
        cancelHeaderBtn.setTextColor(theme.textSecondary);
        cancelHeaderBtn.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 8)));
        cancelHeaderBtn.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 2));
        cancelHeaderBtn.setMinWidth(0);
        cancelHeaderBtn.setMinimumWidth(0);
        cancelHeaderBtn.setMinHeight(0);
        cancelHeaderBtn.setMinimumHeight(0);
        cancelHeaderBtn.setOnClickListener(v -> {
            if (!sendingInProgress) dismiss();
        });
        header.addView(cancelHeaderBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 32)));
        sheet.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View topDiv = new View(ctx);
        topDiv.setBackgroundColor(theme.divider);
        sheet.addView(topDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Payload preview card
        LinearLayout previewCard = new LinearLayout(ctx);
        previewCard.setOrientation(LinearLayout.HORIZONTAL);
        previewCard.setGravity(Gravity.CENTER_VERTICAL);
        previewCard.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 12)));
        previewCard.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10));
        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pcLp.leftMargin = UiTheme.dp(ctx, 14);
        pcLp.rightMargin = UiTheme.dp(ctx, 14);
        pcLp.topMargin = UiTheme.dp(ctx, 10);

        TextView badge = new TextView(ctx);
        badge.setText(resolvePreviewBadgeText(payload));
        badge.setTextSize(11);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 8)));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(UiTheme.dp(ctx, 42), UiTheme.dp(ctx, 42));
        bLp.rightMargin = UiTheme.dp(ctx, 10);
        previewCard.addView(badge, bLp);

        LinearLayout previewTextCol = new LinearLayout(ctx);
        previewTextCol.setOrientation(LinearLayout.VERTICAL);

        TextView pTitle = new TextView(ctx);
        pTitle.setText(summary.getTitle());
        pTitle.setTextSize(14.5f);
        pTitle.setTypeface(Typeface.DEFAULT_BOLD);
        pTitle.setTextColor(theme.textPrimary);
        pTitle.setSingleLine(true);
        pTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        previewTextCol.addView(pTitle);

        TextView pSub = new TextView(ctx);
        String subText = summary.getSubtitle();
        if (payload.getTruncatedByLimit()) {
            subText = subText + "（单次最多发送 " + IncomingShareHelper.MAX_SHARE_FILES + " 个）";
        }
        pSub.setText(subText);
        pSub.setTextSize(12f);
        pSub.setTextColor(theme.textSecondary);
        pSub.setSingleLine(true);
        pSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.topMargin = UiTheme.dp(ctx, 2);
        previewTextCol.addView(pSub, psLp);

        previewCard.addView(previewTextCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(previewCard, pcLp);

        // Search input row
        LinearLayout searchRow = new LinearLayout(ctx);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, 1, UiTheme.dp(ctx, 10)));
        searchRow.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 4));
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 40));
        srLp.leftMargin = UiTheme.dp(ctx, 14);
        srLp.rightMargin = UiTheme.dp(ctx, 14);
        srLp.topMargin = UiTheme.dp(ctx, 10);
        srLp.bottomMargin = UiTheme.dp(ctx, 8);

        searchEdit = new EditText(ctx);
        searchEdit.setHint("搜索聊天室名称或客户...");
        searchEdit.setTextSize(14f);
        searchEdit.setTextColor(theme.textPrimary);
        searchEdit.setHintTextColor(theme.textMuted);
        searchEdit.setBackground(null);
        searchEdit.setSingleLine(true);
        searchEdit.setPadding(0, 0, UiTheme.dp(ctx, 6), 0);
        searchRow.addView(searchEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        clearSearchBtn = new Button(ctx);
        clearSearchBtn.setText("清除");
        clearSearchBtn.setTextSize(11.5f);
        clearSearchBtn.setAllCaps(false);
        clearSearchBtn.setTextColor(theme.textSecondary);
        clearSearchBtn.setBackground(UiTheme.rounded(theme.bgSection, UiTheme.dp(ctx, 6)));
        clearSearchBtn.setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 2));
        clearSearchBtn.setMinWidth(0);
        clearSearchBtn.setMinimumWidth(0);
        clearSearchBtn.setMinHeight(0);
        clearSearchBtn.setMinimumHeight(0);
        clearSearchBtn.setVisibility(View.GONE);
        clearSearchBtn.setOnClickListener(v -> searchEdit.setText(""));
        searchRow.addView(clearSearchBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 26)));
        sheet.addView(searchRow, srLp);

        // Room list area (height capped for smooth scrolling)
        int listMaxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.48f);
        FrameLayout listWrap = new FrameLayout(ctx);
        listWrap.setBackgroundColor(theme.bgCard);

        listView = new ListView(ctx);
        listView.setDivider(new ColorDrawable(theme.divider));
        listView.setDividerHeight(1);
        listView.setCacheColorHint(Color.TRANSPARENT);
        adapter = new RoomPickAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (sendingInProgress || position < 0 || position >= filteredRooms.size()) return;
            showConfirmSendDialog(filteredRooms.get(position));
        });
        listWrap.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, listMaxH));

        emptyBox = new LinearLayout(ctx);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setPadding(UiTheme.dp(ctx, 20), UiTheme.dp(ctx, 24), UiTheme.dp(ctx, 20), UiTheme.dp(ctx, 24));
        emptyBox.setVisibility(View.GONE);

        emptyTextView = new TextView(ctx);
        emptyTextView.setText("暂无可选聊天室");
        emptyTextView.setTextSize(13.5f);
        emptyTextView.setTextColor(theme.textMuted);
        emptyTextView.setGravity(Gravity.CENTER);
        emptyBox.addView(emptyTextView);

        refreshBtn = new Button(ctx);
        refreshBtn.setText("刷新会话列表");
        refreshBtn.setTextSize(13f);
        refreshBtn.setAllCaps(false);
        refreshBtn.setTextColor(Color.WHITE);
        refreshBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 8)));
        refreshBtn.setPadding(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 6));
        refreshBtn.setMinHeight(0);
        refreshBtn.setMinimumHeight(0);
        refreshBtn.setOnClickListener(v -> {
            if (listener != null) listener.onRequestRefreshRooms();
        });
        LinearLayout.LayoutParams rfLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 34));
        rfLp.topMargin = UiTheme.dp(ctx, 12);
        emptyBox.addView(refreshBtn, rfLp);
        listWrap.addView(emptyBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, listMaxH));

        sheet.addView(listWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        rootFrame.addView(sheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Sending progress overlay
        sendingOverlay = new LinearLayout(ctx);
        sendingOverlay.setOrientation(LinearLayout.VERTICAL);
        sendingOverlay.setGravity(Gravity.CENTER);
        sendingOverlay.setBackgroundColor(Color.parseColor("#B3000000"));
        sendingOverlay.setClickable(true);
        sendingOverlay.setVisibility(View.GONE);

        ProgressBar pb = new ProgressBar(ctx);
        sendingOverlay.addView(pb, new LinearLayout.LayoutParams(UiTheme.dp(ctx, 34), UiTheme.dp(ctx, 34)));

        sendingStatusView = new TextView(ctx);
        sendingStatusView.setText("正在发送...");
        sendingStatusView.setTextSize(14f);
        sendingStatusView.setTypeface(Typeface.DEFAULT_BOLD);
        sendingStatusView.setTextColor(Color.WHITE);
        sendingStatusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssLp.topMargin = UiTheme.dp(ctx, 10);
        sendingOverlay.addView(sendingStatusView, ssLp);

        rootFrame.addView(sendingOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                String q = s != null ? s.toString() : "";
                clearSearchBtn.setVisibility(q.trim().isEmpty() ? View.GONE : View.VISIBLE);
                applyFilter(q);
            }
        });

        updateRooms(initialRooms, initialPinnedOrder);

        dialog.setContentView(rootFrame);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private String resolvePreviewBadgeText(IncomingShareHelper.StagedSharePayload p) {
        if (p.getFiles().isEmpty()) return "文本";
        if (p.getFiles().size() > 1) return p.getFiles().size() + "个";
        String ext = DocFormat.extractExtension(p.getFiles().get(0).getDisplayName()).toUpperCase(Locale.ROOT);
        if (ext.isEmpty()) return "文件";
        return ext.length() > 4 ? ext.substring(0, 4) : ext;
    }

    public void show() {
        dialog.show();
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void dismiss() {
        if (dialog.isShowing()) {
            try {
                dialog.dismiss();
            } catch (Exception ignored) {}
        }
    }

    public void dismissCompleted() {
        confirmedSendStarted = true;
        sendingInProgress = false;
        dismiss();
    }

    public void updateRooms(List<Models.RoomInfo> rooms, List<String> pins) {
        allRooms.clear();
        if (rooms != null) {
            allRooms.addAll(rooms);
        }
        pinnedOrder.clear();
        if (pins != null) {
            pinnedOrder.addAll(pins);
        }
        String query = searchEdit.getText() != null ? searchEdit.getText().toString() : "";
        applyFilter(query);
    }

    public void setSendingState(boolean sending, String statusText) {
        sendingInProgress = sending;
        if (sending) {
            confirmedSendStarted = true;
        }
        dialog.setCancelable(!sending);
        dialog.setCanceledOnTouchOutside(!sending);
        cancelHeaderBtn.setEnabled(!sending);
        cancelHeaderBtn.setAlpha(sending ? 0.45f : 1.0f);
        sendingOverlay.setVisibility(sending ? View.VISIBLE : View.GONE);
        if (statusText != null && !statusText.trim().isEmpty()) {
            sendingStatusView.setText(statusText.trim());
        }
    }

    private void applyFilter(String rawQuery) {
        filteredRooms.clear();
        filteredRooms.addAll(IncomingShareHelper.filterTargetRooms(allRooms, pinnedOrder, rawQuery));
        adapter.notifyDataSetChanged();
        if (filteredRooms.isEmpty()) {
            listView.setVisibility(View.GONE);
            emptyBox.setVisibility(View.VISIBLE);
            boolean hasQuery = rawQuery != null && !rawQuery.trim().isEmpty();
            emptyTextView.setText(hasQuery ? "未找到匹配的聊天室" : "当前暂无可用聊天室，可点击刷新重试");
            refreshBtn.setVisibility(hasQuery ? View.GONE : View.VISIBLE);
        } else {
            emptyBox.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
        }
    }

    private void showConfirmSendDialog(Models.RoomInfo room) {
        if (room == null) return;
        String msg = IncomingShareHelper.buildConfirmMessage(summary, room.displayName());
        AlertDialog confirm = new AlertDialog.Builder(ctx)
                .setTitle("确认发送")
                .setMessage(msg)
                .setNegativeButton("取消", null)
                .setPositiveButton("确认发送", (d, which) -> {
                    setSendingState(true, "正在发送...");
                    if (listener != null) {
                        listener.onConfirmSend(room);
                    }
                })
                .create();
        confirm.show();
        Button posBtn = confirm.getButton(AlertDialog.BUTTON_POSITIVE);
        if (posBtn != null) {
            posBtn.setTextColor(theme.accentGreen);
            posBtn.setTypeface(Typeface.DEFAULT_BOLD);
        }
        Button negBtn = confirm.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (negBtn != null) {
            negBtn.setTextColor(theme.textSecondary);
        }
    }

    private final class RoomPickAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return filteredRooms.size();
        }

        @Override
        public Object getItem(int position) {
            return filteredRooms.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Models.RoomInfo room = filteredRooms.get(position);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            boolean pinned = RoomListSortHelper.isPinned(pinnedOrder, room.token);
            row.setBackgroundColor(pinned ? theme.bgPinnedRow : theme.bgCard);
            row.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 11), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 11));

            int avColor = UiTheme.AVATAR_PALETTE[Models.avatarColorIndex(room.token, UiTheme.AVATAR_PALETTE.length)];
            TextView avatar = new TextView(ctx);
            avatar.setText(Models.avatarText(room.displayName()));
            avatar.setTextSize(14f);
            avatar.setTypeface(Typeface.DEFAULT_BOLD);
            avatar.setTextColor(Color.WHITE);
            avatar.setGravity(Gravity.CENTER);
            avatar.setBackground(UiTheme.rounded(avColor, UiTheme.dp(ctx, 8)));
            LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(UiTheme.dp(ctx, 40), UiTheme.dp(ctx, 40));
            avLp.rightMargin = UiTheme.dp(ctx, 12);
            row.addView(avatar, avLp);

            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);

            LinearLayout nameRow = new LinearLayout(ctx);
            nameRow.setOrientation(LinearLayout.HORIZONTAL);
            nameRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView nameTv = new TextView(ctx);
            nameTv.setText(room.displayName());
            nameTv.setTextSize(15f);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);
            nameTv.setTextColor(theme.textPrimary);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            nameRow.addView(nameTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (pinned) {
                TextView pinTag = new TextView(ctx);
                pinTag.setText("置顶");
                pinTag.setTextSize(10.5f);
                pinTag.setTextColor(theme.accentGreen);
                pinTag.setBackground(UiTheme.rounded(theme.assistantBadgeBg, UiTheme.dp(ctx, 4)));
                pinTag.setPadding(UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1));
                LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ptLp.leftMargin = UiTheme.dp(ctx, 6);
                nameRow.addView(pinTag, ptLp);
            }
            col.addView(nameRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView prevTv = new TextView(ctx);
            prevTv.setText(room.displayPreview());
            prevTv.setTextSize(12.5f);
            prevTv.setTextColor(theme.textMuted);
            prevTv.setSingleLine(true);
            prevTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pvLp.topMargin = UiTheme.dp(ctx, 3);
            col.addView(prevTv, pvLp);

            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            return row;
        }
    }
}
