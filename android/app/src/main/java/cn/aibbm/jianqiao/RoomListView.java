package cn.aibbm.jianqiao;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public final class RoomListView extends LinearLayout {
    public interface Callback {
        void onRoomClick(Models.RoomInfo room);
        void onRoomLongClick(Models.RoomInfo room);
        void onScanQrClick();
        void onRefreshClick();
    }

    private static final int MENU_SCAN_QR = 1;
    private static final int MENU_REFRESH = 2;

    private static final class SearchWatcher implements TextWatcher {
        private final RoomListView view;

        SearchWatcher(RoomListView view) {
            this.view = view;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            view.searchQuery = s != null ? s.toString().trim() : "";
            view.rebuildVisibleRows();
        }
    }

    private final UiTheme theme;
    private final Callback callback;
    private final LinearLayout searchBar;
    private final EditText searchInput;
    private final TextView emptyView;
    private final ListView listView;
    private final RoomAdapter adapter;

    private final List<Models.RoomInfo> allRooms = new ArrayList<>();
    private final List<String> pinnedOrder = new ArrayList<>();
    private final List<Models.RoomInfo> visibleRooms = new ArrayList<>();
    private final List<String> selfMentionNames = new ArrayList<>();
    private String searchQuery = "";
    private boolean searchVisible = false;

    public RoomListView(Context ctx, UiTheme theme, Callback callback) {
        super(ctx);
        this.theme = theme;
        this.callback = callback;

        setOrientation(LinearLayout.VERTICAL);
        setBackgroundColor(theme.bgCard);

        // Top header bar: centered bold title + 2 right linear icons (Search, Plus-Circle)
        FrameLayout header = new FrameLayout(ctx);
        header.setBackgroundColor(theme.bgHeader);
        int headerH = UiTheme.dp(ctx, 50);
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, headerH));

        TextView appTitle = new TextView(ctx);
        appTitle.setText("舰桥");
        appTitle.setTextSize(18);
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setTextColor(theme.textPrimary);
        appTitle.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.gravity = Gravity.CENTER;
        header.addView(appTitle, titleLp);

        LinearLayout rightIcons = new LinearLayout(ctx);
        rightIcons.setOrientation(LinearLayout.HORIZONTAL);
        rightIcons.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams iconsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        iconsLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        iconsLp.rightMargin = UiTheme.dp(ctx, 6);
        header.addView(rightIcons, iconsLp);

        FrameLayout searchBtn = makeHeaderIconButton(ctx, UiIcons.ICON_SEARCH);
        searchBtn.setOnClickListener(v -> toggleSearchBar());
        rightIcons.addView(searchBtn);

        FrameLayout plusBtn = makeHeaderIconButton(ctx, UiIcons.ICON_PLUS_CIRCLE);
        plusBtn.setOnClickListener(this::showHeaderMenu);
        rightIcons.addView(plusBtn);

        View headerDiv = new View(ctx);
        headerDiv.setBackgroundColor(theme.divider);
        addView(headerDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Expandable inline search bar directly above room list (no frequent/infrequent tabs)
        searchBar = new LinearLayout(ctx);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setBackgroundColor(theme.bgSecondary);
        searchBar.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 8));
        searchBar.setVisibility(View.GONE);
        addView(searchBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        searchInput = new EditText(ctx);
        searchInput.setHint("搜索会话名称或消息...");
        searchInput.setTextSize(14);
        searchInput.setSingleLine(true);
        searchInput.setTextColor(theme.textPrimary);
        searchInput.setHintTextColor(theme.textMuted);
        searchInput.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 8)));
        searchInput.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 7));
        searchInput.addTextChangedListener(new SearchWatcher(this));
        searchBar.addView(searchInput, new LayoutParams(0, UiTheme.dp(ctx, 36), 1f));

        TextView cancelSearch = new TextView(ctx);
        cancelSearch.setText("取消");
        cancelSearch.setTextSize(14);
        cancelSearch.setTextColor(theme.accentGreen);
        cancelSearch.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 6));
        cancelSearch.setOnClickListener(v -> hideSearchBar());
        searchBar.addView(cancelSearch, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Room ListView
        FrameLayout content = new FrameLayout(ctx);
        content.setBackgroundColor(theme.bgCard);
        addView(content, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        listView = new ListView(ctx);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setBackgroundColor(theme.bgCard);
        listView.setCacheColorHint(Color.TRANSPARENT);
        adapter = new RoomAdapter(this);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < visibleRooms.size()) {
                callback.onRoomClick(visibleRooms.get(position));
            }
        });
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < visibleRooms.size()) {
                callback.onRoomLongClick(visibleRooms.get(position));
                return true;
            }
            return false;
        });
        content.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = new TextView(ctx);
        emptyView.setText("暂无会话");
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setTextSize(14);
        emptyView.setTextColor(theme.textSecondary);
        emptyView.setVisibility(View.GONE);
        content.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private FrameLayout makeHeaderIconButton(Context ctx, int iconType) {
        FrameLayout box = new FrameLayout(ctx);
        int sz = UiTheme.dp(ctx, 40);
        box.setLayoutParams(new LayoutParams(sz, sz));
        UiIcons.IconView iv = UiIcons.create(ctx, iconType, theme.textPrimary, 1.8f);
        int iconSz = UiTheme.dp(ctx, 22);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(iconSz, iconSz);
        lp.gravity = Gravity.CENTER;
        box.addView(iv, lp);
        return box;
    }

    private void showHeaderMenu(View anchor) {
        PopupMenu menu = new PopupMenu(getContext(), anchor);
        menu.getMenu().add(Menu.NONE, MENU_SCAN_QR, 1, "扫一扫登录电脑端");
        menu.getMenu().add(Menu.NONE, MENU_REFRESH, 2, "刷新会话列表");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == MENU_SCAN_QR) {
                callback.onScanQrClick();
                return true;
            }
            if (item.getItemId() == MENU_REFRESH) {
                callback.onRefreshClick();
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void toggleSearchBar() {
        if (searchVisible) {
            hideSearchBar();
        } else {
            searchVisible = true;
            searchBar.setVisibility(View.VISIBLE);
            searchInput.requestFocus();
            try {
                InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
                }
            } catch (Exception ignored) {}
        }
    }

    private void hideSearchBar() {
        searchVisible = false;
        searchQuery = "";
        searchInput.setText("");
        searchBar.setVisibility(View.GONE);
        try {
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && getWindowToken() != null) {
                imm.hideSoftInputFromWindow(getWindowToken(), 0);
            }
        } catch (Exception ignored) {}
        rebuildVisibleRows();
    }

    public boolean handleBackPress() {
        if (searchVisible) {
            hideSearchBar();
            return true;
        }
        return false;
    }

    public void setSelfMentionNames(List<String> names) {
        selfMentionNames.clear();
        if (names != null) {
            selfMentionNames.addAll(names);
        }
    }

    public void updateRooms(List<Models.RoomInfo> rooms, List<String> orderedPinnedTokens) {
        allRooms.clear();
        if (rooms != null) {
            allRooms.addAll(rooms);
        }
        pinnedOrder.clear();
        if (orderedPinnedTokens != null) {
            pinnedOrder.addAll(orderedPinnedTokens);
        }
        rebuildVisibleRows();
    }

    private void rebuildVisibleRows() {
        visibleRooms.clear();
        visibleRooms.addAll(RoomListSortHelper.filterAndSortRooms(allRooms, pinnedOrder, searchQuery));
        if (visibleRooms.isEmpty()) {
            emptyView.setText(searchQuery.isEmpty() ? "暂无会话" : "未找到匹配的会话");
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
        adapter.notifyDataSetChanged();
    }

    private static final class RoomAdapter extends BaseAdapter {
        private final RoomListView owner;

        RoomAdapter(RoomListView owner) {
            this.owner = owner;
        }

        @Override
        public int getCount() {
            return owner.visibleRooms.size();
        }

        @Override
        public Object getItem(int position) {
            return owner.visibleRooms.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Context ctx = parent.getContext();
            UiTheme theme = owner.theme;
            Models.RoomInfo r = owner.visibleRooms.get(position);
            boolean isPinned = RoomListSortHelper.isPinned(owner.pinnedOrder, r.token);

            LinearLayout outer = new LinearLayout(ctx);
            outer.setOrientation(LinearLayout.VERTICAL);
            outer.setBackgroundColor(isPinned ? theme.bgPinnedRow : theme.bgCard);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 11), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 11));
            outer.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // 46dp rounded-square multi-color 2-char avatar + top-right unread red badge
            FrameLayout avatarWrap = new FrameLayout(ctx);
            int wrapW = UiTheme.dp(ctx, 54);
            int wrapH = UiTheme.dp(ctx, 52);
            LayoutParams wrapLp = new LayoutParams(wrapW, wrapH);
            wrapLp.rightMargin = UiTheme.dp(ctx, 8);
            row.addView(avatarWrap, wrapLp);

            String titleStr = r.displayName();
            int avColor = UiTheme.AVATAR_PALETTE[Models.avatarColorIndex(
                    !r.token.isEmpty() ? r.token : titleStr, UiTheme.AVATAR_PALETTE.length)];
            TextView avatar = new TextView(ctx);
            avatar.setText(Models.avatarText(titleStr));
            avatar.setGravity(Gravity.CENTER);
            avatar.setTextSize(15);
            avatar.setTypeface(Typeface.DEFAULT_BOLD);
            avatar.setTextColor(Color.WHITE);
            avatar.setBackground(UiTheme.rounded(avColor, UiTheme.dp(ctx, 10)));
            int avSz = UiTheme.dp(ctx, 46);
            FrameLayout.LayoutParams avLp = new FrameLayout.LayoutParams(avSz, avSz);
            avLp.gravity = Gravity.BOTTOM | Gravity.START;
            avatarWrap.addView(avatar, avLp);

            if (r.unreadCount > 0) {
                TextView badge = new TextView(ctx);
                badge.setText(Models.formatUnreadBadge(r.unreadCount));
                badge.setTextSize(10);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setTextColor(Color.WHITE);
                badge.setGravity(Gravity.CENTER);
                badge.setBackground(UiTheme.rounded(theme.badgeRed, UiTheme.dp(ctx, 9)));
                badge.setMinWidth(UiTheme.dp(ctx, 18));
                badge.setPadding(UiTheme.dp(ctx, 5), 0, UiTheme.dp(ctx, 5), 0);
                FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 18));
                bLp.gravity = Gravity.TOP | Gravity.END;
                avatarWrap.addView(badge, bLp);
            }

            // Right text column
            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            row.addView(textCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout topLine = new LinearLayout(ctx);
            topLine.setOrientation(LinearLayout.HORIZONTAL);
            topLine.setGravity(Gravity.CENTER_VERTICAL);
            textCol.addView(topLine, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView nameTv = new TextView(ctx);
            nameTv.setText(titleStr);
            nameTv.setTextSize(16);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);
            nameTv.setTextColor(theme.textPrimary);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            topLine.addView(nameTv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (isPinned) {
                TextView pinBadge = new TextView(ctx);
                pinBadge.setText("置顶");
                pinBadge.setTextSize(10);
                pinBadge.setTypeface(Typeface.DEFAULT_BOLD);
                pinBadge.setTextColor(theme.assistantBadgeText);
                pinBadge.setBackground(UiTheme.rounded(theme.assistantBadgeBg, UiTheme.dp(ctx, 4)));
                pinBadge.setPadding(UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1));
                LayoutParams pinLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pinLp.leftMargin = UiTheme.dp(ctx, 6);
                topLine.addView(pinBadge, pinLp);
            }

            TextView timeTv = new TextView(ctx);
            if (r.hasMessagesForPreview()) {
                timeTv.setText(Models.formatRoomTime(r.lastMessageAt, System.currentTimeMillis()));
                timeTv.setVisibility(View.VISIBLE);
            } else {
                timeTv.setText("");
                timeTv.setVisibility(View.GONE);
            }
            timeTv.setTextSize(12);
            timeTv.setTextColor(theme.textMuted);
            LayoutParams timeLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            timeLp.leftMargin = UiTheme.dp(ctx, 8);
            topLine.addView(timeTv, timeLp);

            TextView previewTv = new TextView(ctx);
            boolean hasUnreadMention = r.unreadCount > 0
                    && ChatMentionHelper.mentionsCurrentUser(r.lastPreview, owner.selfMentionNames, null);
            if (hasUnreadMention) {
                SpannableStringBuilder ssb = new SpannableStringBuilder();
                String tag = "[有人@我] ";
                ssb.append(tag);
                ssb.setSpan(new ForegroundColorSpan(theme.badgeRed), 0, tag.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new StyleSpan(Typeface.BOLD), 0, tag.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.append(r.displayPreview());
                previewTv.setText(ssb);
            } else {
                previewTv.setText(r.displayPreview());
            }
            previewTv.setTextSize(13);
            previewTv.setTextColor(theme.textSecondary);
            previewTv.setSingleLine(true);
            previewTv.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams pLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.topMargin = UiTheme.dp(ctx, 4);
            textCol.addView(previewTv, pLp);

            // Hairline 1px divider aligned with text column
            View div = new View(ctx);
            div.setBackgroundColor(theme.divider);
            LayoutParams divLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            divLp.leftMargin = UiTheme.dp(ctx, 76);
            outer.addView(div, divLp);

            return outer;
        }
    }
}
