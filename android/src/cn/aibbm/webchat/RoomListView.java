package cn.aibbm.webchat;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class RoomListView extends LinearLayout {
    public interface Callback {
        void onRoomClick(Models.RoomInfo room);
        void onRoomLongClick(Models.RoomInfo room);
        void onScanQrClick();
        void onRefreshClick();
        void onUpdateCheckClick();
        void onLogoutClick();
    }

    private static final int TYPE_SECTION = 0;
    private static final int TYPE_ROOM = 1;

    private static final class RowItem {
        final int type;
        final String sectionTitle;
        final int sectionUnread;
        final Models.RoomInfo room;

        RowItem(String title, int unread) {
            this.type = TYPE_SECTION;
            this.sectionTitle = title;
            this.sectionUnread = unread;
            this.room = null;
        }

        RowItem(Models.RoomInfo room) {
            this.type = TYPE_ROOM;
            this.sectionTitle = "";
            this.sectionUnread = 0;
            this.room = room;
        }
    }

    private final UiTheme theme;
    private final Callback callback;
    private final TextView identityView;
    private final TextView emptyView;
    private final ListView listView;
    private final RoomAdapter adapter;
    private final List<RowItem> rows = new ArrayList<>();

    public RoomListView(Context ctx, UiTheme theme, Callback callback) {
        super(ctx);
        this.theme = theme;
        this.callback = callback;

        setOrientation(LinearLayout.VERTICAL);
        setBackgroundColor(theme.bgPrimary);

        // Top header bar
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(theme.bgHeader);
        int hPad = UiTheme.dp(ctx, 14);
        int vPad = UiTheme.dp(ctx, 10);
        header.setPadding(hPad, vPad, hPad, vPad);
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LayoutParams titleLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(titleCol, titleLp);

        TextView appTitle = new TextView(ctx);
        appTitle.setText("舰桥");
        appTitle.setTextSize(19);
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setTextColor(theme.textPrimary);
        titleCol.addView(appTitle);

        identityView = new TextView(ctx);
        identityView.setTextSize(12);
        identityView.setTextColor(theme.textSecondary);
        titleCol.addView(identityView);

        Button scanBtn = makeHeaderButton(ctx, "扫一扫", v -> callback.onScanQrClick());
        scanBtn.setTextColor(Color.WHITE);
        scanBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 8)));
        header.addView(scanBtn);
        header.addView(makeHeaderButton(ctx, "刷新", v -> callback.onRefreshClick()));
        header.addView(makeHeaderButton(ctx, "更新", v -> callback.onUpdateCheckClick()));
        header.addView(makeHeaderButton(ctx, "退出", v -> callback.onLogoutClick()));

        View div = new View(ctx);
        div.setBackgroundColor(theme.divider);
        addView(div, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 1)));

        FrameLayout content = new FrameLayout(ctx);
        addView(content, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        listView = new ListView(ctx);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setBackgroundColor(theme.bgPrimary);
        adapter = new RoomAdapter(this);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            RowItem item = rows.get(position);
            if (item.type == TYPE_ROOM && item.room != null) {
                callback.onRoomClick(item.room);
            }
        });
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            RowItem item = rows.get(position);
            if (item.type == TYPE_ROOM && item.room != null) {
                callback.onRoomLongClick(item.room);
                return true;
            }
            return false;
        });
        content.addView(listView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = new TextView(ctx);
        emptyView.setText("暂无会话\n点击右上角「刷新」重试");
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setTextSize(14);
        emptyView.setTextColor(theme.textSecondary);
        emptyView.setVisibility(View.GONE);
        content.addView(emptyView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private Button makeHeaderButton(Context ctx, String text, OnClickListener listener) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setTextColor(theme.textPrimary);
        b.setBackground(UiTheme.rounded(theme.bgInput, UiTheme.dp(ctx, 8)));
        int hp = UiTheme.dp(ctx, 10);
        int vp = UiTheme.dp(ctx, 4);
        b.setPadding(hp, vp, hp, vp);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 32));
        lp.leftMargin = UiTheme.dp(ctx, 6);
        b.setLayoutParams(lp);
        b.setOnClickListener(listener);
        return b;
    }

    public void setIdentity(String text) {
        identityView.setText(text != null ? text : "");
    }

    public void updateRooms(List<Models.RoomInfo> allRooms, Set<String> localPinned) {
        Models.PartitionedRooms part = Models.partitionRooms(allRooms, localPinned);
        rows.clear();

        if (!part.frequent.isEmpty()) {
            int freqUnread = 0;
            for (Models.RoomInfo r : part.frequent) freqUnread += Math.max(0, r.unreadCount);
            rows.add(new RowItem("常用会话 (" + part.frequent.size() + ")", freqUnread));
            for (Models.RoomInfo r : part.frequent) {
                rows.add(new RowItem(r));
            }
        }

        if (!part.infrequent.isEmpty()) {
            int infreqUnread = 0;
            for (Models.RoomInfo r : part.infrequent) infreqUnread += Math.max(0, r.unreadCount);
            rows.add(new RowItem("不常用会话 (" + part.infrequent.size() + ")", infreqUnread));
            for (Models.RoomInfo r : part.infrequent) {
                rows.add(new RowItem(r));
            }
        }

        emptyView.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    private static final class RoomAdapter extends BaseAdapter {
        private final RoomListView owner;

        RoomAdapter(RoomListView owner) {
            this.owner = owner;
        }

        @Override
        public int getCount() {
            return owner.rows.size();
        }

        @Override
        public Object getItem(int position) {
            return owner.rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return owner.rows.get(position).type;
        }

        @Override
        public boolean isEnabled(int position) {
            return owner.rows.get(position).type == TYPE_ROOM;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Context ctx = parent.getContext();
            UiTheme theme = owner.theme;
            RowItem item = owner.rows.get(position);
            if (item.type == TYPE_SECTION) {
                LinearLayout sec = new LinearLayout(ctx);
                sec.setOrientation(LinearLayout.HORIZONTAL);
                sec.setGravity(Gravity.CENTER_VERTICAL);
                sec.setBackgroundColor(theme.bgSection);
                sec.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 8));

                TextView tv = new TextView(ctx);
                tv.setText(item.sectionTitle);
                tv.setTextSize(12);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setTextColor(theme.textSecondary);
                sec.addView(tv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (item.sectionUnread > 0) {
                    TextView secBadge = new TextView(ctx);
                    secBadge.setText("未读 " + Models.formatUnreadBadge(item.sectionUnread));
                    secBadge.setTextSize(11);
                    secBadge.setTextColor(Color.WHITE);
                    secBadge.setTypeface(Typeface.DEFAULT_BOLD);
                    secBadge.setBackground(UiTheme.rounded(theme.badgeRed, UiTheme.dp(ctx, 10)));
                    secBadge.setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 2));
                    sec.addView(secBadge);
                }
                return sec;
            }

            Models.RoomInfo r = item.room;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundColor(theme.bgCard);
            row.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 12));

            // Avatar + unread red dot/badge container
            FrameLayout avatarBox = new FrameLayout(ctx);
            int boxSize = UiTheme.dp(ctx, 48);
            LayoutParams boxLp = new LayoutParams(boxSize, boxSize);
            boxLp.rightMargin = UiTheme.dp(ctx, 12);
            row.addView(avatarBox, boxLp);

            TextView avatar = new TextView(ctx);
            String titleStr = r.displayName();
            avatar.setText(titleStr.isEmpty() ? "聊" : titleStr.substring(0, 1));
            avatar.setGravity(Gravity.CENTER);
            avatar.setTextSize(18);
            avatar.setTypeface(Typeface.DEFAULT_BOLD);
            avatar.setTextColor(Color.WHITE);
            avatar.setBackground(UiTheme.circle(theme.accentGreen));
            int avSize = UiTheme.dp(ctx, 42);
            FrameLayout.LayoutParams avLp = new FrameLayout.LayoutParams(avSize, avSize);
            avLp.gravity = Gravity.BOTTOM | Gravity.START;
            avatarBox.addView(avatar, avLp);

            if (r.unreadCount > 0) {
                TextView badge = new TextView(ctx);
                badge.setText(Models.formatUnreadBadge(r.unreadCount));
                badge.setTextSize(10);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setTextColor(Color.WHITE);
                badge.setGravity(Gravity.CENTER);
                badge.setBackground(UiTheme.rounded(theme.badgeRed, UiTheme.dp(ctx, 10)));
                badge.setMinWidth(UiTheme.dp(ctx, 18));
                badge.setPadding(UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1));
                FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 18));
                bLp.gravity = Gravity.TOP | Gravity.END;
                avatarBox.addView(badge, bLp);
            }

            // Text column
            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            row.addView(textCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout topLine = new LinearLayout(ctx);
            topLine.setOrientation(LinearLayout.HORIZONTAL);
            topLine.setGravity(Gravity.CENTER_VERTICAL);
            textCol.addView(topLine);

            TextView nameTv = new TextView(ctx);
            nameTv.setText(titleStr);
            nameTv.setTextSize(16);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);
            nameTv.setTextColor(theme.textPrimary);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            topLine.addView(nameTv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView timeTv = new TextView(ctx);
            timeTv.setText(Models.formatTimestamp(r.lastMessageAt));
            timeTv.setTextSize(11);
            timeTv.setTextColor(theme.textMuted);
            LayoutParams timeLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            timeLp.leftMargin = UiTheme.dp(ctx, 8);
            topLine.addView(timeTv, timeLp);

            LinearLayout bottomLine = new LinearLayout(ctx);
            bottomLine.setOrientation(LinearLayout.HORIZONTAL);
            bottomLine.setGravity(Gravity.CENTER_VERTICAL);
            bottomLine.setPadding(0, UiTheme.dp(ctx, 4), 0, 0);
            textCol.addView(bottomLine);

            TextView previewTv = new TextView(ctx);
            previewTv.setText(r.displayPreview());
            previewTv.setTextSize(13);
            previewTv.setTextColor(r.unreadCount > 0 ? theme.textPrimary : theme.textSecondary);
            previewTv.setSingleLine(true);
            previewTv.setEllipsize(TextUtils.TruncateAt.END);
            bottomLine.addView(previewTv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (r.unreadCount > 0) {
                TextView countPill = new TextView(ctx);
                countPill.setText(Models.formatUnreadBadge(r.unreadCount) + "条未读");
                countPill.setTextSize(11);
                countPill.setTextColor(theme.badgeRed);
                countPill.setTypeface(Typeface.DEFAULT_BOLD);
                LayoutParams cpLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cpLp.leftMargin = UiTheme.dp(ctx, 8);
                bottomLine.addView(countPill, cpLp);
            }

            return row;
        }
    }
}
