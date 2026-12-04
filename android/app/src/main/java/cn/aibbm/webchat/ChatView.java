package cn.aibbm.webchat;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ChatView extends LinearLayout {
    public interface Callback {
        void onBackClick();
        void onRefreshClick();
        void onClearCacheClick();
        void onLoadMoreClick(long beforeId);
        void onSendText(String text);
        void onPickAttachment(int pickKind);
        void onOpenAttachment(Models.ChatMessage msg);
    }

    private static final int MENU_REFRESH = 1;
    private static final int MENU_CLEAR_CACHE = 2;

    private static final class RoundedOutlineProvider extends ViewOutlineProvider {
        private final float radiusPx;

        RoundedOutlineProvider(float radiusPx) {
            this.radiusPx = radiusPx;
        }

        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
        }
    }

    private static final class ComposerTextWatcher implements TextWatcher {
        private final ChatView view;

        ComposerTextWatcher(ChatView view) {
            this.view = view;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            view.syncActionButtonState(s != null ? s.toString() : "");
        }
    }

    private static final class ListDismissTouchListener implements OnTouchListener {
        private final ChatView view;

        ListDismissTouchListener(ChatView view) {
            this.view = view;
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            if (event != null && event.getAction() == MotionEvent.ACTION_DOWN) {
                view.hidePlusPanel();
            }
            return false;
        }
    }

    private static final class PickTileClickListener implements OnClickListener {
        private final ChatView view;
        private final int pickKind;

        PickTileClickListener(ChatView view, int pickKind) {
            this.view = view;
            this.pickKind = pickKind;
        }

        @Override
        public void onClick(View v) {
            view.hidePlusPanel();
            view.callback.onPickAttachment(pickKind);
        }
    }

    private static final class QuoteClickListener implements OnClickListener {
        private final ChatView view;
        private final Models.ChatMessage msg;

        QuoteClickListener(ChatView view, Models.ChatMessage msg) {
            this.view = view;
            this.msg = msg;
        }

        @Override
        public void onClick(View v) {
            view.setQuoteMessage(msg);
        }
    }

    private static final class CopyTextLongClickListener implements OnLongClickListener {
        private final Context ctx;
        private final String text;

        CopyTextLongClickListener(Context ctx, String text) {
            this.ctx = ctx;
            this.text = text;
        }

        @Override
        public boolean onLongClick(View v) {
            try {
                ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("jianqiao_msg", text));
                    Toast.makeText(ctx, "已复制消息文本", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception ignored) {}
            return true;
        }
    }

    private static final class AttachmentClickListener implements OnClickListener {
        private final Callback callback;
        private final Models.ChatMessage msg;

        AttachmentClickListener(Callback callback, Models.ChatMessage msg) {
            this.callback = callback;
            this.msg = msg;
        }

        @Override
        public void onClick(View v) {
            callback.onOpenAttachment(msg);
        }
    }

    private final UiTheme theme;
    private final Callback callback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService imgPool = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> thumbCache = new LruCache<>(20);
    private final Set<String> loadingUrls = new HashSet<>();

    private final TextView titleView;
    private final Button loadMoreBtn;
    private final ListView listView;
    private final LinearLayout quoteBar;
    private final TextView quotePreviewText;
    private final EditText inputEdit;
    private final FrameLayout plusBtn;
    private final Button sendBtn;
    private final LinearLayout plusPanel;
    private final View tileImage;
    private final View tileVideo;
    private final View tileFile;
    private final MessageAdapter adapter;
    private boolean plusPanelVisible = false;
    private String activeQuotePrefix = "";

    private final List<Models.ChatMessage> messages = new ArrayList<>();
    private String roomToken = "";
    private boolean isAdmin = false;
    private boolean hasMore = false;
    private boolean pinnedToBottom = true;
    private boolean userScrollActive = false;
    private boolean autoScrollInFlight = false;
    private int lastKnownListHeight = 0;
    private int scrollRequestToken = 0;

    public ChatView(Context ctx, UiTheme theme, Callback callback) {
        super(ctx);
        this.theme = theme;
        this.callback = callback;

        setOrientation(LinearLayout.VERTICAL);
        setBackgroundColor(theme.bgPrimary);

        // Top header bar matching web_ref_1.png: borderless '<' | centered green dot + bold title | borderless '...'
        FrameLayout header = new FrameLayout(ctx);
        header.setBackgroundColor(theme.bgHeader);
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 50)));

        FrameLayout backBox = new FrameLayout(ctx);
        backBox.setOnClickListener(v -> callback.onBackClick());
        UiIcons.IconView backIcon = UiIcons.create(ctx, UiIcons.ICON_BACK, theme.textPrimary, 2.0f);
        FrameLayout.LayoutParams backIconLp = new FrameLayout.LayoutParams(UiTheme.dp(ctx, 22), UiTheme.dp(ctx, 22));
        backIconLp.gravity = Gravity.CENTER;
        backBox.addView(backIcon, backIconLp);
        FrameLayout.LayoutParams backBoxLp = new FrameLayout.LayoutParams(UiTheme.dp(ctx, 48), ViewGroup.LayoutParams.MATCH_PARENT);
        backBoxLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        header.addView(backBox, backBoxLp);

        LinearLayout centerTitleRow = new LinearLayout(ctx);
        centerTitleRow.setOrientation(LinearLayout.HORIZONTAL);
        centerTitleRow.setGravity(Gravity.CENTER);
        int sideMargin = UiTheme.dp(ctx, 56);
        FrameLayout.LayoutParams centerLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        centerLp.gravity = Gravity.CENTER;
        centerLp.leftMargin = sideMargin;
        centerLp.rightMargin = sideMargin;
        header.addView(centerTitleRow, centerLp);

        View onlineDot = new View(ctx);
        onlineDot.setBackground(UiTheme.circle(theme.accentGreen));
        int dotSz = UiTheme.dp(ctx, 8);
        LayoutParams dotLp = new LayoutParams(dotSz, dotSz);
        dotLp.rightMargin = UiTheme.dp(ctx, 7);
        centerTitleRow.addView(onlineDot, dotLp);

        titleView = new TextView(ctx);
        titleView.setText("会话");
        titleView.setTextSize(17);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(theme.textPrimary);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        centerTitleRow.addView(titleView, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout moreBox = new FrameLayout(ctx);
        moreBox.setOnClickListener(this::showMoreMenu);
        UiIcons.IconView moreIcon = UiIcons.create(ctx, UiIcons.ICON_MORE, theme.textPrimary, 1.8f);
        FrameLayout.LayoutParams moreIconLp = new FrameLayout.LayoutParams(UiTheme.dp(ctx, 22), UiTheme.dp(ctx, 22));
        moreIconLp.gravity = Gravity.CENTER;
        moreBox.addView(moreIcon, moreIconLp);
        FrameLayout.LayoutParams moreBoxLp = new FrameLayout.LayoutParams(UiTheme.dp(ctx, 48), ViewGroup.LayoutParams.MATCH_PARENT);
        moreBoxLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        header.addView(moreBox, moreBoxLp);

        View topDiv = new View(ctx);
        topDiv.setBackgroundColor(theme.divider);
        addView(topDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Message list with "Load more" header
        listView = new ListView(ctx);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setBackgroundColor(theme.bgPrimary);
        listView.setCacheColorHint(Color.TRANSPARENT);
        listView.setTranscriptMode(ListView.TRANSCRIPT_MODE_DISABLED);

        LinearLayout headerWrap = new LinearLayout(ctx);
        headerWrap.setGravity(Gravity.CENTER);
        headerWrap.setPadding(0, UiTheme.dp(ctx, 10), 0, UiTheme.dp(ctx, 4));
        loadMoreBtn = new Button(ctx);
        loadMoreBtn.setText("加载更早消息");
        loadMoreBtn.setTextSize(12);
        loadMoreBtn.setAllCaps(false);
        loadMoreBtn.setTextColor(theme.textSecondary);
        loadMoreBtn.setBackground(UiTheme.rounded(theme.bgCard, UiTheme.dp(ctx, 14)));
        loadMoreBtn.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 4));
        loadMoreBtn.setMinHeight(0);
        loadMoreBtn.setMinimumHeight(0);
        loadMoreBtn.setVisibility(View.GONE);
        loadMoreBtn.setOnClickListener(v -> {
            long oldest = getOldestMessageId();
            if (oldest > 0) {
                callback.onLoadMoreClick(oldest);
            }
        });
        headerWrap.addView(loadMoreBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        listView.addHeaderView(headerWrap, null, false);

        adapter = new MessageAdapter(this);
        listView.setAdapter(adapter);
        listView.setOnTouchListener(new ListDismissTouchListener(this));
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState == SCROLL_STATE_TOUCH_SCROLL) {
                    userScrollActive = true;
                    autoScrollInFlight = false;
                    scrollRequestToken++;
                } else if (scrollState == SCROLL_STATE_IDLE) {
                    if (userScrollActive) {
                        pinnedToBottom = isCurrentlyNearBottom();
                        userScrollActive = false;
                    }
                }
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (totalItemCount > 0
                        && view.getChildCount() > 0
                        && ChatAutoScrollPolicy.shouldSyncPinnedOnScroll(
                                userScrollActive, autoScrollInFlight, view.getHeight(), lastKnownListHeight)) {
                    pinnedToBottom = isCurrentlyNearBottom();
                }
            }
        });
        listView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int newHeight = bottom - top;
            if (newHeight > 0) {
                lastKnownListHeight = newHeight;
            }
            if (ChatAutoScrollPolicy.shouldAutoScrollOnViewportChange(pinnedToBottom, oldTop, oldBottom, top, bottom)) {
                scheduleScrollToTrueBottom();
            }
        });
        addView(listView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View botDiv = new View(ctx);
        botDiv.setBackgroundColor(theme.divider);
        addView(botDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // Quote-reply banner (hidden until user taps 引用回复)
        quoteBar = new LinearLayout(ctx);
        quoteBar.setOrientation(LinearLayout.HORIZONTAL);
        quoteBar.setGravity(Gravity.CENTER_VERTICAL);
        quoteBar.setBackgroundColor(theme.bgSecondary);
        quoteBar.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 6));
        quoteBar.setVisibility(View.GONE);
        addView(quoteBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View quoteAccent = new View(ctx);
        quoteAccent.setBackgroundColor(theme.accentGreen);
        LayoutParams qaLp = new LayoutParams(UiTheme.dp(ctx, 3), UiTheme.dp(ctx, 18));
        qaLp.rightMargin = UiTheme.dp(ctx, 8);
        quoteBar.addView(quoteAccent, qaLp);

        quotePreviewText = new TextView(ctx);
        quotePreviewText.setTextSize(12);
        quotePreviewText.setTextColor(theme.textSecondary);
        quotePreviewText.setSingleLine(true);
        quotePreviewText.setEllipsize(TextUtils.TruncateAt.END);
        quoteBar.addView(quotePreviewText, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout clearQuoteBtn = new FrameLayout(ctx);
        clearQuoteBtn.setOnClickListener(v -> clearQuote());
        UiIcons.IconView closeQuoteIcon = UiIcons.create(ctx, UiIcons.ICON_CLOSE, theme.textMuted, 1.8f);
        FrameLayout.LayoutParams cqiLp = new FrameLayout.LayoutParams(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 16));
        cqiLp.gravity = Gravity.CENTER;
        clearQuoteBtn.addView(closeQuoteIcon, cqiLp);
        quoteBar.addView(clearQuoteBtn, new LayoutParams(UiTheme.dp(ctx, 30), UiTheme.dp(ctx, 26)));

        // Minimalist WeChat-style bottom composer: adaptive multi-line input + single dynamic + / Send button
        LinearLayout composer = new LinearLayout(ctx);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.BOTTOM);
        composer.setBackgroundColor(theme.bgBottomBar);
        composer.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8));
        addView(composer, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        inputEdit = new EditText(ctx);
        inputEdit.setHint("发消息...");
        inputEdit.setTextSize(15);
        inputEdit.setTextColor(theme.textPrimary);
        inputEdit.setHintTextColor(theme.textMuted);
        inputEdit.setMaxLines(4);
        inputEdit.setMinHeight(UiTheme.dp(ctx, 40));
        inputEdit.setImeOptions(EditorInfo.IME_ACTION_SEND);
        inputEdit.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, 1, UiTheme.dp(ctx, 10)));
        inputEdit.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 8));
        inputEdit.setOnClickListener(v -> hidePlusPanel());
        inputEdit.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) hidePlusPanel();
        });
        inputEdit.addTextChangedListener(new ComposerTextWatcher(this));
        LayoutParams editLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        editLp.rightMargin = UiTheme.dp(ctx, 8);
        composer.addView(inputEdit, editLp);

        FrameLayout actionSlot = new FrameLayout(ctx);
        composer.addView(actionSlot, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 40)));

        plusBtn = new FrameLayout(ctx);
        plusBtn.setOnClickListener(v -> togglePlusPanel());
        UiIcons.IconView plusIcon = UiIcons.create(ctx, UiIcons.ICON_PLUS_CIRCLE, theme.textPrimary, 1.8f);
        FrameLayout.LayoutParams pIconLp = new FrameLayout.LayoutParams(UiTheme.dp(ctx, 28), UiTheme.dp(ctx, 28));
        pIconLp.gravity = Gravity.CENTER;
        plusBtn.addView(plusIcon, pIconLp);
        FrameLayout.LayoutParams plusLp = new FrameLayout.LayoutParams(UiTheme.dp(ctx, 40), UiTheme.dp(ctx, 40));
        plusLp.gravity = Gravity.CENTER;
        actionSlot.addView(plusBtn, plusLp);

        sendBtn = new Button(ctx);
        sendBtn.setText("发送");
        sendBtn.setTextSize(14);
        sendBtn.setTypeface(Typeface.DEFAULT_BOLD);
        sendBtn.setAllCaps(false);
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 8)));
        sendBtn.setPadding(UiTheme.dp(ctx, 16), 0, UiTheme.dp(ctx, 16), 0);
        sendBtn.setMinWidth(0);
        sendBtn.setMinimumWidth(0);
        sendBtn.setMinHeight(0);
        sendBtn.setMinimumHeight(0);
        sendBtn.setVisibility(View.GONE);
        sendBtn.setOnClickListener(v -> submitInputText());
        FrameLayout.LayoutParams sendLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 38));
        sendLp.gravity = Gravity.CENTER;
        actionSlot.addView(sendBtn, sendLp);

        // Redesigned WeChat-style bottom '+' grid panel with Canvas linear icons and strictly centered labels
        plusPanel = new LinearLayout(ctx);
        plusPanel.setOrientation(LinearLayout.VERTICAL);
        plusPanel.setBackgroundColor(theme.bgBottomBar);
        plusPanel.setVisibility(View.GONE);
        addView(plusPanel, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View panelDiv = new View(ctx);
        panelDiv.setBackgroundColor(theme.divider);
        plusPanel.addView(panelDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout gridRow = new LinearLayout(ctx);
        gridRow.setOrientation(LinearLayout.HORIZONTAL);
        gridRow.setGravity(Gravity.CENTER_VERTICAL);
        gridRow.setPadding(UiTheme.dp(ctx, 20), UiTheme.dp(ctx, 22), UiTheme.dp(ctx, 20), UiTheme.dp(ctx, 26));
        plusPanel.addView(gridRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tileImage = createPlusTile(ctx, UiIcons.ICON_GALLERY, "图片", Color.parseColor("#10B981"), ChatComposerState.PICK_IMAGE);
        tileVideo = createPlusTile(ctx, UiIcons.ICON_VIDEO, "视频", Color.parseColor("#3B82F6"), ChatComposerState.PICK_VIDEO);
        tileFile = createPlusTile(ctx, UiIcons.ICON_FOLDER, "文件", Color.parseColor("#D97706"), ChatComposerState.PICK_FILE);

        gridRow.addView(tileImage, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        gridRow.addView(tileVideo, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        gridRow.addView(tileFile, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private View createPlusTile(Context ctx, int iconType, String label, int iconColor, int pickKind) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 6));

        FrameLayout iconCard = new FrameLayout(ctx);
        iconCard.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 14)));
        int cardSz = UiTheme.dp(ctx, 56);
        tile.addView(iconCard, new LayoutParams(cardSz, cardSz));

        UiIcons.IconView icon = UiIcons.create(ctx, iconType, iconColor, 1.9f);
        int iconSz = UiTheme.dp(ctx, 26);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconSz, iconSz);
        iconLp.gravity = Gravity.CENTER;
        iconCard.addView(icon, iconLp);

        TextView labelTv = new TextView(ctx);
        labelTv.setText(label);
        labelTv.setTextSize(12);
        labelTv.setTextColor(theme.textSecondary);
        labelTv.setGravity(Gravity.CENTER);
        LayoutParams labelLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = UiTheme.dp(ctx, 8);
        tile.addView(labelTv, labelLp);

        tile.setOnClickListener(new PickTileClickListener(this, pickKind));
        return tile;
    }

    private void showMoreMenu(View anchor) {
        PopupMenu menu = new PopupMenu(getContext(), anchor);
        menu.getMenu().add(Menu.NONE, MENU_REFRESH, 1, "刷新当前会话");
        menu.getMenu().add(Menu.NONE, MENU_CLEAR_CACHE, 2, "清理图片与附件缓存");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == MENU_REFRESH) {
                callback.onRefreshClick();
                return true;
            }
            if (item.getItemId() == MENU_CLEAR_CACHE) {
                thumbCache.evictAll();
                callback.onClearCacheClick();
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void setQuoteMessage(Models.ChatMessage msg) {
        if (msg == null) return;
        activeQuotePrefix = msg.buildQuotePrefix();
        quotePreviewText.setText(activeQuotePrefix);
        quoteBar.setVisibility(View.VISIBLE);
        inputEdit.requestFocus();
    }

    public void clearQuote() {
        activeQuotePrefix = "";
        quoteBar.setVisibility(View.GONE);
    }

    private void submitInputText() {
        String txt = inputEdit.getText().toString().trim();
        if (txt.isEmpty()) return;
        String payload = !activeQuotePrefix.isEmpty() ? (activeQuotePrefix + "\n\n" + txt) : txt;
        callback.onSendText(payload);
    }

    private void syncActionButtonState(String rawText) {
        int action = ChatComposerState.resolveActionButton(rawText);
        boolean showSend = action == ChatComposerState.ACTION_SEND;
        if (showSend) {
            hidePlusPanel();
            if (sendBtn.getVisibility() != View.VISIBLE) {
                plusBtn.setVisibility(View.GONE);
                sendBtn.setAlpha(0f);
                sendBtn.setVisibility(View.VISIBLE);
                sendBtn.animate().alpha(1f).setDuration(120L).start();
            }
        } else {
            if (plusBtn.getVisibility() != View.VISIBLE) {
                sendBtn.setVisibility(View.GONE);
                plusBtn.setAlpha(0f);
                plusBtn.setVisibility(View.VISIBLE);
                plusBtn.animate().alpha(1f).setDuration(120L).start();
            }
        }
    }

    private void togglePlusPanel() {
        boolean hasText = ChatComposerState.resolveActionButton(inputEdit.getText().toString()) == ChatComposerState.ACTION_SEND;
        boolean nextOpen = ChatComposerState.panelVisibleAfterToggle(plusPanelVisible, hasText);
        if (nextOpen) {
            hideSoftKeyboard();
            inputEdit.clearFocus();
            plusPanelVisible = true;
            plusPanel.setVisibility(View.VISIBLE);
        } else {
            hidePlusPanel();
        }
    }

    private void hideSoftKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && getWindowToken() != null) {
                imm.hideSoftInputFromWindow(getWindowToken(), 0);
            }
        } catch (Exception ignored) {}
    }

    public boolean isPlusPanelVisible() {
        return plusPanelVisible;
    }

    public void hidePlusPanel() {
        if (plusPanelVisible || plusPanel.getVisibility() == View.VISIBLE) {
            plusPanelVisible = false;
            plusPanel.setVisibility(View.GONE);
        }
    }

    public boolean handleBackPress() {
        if (ChatComposerState.shouldConsumeBackPress(plusPanelVisible)) {
            hidePlusPanel();
            return true;
        }
        return false;
    }

    public void configure(String roomToken, String title, String subtitle, boolean isAdmin) {
        this.roomToken = roomToken != null ? roomToken : "";
        this.isAdmin = isAdmin;
        titleView.setText(title != null && !title.isEmpty() ? title : "会话");
        clearQuote();
    }

    public String getRoomToken() {
        return roomToken;
    }

    public void setMessages(List<Models.ChatMessage> list, boolean scrollToBottom) {
        scrollRequestToken++;
        userScrollActive = false;
        autoScrollInFlight = false;
        messages.clear();
        if (list != null) {
            messages.addAll(list);
        }
        pinnedToBottom = scrollToBottom || messages.isEmpty();
        adapter.notifyDataSetChanged();
        if (scrollToBottom && !messages.isEmpty()) {
            scheduleScrollToTrueBottom();
        }
    }

    public void prependMessages(List<Models.ChatMessage> older) {
        if (older == null || older.isEmpty()) {
            setHasMore(false);
            return;
        }
        Set<Long> existingIds = new HashSet<>();
        for (Models.ChatMessage m : messages) {
            if (m.id > 0) existingIds.add(m.id);
        }
        List<Models.ChatMessage> unique = new ArrayList<>();
        for (Models.ChatMessage m : older) {
            if (m.id <= 0 || !existingIds.contains(m.id)) {
                unique.add(m);
            }
        }
        if (unique.isEmpty()) {
            setHasMore(false);
            return;
        }
        scrollRequestToken++;
        userScrollActive = false;
        autoScrollInFlight = false;
        pinnedToBottom = false;
        int firstVisiblePos = listView.getFirstVisiblePosition();
        int firstTop = listView.getChildCount() > 0 ? listView.getChildAt(0).getTop() : 0;
        messages.addAll(0, unique);
        adapter.notifyDataSetChanged();
        listView.setSelectionFromTop(firstVisiblePos + unique.size(), firstTop);
    }

    public void appendOrUpdateMessage(Models.ChatMessage msg) {
        appendOrUpdateMessage(msg, false);
    }

    public void appendOrUpdateMessage(Models.ChatMessage msg, boolean forceScrollToBottom) {
        if (msg == null) return;
        boolean wasAtBottom = ChatAutoScrollPolicy.resolveEffectiveAtBottom(
                pinnedToBottom,
                isCurrentlyNearBottom(),
                autoScrollInFlight
        );
        boolean shouldScroll = ChatAutoScrollPolicy.shouldAutoScrollOnIncoming(wasAtBottom, forceScrollToBottom);

        boolean updated = false;
        for (int i = 0; i < messages.size(); i++) {
            if (msg.id > 0 && messages.get(i).id == msg.id) {
                messages.set(i, msg);
                updated = true;
                break;
            }
        }
        if (!updated) {
            messages.add(msg);
        }

        if (shouldScroll) {
            pinnedToBottom = true;
            userScrollActive = false;
        }
        adapter.notifyDataSetChanged();
        if (shouldScroll) {
            scheduleScrollToTrueBottom();
        }
    }

    private boolean isCurrentlyNearBottom() {
        int totalCount = listView.getCount();
        if (messages.isEmpty() || totalCount <= 0) {
            return true;
        }
        int childCount = listView.getChildCount();
        int lastVisible = listView.getLastVisiblePosition();
        int lastChildBottom = childCount > 0 ? listView.getChildAt(childCount - 1).getBottom() : 0;
        int tolerancePx = UiTheme.dp(getContext(), 28);
        return ChatAutoScrollPolicy.isNearBottom(
                totalCount,
                lastVisible,
                childCount,
                lastChildBottom,
                listView.getHeight(),
                listView.getPaddingBottom(),
                tolerancePx
        );
    }

    private void scheduleScrollToTrueBottom() {
        if (messages.isEmpty()) return;
        final int token = ++scrollRequestToken;
        autoScrollInFlight = true;
        listView.post(() -> {
            if (token != scrollRequestToken || !pinnedToBottom || messages.isEmpty()) {
                if (token == scrollRequestToken) autoScrollInFlight = false;
                return;
            }
            scrollToTrueBottomPass(token, 2);
        });
    }

    private void scrollToTrueBottomPass(int token, int remainingPasses) {
        if (token != scrollRequestToken || !pinnedToBottom || messages.isEmpty()) {
            if (token == scrollRequestToken) autoScrollInFlight = false;
            return;
        }
        int totalCount = listView.getCount();
        if (totalCount <= 0) {
            autoScrollInFlight = false;
            return;
        }
        int lastPos = totalCount - 1;

        if (listView.getLastVisiblePosition() < lastPos || listView.getChildCount() == 0) {
            listView.setSelection(lastPos);
            if (remainingPasses > 0) {
                listView.post(() -> scrollToTrueBottomPass(token, remainingPasses - 1));
            } else {
                autoScrollInFlight = false;
            }
            return;
        }

        scrollLastChildToExactBottom();

        if (remainingPasses > 0) {
            listView.post(() -> {
                if (token != scrollRequestToken || !pinnedToBottom || messages.isEmpty()) {
                    if (token == scrollRequestToken) autoScrollInFlight = false;
                    return;
                }
                int countNow = listView.getCount();
                if (countNow <= 0) {
                    autoScrollInFlight = false;
                    return;
                }
                if (listView.getLastVisiblePosition() < countNow - 1) {
                    listView.setSelection(countNow - 1);
                    listView.post(() -> scrollToTrueBottomPass(token, remainingPasses - 1));
                } else {
                    scrollLastChildToExactBottom();
                    if (token == scrollRequestToken) {
                        autoScrollInFlight = false;
                    }
                }
            });
        } else {
            autoScrollInFlight = false;
        }
    }

    private void scrollLastChildToExactBottom() {
        int totalCount = listView.getCount();
        if (totalCount <= 0) return;
        int lastPos = totalCount - 1;
        int viewportContentHeight = listView.getHeight() - listView.getPaddingTop() - listView.getPaddingBottom();
        if (viewportContentHeight <= 0) {
            listView.setSelection(lastPos);
            return;
        }

        for (int guard = 0; guard < 24; guard++) {
            int childCount = listView.getChildCount();
            if (childCount <= 0 || listView.getLastVisiblePosition() < lastPos) {
                break;
            }
            View lastChild = listView.getChildAt(childCount - 1);
            int beforeBottom = lastChild.getBottom();
            int delta = ChatAutoScrollPolicy.computeRemainingBottomDeltaPx(
                    beforeBottom,
                    listView.getHeight(),
                    listView.getPaddingBottom()
            );
            if (delta <= 0) {
                break;
            }
            int step = ChatAutoScrollPolicy.computeScrollStepPx(delta, viewportContentHeight);
            if (step <= 0) {
                break;
            }
            listView.scrollListBy(step);

            int newChildCount = listView.getChildCount();
            if (newChildCount <= 0) break;
            int afterBottom = listView.getChildAt(newChildCount - 1).getBottom();
            if (afterBottom >= beforeBottom) {
                break;
            }
        }
    }

    public void setHasMore(boolean hasMore) {
        this.hasMore = hasMore;
        loadMoreBtn.setVisibility(hasMore ? View.VISIBLE : View.GONE);
    }

    public void setSending(boolean sending) {
        sendBtn.setEnabled(!sending);
        plusBtn.setEnabled(!sending);
        tileImage.setEnabled(!sending);
        tileVideo.setEnabled(!sending);
        tileFile.setEnabled(!sending);
        sendBtn.setAlpha(sending ? 0.6f : 1.0f);
        plusBtn.setAlpha(sending ? 0.5f : 1.0f);
    }

    public void clearInput() {
        inputEdit.setText("");
        clearQuote();
        syncActionButtonState("");
    }

    public long getOldestMessageId() {
        if (messages.isEmpty()) return 0L;
        return messages.get(0).id;
    }

    public long getLatestMessageId() {
        if (messages.isEmpty()) return 0L;
        return messages.get(messages.size() - 1).id;
    }

    public void clearMemoryThumbCache() {
        thumbCache.evictAll();
    }

    public void destroy() {
        imgPool.shutdownNow();
    }

    private boolean isMine(Models.ChatMessage msg) {
        if (msg == null) return false;
        if (msg.isAssistantRole()) return false;
        if (isAdmin) {
            return "staff".equalsIgnoreCase(msg.senderRole) || "admin".equalsIgnoreCase(msg.senderRole);
        }
        return "customer".equalsIgnoreCase(msg.senderRole) || "user".equalsIgnoreCase(msg.senderRole);
    }

    private void loadThumbnailAsync(Context ctx, String url) {
        Bitmap cached = thumbCache.get(url);
        if (cached != null && !cached.isRecycled()) {
            return;
        }
        synchronized (loadingUrls) {
            if (loadingUrls.contains(url)) return;
            loadingUrls.add(url);
        }
        imgPool.execute(() -> {
            try {
                byte[] bytes = ApiClient.fetchBytes(ctx, url);
                if (bytes != null && bytes.length > 0) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                    int sample = 1;
                    int maxDim = Math.max(opts.outWidth, opts.outHeight);
                    while (maxDim / sample > 540) {
                        sample *= 2;
                    }
                    BitmapFactory.Options decOpts = new BitmapFactory.Options();
                    decOpts.inSampleSize = sample;
                    decOpts.inPreferredConfig = Bitmap.Config.RGB_565;
                    Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, decOpts);
                    if (bmp != null) {
                        thumbCache.put(url, bmp);
                        mainHandler.post(() -> {
                            boolean keepPinned = ChatAutoScrollPolicy.shouldAutoScrollOnLayoutGrow(pinnedToBottom);
                            adapter.notifyDataSetChanged();
                            if (keepPinned) {
                                scheduleScrollToTrueBottom();
                            }
                        });
                    }
                }
            } catch (Throwable ignored) {
                // Never crash on malformed or oversized image bytes
            } finally {
                synchronized (loadingUrls) {
                    loadingUrls.remove(url);
                }
            }
        });
    }

    private static final class MessageAdapter extends BaseAdapter {
        private final ChatView owner;

        MessageAdapter(ChatView owner) {
            this.owner = owner;
        }

        @Override
        public int getCount() {
            return owner.messages.size();
        }

        @Override
        public Object getItem(int position) {
            return owner.messages.get(position);
        }

        @Override
        public long getItemId(int position) {
            long id = owner.messages.get(position).id;
            return id > 0 ? id : position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Context ctx = parent.getContext();
            UiTheme theme = owner.theme;
            Models.ChatMessage msg = owner.messages.get(position);

            LinearLayout wrapper = new LinearLayout(ctx);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 6));

            if ("system".equalsIgnoreCase(msg.senderRole)) {
                wrapper.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView sysTv = new TextView(ctx);
                sysTv.setText(msg.content);
                sysTv.setTextSize(12);
                sysTv.setTextColor(theme.textSecondary);
                sysTv.setBackground(UiTheme.rounded(theme.bubbleSystem, UiTheme.dp(ctx, 12)));
                sysTv.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 4));
                wrapper.addView(sysTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return wrapper;
            }

            boolean mine = owner.isMine(msg);
            wrapper.setGravity(mine ? Gravity.END : Gravity.START);

            // Meta row matching web_ref_1.png: senderName + role badge ([官方] / [项目助手]) + MM-dd HH:mm
            LinearLayout metaRow = new LinearLayout(ctx);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            LayoutParams metaLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            metaLp.bottomMargin = UiTheme.dp(ctx, 5);
            wrapper.addView(metaRow, metaLp);

            String sender = (msg.senderName != null && !msg.senderName.trim().isEmpty())
                    ? msg.senderName.trim()
                    : (mine ? "我" : "对方");
            TextView nameTv = new TextView(ctx);
            nameTv.setText(sender);
            nameTv.setTextSize(12);
            nameTv.setTextColor(theme.textSecondary);
            metaRow.addView(nameTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            String badgeLabel = msg.roleBadgeLabel();
            if (!badgeLabel.isEmpty()) {
                TextView badgeTv = new TextView(ctx);
                badgeTv.setText(badgeLabel);
                badgeTv.setTextSize(10);
                badgeTv.setTypeface(Typeface.DEFAULT_BOLD);
                boolean isAssistant = msg.isAssistantRole();
                badgeTv.setTextColor(isAssistant ? theme.assistantBadgeText : theme.officialBadgeText);
                badgeTv.setBackground(UiTheme.rounded(
                        isAssistant ? theme.assistantBadgeBg : theme.officialBadgeBg,
                        UiTheme.dp(ctx, 4)));
                badgeTv.setPadding(UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1));
                LayoutParams rbLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rbLp.leftMargin = UiTheme.dp(ctx, 6);
                metaRow.addView(badgeTv, rbLp);
            }

            String ts = Models.formatTimestamp(msg.createdAt);
            if (!ts.isEmpty()) {
                TextView tsTv = new TextView(ctx);
                tsTv.setText(ts);
                tsTv.setTextSize(11);
                tsTv.setTextColor(theme.textMuted);
                LayoutParams tsLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tsLp.leftMargin = UiTheme.dp(ctx, 6);
                metaRow.addView(tsTv, tsLp);
            }

            String textBody = msg.content != null ? msg.content.trim() : "";
            boolean hasText = !textBody.isEmpty();
            boolean hasAtt = msg.hasAttachment();
            boolean isImageAtt = hasAtt && msg.isImageAttachment();

            // Text bubble (only when text is present; pure image messages NEVER get wrapped in a green bubble!)
            if (hasText || (!hasAtt)) {
                boolean fullWidth = MarkdownPreviewFormatter.needsFullBubbleWidth(textBody);
                int widthMode = fullWidth ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;

                LinearLayout bubble = new LinearLayout(ctx);
                bubble.setOrientation(LinearLayout.VERTICAL);
                bubble.setBackground(UiTheme.rounded(mine ? theme.bubbleMine : theme.bubbleOther, UiTheme.dp(ctx, 10)));
                bubble.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 9));
                LayoutParams bLp = new LayoutParams(widthMode, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (mine) {
                    bLp.leftMargin = UiTheme.dp(ctx, 52);
                } else {
                    bLp.rightMargin = UiTheme.dp(ctx, 52);
                }
                wrapper.addView(bubble, bLp);

                TextView bodyTv = new TextView(ctx);
                bodyTv.setTextSize(15);
                bodyTv.setLineSpacing(UiTheme.dpf(ctx, 3f), 1.08f);
                bodyTv.setTextColor(mine && !theme.night ? Color.parseColor("#0F172A") : theme.textPrimary);
                bodyTv.setLinkTextColor(mine && !theme.night ? Color.parseColor("#0B57D0") : Color.parseColor("#60A5FA"));
                MarkdownRenderer.renderChatBubble(bodyTv, textBody, theme, mine);
                bodyTv.setOnLongClickListener(new CopyTextLongClickListener(ctx, textBody));
                bubble.addView(bodyTv, new LayoutParams(widthMode, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            // Attachment rendering: clean rounded image thumbnail (NO outer green bubble, NO duplicate [附件] card) OR clean file card
            if (hasAtt) {
                String attUrl = msg.resolvedAttachmentUrl(owner.roomToken);
                OnClickListener openListener = new AttachmentClickListener(owner.callback, msg);

                if (isImageAtt && !attUrl.isEmpty()) {
                    Bitmap cached = owner.thumbCache.get(attUrl);
                    int maxW = UiTheme.dp(ctx, 210);
                    int maxH = UiTheme.dp(ctx, 260);
                    int minDim = UiTheme.dp(ctx, 96);
                    int[] dims = (cached != null && !cached.isRecycled())
                            ? Models.computeThumbnailSize(cached.getWidth(), cached.getHeight(), maxW, maxH, minDim)
                            : new int[]{UiTheme.dp(ctx, 170), UiTheme.dp(ctx, 130)};

                    FrameLayout imgCard = new FrameLayout(ctx);
                    int radius = UiTheme.dp(ctx, 10);
                    imgCard.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, radius));
                    imgCard.setOutlineProvider(new RoundedOutlineProvider(radius));
                    imgCard.setClipToOutline(true);
                    imgCard.setOnClickListener(openListener);

                    ImageView iv = new ImageView(ctx);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    if (cached != null && !cached.isRecycled()) {
                        iv.setImageBitmap(cached);
                    } else {
                        iv.setBackgroundColor(theme.bgSecondary);
                        owner.loadThumbnailAsync(ctx, attUrl);
                    }
                    imgCard.addView(iv, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                    if (cached == null || cached.isRecycled()) {
                        TextView loadingHint = new TextView(ctx);
                        loadingHint.setText("图片加载中...");
                        loadingHint.setTextSize(11);
                        loadingHint.setTextColor(theme.textMuted);
                        loadingHint.setGravity(Gravity.CENTER);
                        FrameLayout.LayoutParams lhLp = new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        lhLp.gravity = Gravity.CENTER;
                        imgCard.addView(loadingHint, lhLp);
                    }

                    LayoutParams icLp = new LayoutParams(dims[0], dims[1]);
                    if (hasText) icLp.topMargin = UiTheme.dp(ctx, 6);
                    wrapper.addView(imgCard, icLp);
                } else {
                    // Clean non-image file / video card
                    LinearLayout fileCard = new LinearLayout(ctx);
                    fileCard.setOrientation(LinearLayout.HORIZONTAL);
                    fileCard.setGravity(Gravity.CENTER_VERTICAL);
                    fileCard.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, 1, UiTheme.dp(ctx, 10)));
                    fileCard.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 10));
                    fileCard.setOnClickListener(openListener);

                    String name = (msg.attachmentName != null && !msg.attachmentName.trim().isEmpty())
                            ? msg.attachmentName.trim() : "附件文件";
                    String ext = DocFormat.extractExtension(name).toUpperCase(Locale.ROOT);
                    String badgeStr = ext.isEmpty() ? "FILE" : (ext.length() > 4 ? ext.substring(0, 4) : ext);
                    int badgeColor = Color.parseColor("#3B82F6");
                    if ("PDF".equals(ext)) badgeColor = Color.parseColor("#EF4444");
                    else if ("MP4".equals(ext) || "MOV".equals(ext) || "WEBM".equals(ext)) badgeColor = Color.parseColor("#8B5CF6");
                    else if ("XLS".equals(ext) || "XLSX".equals(ext) || "CSV".equals(ext)) badgeColor = Color.parseColor("#10B981");
                    else if ("ZIP".equals(ext) || "RAR".equals(ext) || "7Z".equals(ext)) badgeColor = Color.parseColor("#D97706");

                    TextView extBadge = new TextView(ctx);
                    extBadge.setText(badgeStr);
                    extBadge.setTextSize(11);
                    extBadge.setTypeface(Typeface.DEFAULT_BOLD);
                    extBadge.setTextColor(Color.WHITE);
                    extBadge.setGravity(Gravity.CENTER);
                    extBadge.setBackground(UiTheme.rounded(badgeColor, UiTheme.dp(ctx, 8)));
                    LayoutParams ebLp = new LayoutParams(UiTheme.dp(ctx, 40), UiTheme.dp(ctx, 40));
                    ebLp.rightMargin = UiTheme.dp(ctx, 10);
                    fileCard.addView(extBadge, ebLp);

                    LinearLayout infoCol = new LinearLayout(ctx);
                    infoCol.setOrientation(LinearLayout.VERTICAL);
                    fileCard.addView(infoCol, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    TextView fnTv = new TextView(ctx);
                    fnTv.setText(name);
                    fnTv.setTextSize(14);
                    fnTv.setTypeface(Typeface.DEFAULT_BOLD);
                    fnTv.setTextColor(theme.textPrimary);
                    fnTv.setMaxWidth(UiTheme.dp(ctx, 180));
                    fnTv.setSingleLine(true);
                    fnTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                    infoCol.addView(fnTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    String sizeStr = Models.formatFileSize(msg.attachmentSize);
                    TextView hintTv = new TextView(ctx);
                    hintTv.setText((sizeStr.isEmpty() ? "" : (sizeStr + " · ")) + "点击预览");
                    hintTv.setTextSize(11);
                    hintTv.setTextColor(theme.textSecondary);
                    LayoutParams htLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    htLp.topMargin = UiTheme.dp(ctx, 2);
                    infoCol.addView(hintTv, htLp);

                    LayoutParams fcLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (hasText) fcLp.topMargin = UiTheme.dp(ctx, 6);
                    if (mine) fcLp.leftMargin = UiTheme.dp(ctx, 52);
                    else fcLp.rightMargin = UiTheme.dp(ctx, 52);
                    wrapper.addView(fileCard, fcLp);
                }
            }

            // Subtle "引用回复" action below message matching web_ref_1.png
            TextView quoteBtn = new TextView(ctx);
            quoteBtn.setText("引用回复");
            quoteBtn.setTextSize(12);
            quoteBtn.setTextColor(theme.textMuted);
            quoteBtn.setPadding(UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 2));
            quoteBtn.setOnClickListener(new QuoteClickListener(owner, msg));
            wrapper.addView(quoteBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            return wrapper;
        }
    }
}
