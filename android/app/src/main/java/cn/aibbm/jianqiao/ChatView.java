package cn.aibbm.jianqiao;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Layout;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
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
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ChatView extends LinearLayout {
    public interface Callback {
        void onBackClick();
        void onMoreClick();
        void onRefreshClick();
        void onClearCacheClick();
        void onLoadMoreClick(long beforeId);
        void onSendText(String text, long replyToId, String visibility);
        void onPickAttachment(int pickKind);
        void onOpenAttachment(Models.ChatMessage msg);
        void onFailedMessageClick(Models.ChatMessage msg);
        void onReadReceiptClick(Models.ChatMessage msg);
        void onDeleteMessage(Models.ChatMessage msg);
    }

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

    private static final class MentionAwareEditText extends EditText {
        private Runnable onSelectionChange;

        MentionAwareEditText(Context context) {
            super(context);
        }

        void setOnSelectionChange(Runnable listener) {
            this.onSelectionChange = listener;
        }

        @Override
        protected void onSelectionChanged(int selStart, int selEnd) {
            super.onSelectionChanged(selStart, selEnd);
            if (onSelectionChange != null) {
                onSelectionChange.run();
            }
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
            view.refreshMentionPicker();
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
                view.hideMentionPanel();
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
    private final TextView titleCountView;
    private final Button loadMoreBtn;
    private final ListView listView;
    private final LinearLayout mentionPanel;
    private final ListView mentionListView;
    private final MentionCandidateAdapter mentionAdapter;
    private final LinearLayout quoteBar;
    private final TextView quotePreviewText;
    private final LinearLayout stealthBar;
    private final TextView stealthToggleBtn;
    private final LinearLayout composerBar;
    private final LinearLayout choiceDraftBar;
    private final TextView choiceDraftText;
    private final MentionAwareEditText inputEdit;
    private final FrameLayout plusBtn;
    private final Button sendBtn;
    private final LinearLayout plusPanel;
    private final View tileImage;
    private final View tileCamera;
    private final View tileVideo;
    private final View tileFile;
    private final MessageAdapter adapter;
    private boolean plusPanelVisible = false;
    private boolean mentionPanelVisible = false;
    private boolean suppressMentionRefresh = false;
    private ChatMentionHelper.ActiveMentionQuery activeMentionQuery = null;
    private String activeQuotePrefix = "";
    private long activeQuoteMsgId = 0L;
    private boolean activeQuoteIsAdminOnly = false;
    private boolean stealthMode = false;
    private ChatChoiceHelper.ActiveChoiceDraft activeChoiceDraft = null;
    private final Set<String> reEditingChoiceKeys = new HashSet<>();
    private final Map<String, ChatChoiceHelper.ChoiceSelection> submittedChoiceAnswers = new HashMap<>();

    private final List<Models.ChatMessage> messages = new ArrayList<>();
    private final List<Models.RoomMember> roomMembers = new ArrayList<>();
    private Models.RoomMember roomAssistant = null;
    private final Set<String> expandedSystemNoticeIds = new HashSet<>();
    private final List<String> selfMentionNames = new ArrayList<>();
    private final List<ChatMentionHelper.MentionCandidate> allMentionCandidates = new ArrayList<>();
    private final List<ChatMentionHelper.MentionCandidate> filteredMentionCandidates = new ArrayList<>();
    private final List<String> knownMentionNames = new ArrayList<>();
    private String roomToken = "";
    private String roomBaseTitle = "会话";
    private int roomMemberCount = 0;
    private String roomBotName = ChatMentionHelper.DEFAULT_BOT_NAME;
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

        int screenWidthPx = ctx.getResources().getDisplayMetrics().widthPixels;
        int maxTitlePx = Math.max(UiTheme.dp(ctx, 120), screenWidthPx - UiTheme.dp(ctx, 180));

        titleView = new TextView(ctx);
        titleView.setText("会话");
        titleView.setTextSize(17);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(theme.textPrimary);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setMaxWidth(maxTitlePx);
        centerTitleRow.addView(titleView, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        titleCountView = new TextView(ctx);
        titleCountView.setText("");
        titleCountView.setTextSize(15);
        titleCountView.setTypeface(Typeface.DEFAULT_BOLD);
        titleCountView.setTextColor(theme.textSecondary);
        titleCountView.setSingleLine(true);
        titleCountView.setVisibility(View.GONE);
        LayoutParams countLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countLp.leftMargin = UiTheme.dp(ctx, 3);
        centerTitleRow.addView(titleCountView, countLp);

        FrameLayout moreBox = new FrameLayout(ctx);
        moreBox.setContentDescription("聊天室信息与成员");
        moreBox.setOnClickListener(v -> callback.onMoreClick());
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

        // Floating @ mention candidate picker directly above composer
        mentionPanel = new LinearLayout(ctx);
        mentionPanel.setOrientation(LinearLayout.VERTICAL);
        mentionPanel.setBackgroundColor(theme.bgCard);
        mentionPanel.setVisibility(View.GONE);
        addView(mentionPanel, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View mentionTopDiv = new View(ctx);
        mentionTopDiv.setBackgroundColor(theme.divider);
        mentionPanel.addView(mentionTopDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        TextView mentionHeader = new TextView(ctx);
        mentionHeader.setText("选择要 @ 的成员");
        mentionHeader.setTextSize(11);
        mentionHeader.setTypeface(Typeface.DEFAULT_BOLD);
        mentionHeader.setTextColor(theme.textMuted);
        mentionHeader.setBackgroundColor(theme.bgSecondary);
        mentionHeader.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 5));
        mentionPanel.addView(mentionHeader, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View mentionHeaderDiv = new View(ctx);
        mentionHeaderDiv.setBackgroundColor(theme.divider);
        mentionPanel.addView(mentionHeaderDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        mentionListView = new ListView(ctx);
        mentionListView.setFocusable(false);
        mentionListView.setFocusableInTouchMode(false);
        mentionListView.setDivider(null);
        mentionListView.setDividerHeight(0);
        mentionListView.setBackgroundColor(theme.bgCard);
        mentionListView.setCacheColorHint(Color.TRANSPARENT);
        mentionAdapter = new MentionCandidateAdapter(this);
        mentionListView.setAdapter(mentionAdapter);
        mentionListView.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < filteredMentionCandidates.size()) {
                onMentionCandidateSelected(filteredMentionCandidates.get(position));
            }
        });
        mentionPanel.addView(mentionListView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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

        // Compact choice-selection draft banner (shown above composer when an option is selected)
        choiceDraftBar = new LinearLayout(ctx);
        choiceDraftBar.setOrientation(LinearLayout.HORIZONTAL);
        choiceDraftBar.setGravity(Gravity.CENTER_VERTICAL);
        choiceDraftBar.setBackgroundColor(theme.night ? Color.parseColor("#123721") : Color.parseColor("#ECFDF5"));
        choiceDraftBar.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 7));
        choiceDraftBar.setVisibility(View.GONE);
        addView(choiceDraftBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View choiceAccent = new View(ctx);
        choiceAccent.setBackgroundColor(theme.accentGreen);
        LayoutParams caLp = new LayoutParams(UiTheme.dp(ctx, 3), UiTheme.dp(ctx, 18));
        caLp.rightMargin = UiTheme.dp(ctx, 8);
        choiceDraftBar.addView(choiceAccent, caLp);

        choiceDraftText = new TextView(ctx);
        choiceDraftText.setTextSize(12.5f);
        choiceDraftText.setTypeface(Typeface.DEFAULT_BOLD);
        choiceDraftText.setTextColor(theme.night ? Color.parseColor("#86EFAC") : Color.parseColor("#065F46"));
        choiceDraftText.setSingleLine(true);
        choiceDraftText.setEllipsize(TextUtils.TruncateAt.END);
        choiceDraftBar.addView(choiceDraftText, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout clearChoiceBtn = new FrameLayout(ctx);
        clearChoiceBtn.setContentDescription("清除已选选项");
        clearChoiceBtn.setOnClickListener(v -> clearActiveChoiceDraft());
        UiIcons.IconView closeChoiceIcon = UiIcons.create(
                ctx,
                UiIcons.ICON_CLOSE,
                theme.night ? Color.parseColor("#86EFAC") : Color.parseColor("#047857"),
                1.8f
        );
        FrameLayout.LayoutParams cciLp = new FrameLayout.LayoutParams(UiTheme.dp(ctx, 16), UiTheme.dp(ctx, 16));
        cciLp.gravity = Gravity.CENTER;
        clearChoiceBtn.addView(closeChoiceIcon, cciLp);
        choiceDraftBar.addView(clearChoiceBtn, new LayoutParams(UiTheme.dp(ctx, 30), UiTheme.dp(ctx, 26)));

        // Admin-only stealth mode warning banner (persisted per room)
        stealthBar = new LinearLayout(ctx);
        stealthBar.setOrientation(LinearLayout.HORIZONTAL);
        stealthBar.setGravity(Gravity.CENTER_VERTICAL);
        stealthBar.setBackgroundColor(theme.night ? Color.parseColor("#3B2308") : Color.parseColor("#FEF3C7"));
        stealthBar.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 7));
        stealthBar.setVisibility(View.GONE);
        addView(stealthBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView stealthHintTv = new TextView(ctx);
        stealthHintTv.setText("🔒 隐身模式已开启：仅管理员与项目助手可见，客户不可见");
        stealthHintTv.setTextSize(12);
        stealthHintTv.setTypeface(Typeface.DEFAULT_BOLD);
        stealthHintTv.setTextColor(theme.night ? Color.parseColor("#FDE68A") : Color.parseColor("#92400E"));
        stealthBar.addView(stealthHintTv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView stealthExitTv = new TextView(ctx);
        stealthExitTv.setText("退出");
        stealthExitTv.setTextSize(12);
        stealthExitTv.setTypeface(Typeface.DEFAULT_BOLD);
        stealthExitTv.setTextColor(theme.night ? Color.parseColor("#FBBF24") : Color.parseColor("#B45309"));
        stealthExitTv.setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 3), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 3));
        stealthExitTv.setOnClickListener(v -> setStealthMode(false));
        stealthBar.addView(stealthExitTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Minimalist WeChat-style bottom composer: adaptive multi-line input + single dynamic + / Send button
        composerBar = new LinearLayout(ctx);
        LinearLayout composer = composerBar;
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.BOTTOM);
        composer.setBackgroundColor(theme.bgBottomBar);
        composer.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8));
        addView(composer, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        stealthToggleBtn = new TextView(ctx);
        stealthToggleBtn.setText("🔒 隐身");
        stealthToggleBtn.setTextSize(12);
        stealthToggleBtn.setTypeface(Typeface.DEFAULT_BOLD);
        stealthToggleBtn.setGravity(Gravity.CENTER);
        stealthToggleBtn.setPadding(UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8), 0);
        stealthToggleBtn.setVisibility(View.GONE);
        stealthToggleBtn.setContentDescription("切换隐身模式");
        stealthToggleBtn.setOnClickListener(v -> setStealthMode(!stealthMode));
        LayoutParams stBtnLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 40));
        stBtnLp.rightMargin = UiTheme.dp(ctx, 6);
        composer.addView(stealthToggleBtn, stBtnLp);

        inputEdit = new MentionAwareEditText(ctx);
        inputEdit.setHint("发消息...");
        inputEdit.setTextSize(15);
        inputEdit.setTextColor(theme.textPrimary);
        inputEdit.setHintTextColor(theme.textMuted);
        inputEdit.setMaxLines(4);
        inputEdit.setMinHeight(UiTheme.dp(ctx, 40));
        inputEdit.setImeOptions(EditorInfo.IME_ACTION_SEND);
        inputEdit.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, 1, UiTheme.dp(ctx, 10)));
        inputEdit.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 8));
        inputEdit.setOnClickListener(v -> {
            hidePlusPanel();
            refreshMentionPicker();
        });
        inputEdit.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                hidePlusPanel();
                refreshMentionPicker();
            } else {
                hideMentionPanel();
            }
        });
        inputEdit.setOnSelectionChange(this::refreshMentionPicker);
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
        gridRow.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 20), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 24));
        plusPanel.addView(gridRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tileImage = createPlusTile(ctx, UiIcons.ICON_GALLERY, "相册", Color.parseColor("#10B981"), ChatComposerState.PICK_IMAGE);
        tileCamera = createPlusTile(ctx, UiIcons.ICON_CAMERA, "拍摄", Color.parseColor("#0EA5E9"), ChatComposerState.PICK_CAMERA);
        tileVideo = createPlusTile(ctx, UiIcons.ICON_VIDEO, "视频", Color.parseColor("#3B82F6"), ChatComposerState.PICK_VIDEO);
        tileFile = createPlusTile(ctx, UiIcons.ICON_FOLDER, "文件", Color.parseColor("#D97706"), ChatComposerState.PICK_FILE);

        gridRow.addView(tileImage, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        gridRow.addView(tileCamera, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        gridRow.addView(tileVideo, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        gridRow.addView(tileFile, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private View createPlusTile(Context ctx, int iconType, String label, int iconColor, int pickKind) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 6));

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
        labelTv.setSingleLine(true);
        labelTv.setTextColor(theme.textSecondary);
        labelTv.setGravity(Gravity.CENTER);
        LayoutParams labelLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = UiTheme.dp(ctx, 8);
        tile.addView(labelTv, labelLp);

        tile.setOnClickListener(new PickTileClickListener(this, pickKind));
        return tile;
    }

    private void setQuoteMessage(Models.ChatMessage msg) {
        if (msg == null) return;
        clearActiveChoiceDraft();
        activeQuotePrefix = msg.buildQuotePrefix();
        activeQuoteMsgId = msg.id;
        activeQuoteIsAdminOnly = isAdmin && msg.isAdminOnly();
        String suffix = (!stealthMode && activeQuoteIsAdminOnly) ? "（引用隐身消息，回复仅内部可见）" : "";
        quotePreviewText.setText(activeQuotePrefix + suffix);
        quoteBar.setVisibility(View.VISIBLE);
        inputEdit.requestFocus();
    }

    public void clearQuote() {
        activeQuotePrefix = "";
        activeQuoteMsgId = 0L;
        activeQuoteIsAdminOnly = false;
        quoteBar.setVisibility(View.GONE);
    }

    public boolean isStealthModeActive() {
        return isAdmin && stealthMode;
    }

    public String resolveCurrentSendVisibility() {
        if (isAdmin && (stealthMode || activeQuoteIsAdminOnly)) {
            return Models.ChatMessage.VISIBILITY_ADMIN_ONLY;
        }
        return Models.ChatMessage.VISIBILITY_PUBLIC;
    }

    private void setStealthMode(boolean enabled) {
        this.stealthMode = isAdmin && enabled;
        if (isAdmin && roomToken != null && !roomToken.trim().isEmpty()) {
            StealthModeHelper.setEnabled(getContext(), roomToken, this.stealthMode, isAdmin);
        }
        syncStealthUi();
    }

    private void syncStealthUi() {
        if (!isAdmin) {
            stealthMode = false;
            stealthToggleBtn.setVisibility(View.GONE);
            stealthBar.setVisibility(View.GONE);
            composerBar.setBackgroundColor(theme.bgBottomBar);
            inputEdit.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, 1, UiTheme.dp(getContext(), 10)));
            return;
        }
        stealthToggleBtn.setVisibility(View.VISIBLE);
        if (stealthMode) {
            stealthToggleBtn.setText("🔒 隐身中");
            int activeBg = theme.night ? Color.parseColor("#451A03") : Color.parseColor("#FEF3C7");
            int activeBorder = theme.night ? Color.parseColor("#F59E0B") : Color.parseColor("#D97706");
            int activeFg = theme.night ? Color.parseColor("#FDE68A") : Color.parseColor("#B45309");
            stealthToggleBtn.setTextColor(activeFg);
            stealthToggleBtn.setBackground(UiTheme.roundedBordered(activeBg, activeBorder, Math.max(1, UiTheme.dp(getContext(), 1)), UiTheme.dp(getContext(), 8)));
            stealthBar.setVisibility(View.VISIBLE);
            composerBar.setBackgroundColor(theme.night ? Color.parseColor("#2A1A09") : Color.parseColor("#FFFBEB"));
            inputEdit.setBackground(UiTheme.roundedBordered(theme.bgInput, activeBorder, Math.max(1, UiTheme.dp(getContext(), 1)), UiTheme.dp(getContext(), 10)));
            inputEdit.setHint(hasActiveChoiceDraft() ? "隐身补充说明（选填），或直接点发送..." : "隐身发言（仅管理员与项目助手可见）...");
        } else {
            stealthToggleBtn.setText("🔒 隐身");
            stealthToggleBtn.setTextColor(theme.textSecondary);
            stealthToggleBtn.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, 1, UiTheme.dp(getContext(), 8)));
            stealthBar.setVisibility(View.GONE);
            composerBar.setBackgroundColor(theme.bgBottomBar);
            inputEdit.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, 1, UiTheme.dp(getContext(), 10)));
            inputEdit.setHint(hasActiveChoiceDraft() ? "补充说明（选填），或直接点发送..." : "发消息...");
        }
    }

    private boolean hasActiveChoiceDraft() {
        return ChatChoiceHelper.hasPendingDraftEntries(activeChoiceDraft);
    }

    private String makeChoiceCardKey(long msgId, int blockIndex) {
        return roomToken + ":" + msgId + ":" + blockIndex;
    }

    private int countChoiceBlocksForMessage(Models.ChatMessage msg) {
        if (msg == null || msg.content == null || msg.content.isEmpty()) return 0;
        int count = 0;
        for (ChatChoiceHelper.MessageSegment seg : ChatChoiceHelper.parseMessageSegments(msg.content)) {
            if (seg instanceof ChatChoiceHelper.MessageSegment.ChoiceSegment) {
                count++;
            }
        }
        return count;
    }

    private void clearReEditingKeysForMessage(long msgId) {
        if (msgId <= 0L || reEditingChoiceKeys.isEmpty()) return;
        String prefix = roomToken + ":" + msgId + ":";
        reEditingChoiceKeys.removeIf(k -> k != null && k.startsWith(prefix));
    }

    private void syncChoiceDraftUi() {
        if (hasActiveChoiceDraft()) {
            choiceDraftText.setText(ChatChoiceHelper.formatDraftBanner(activeChoiceDraft));
            choiceDraftBar.setVisibility(View.VISIBLE);
            inputEdit.setHint(stealthMode ? "隐身补充说明（选填），或直接点发送..." : "补充说明（选填），或直接点发送...");
        } else {
            choiceDraftText.setText("");
            choiceDraftBar.setVisibility(View.GONE);
            inputEdit.setHint(stealthMode ? "隐身发言（仅管理员与项目助手可见）..." : "发消息...");
        }
        syncActionButtonState(inputEdit.getText().toString());
    }

    public void clearActiveChoiceDraft() {
        ChatChoiceHelper.ActiveChoiceDraft prev = activeChoiceDraft;
        activeChoiceDraft = null;
        if (prev != null) {
            clearReEditingKeysForMessage(prev.getMsgId());
        }
        syncChoiceDraftUi();
        adapter.notifyDataSetChanged();
    }

    private void onChoiceOptionClicked(Models.ChatMessage msg, ChatChoiceHelper.MessageSegment.ChoiceSegment seg, String optionId) {
        if (msg == null || seg == null) return;
        ChatChoiceHelper.ChoiceSelection current = getDraftSelectionForCard(msg.id, seg.getBlockIndex());
        ChatChoiceHelper.ChoiceSelection next = ChatChoiceHelper.toggleOption(
                current,
                optionId,
                seg.getChoice().getMode()
        );
        applyChoiceSelectionUpdate(msg, seg, next);
    }

    private void onChoiceNoneClicked(Models.ChatMessage msg, ChatChoiceHelper.MessageSegment.ChoiceSegment seg) {
        if (msg == null || seg == null) return;
        ChatChoiceHelper.ChoiceSelection current = getDraftSelectionForCard(msg.id, seg.getBlockIndex());
        ChatChoiceHelper.ChoiceSelection next = ChatChoiceHelper.toggleNone(
                current,
                seg.getChoice().getMode()
        );
        applyChoiceSelectionUpdate(msg, seg, next);
    }

    private void applyChoiceSelectionUpdate(
            Models.ChatMessage msg,
            ChatChoiceHelper.MessageSegment.ChoiceSegment seg,
            ChatChoiceHelper.ChoiceSelection next
    ) {
        long prevMsgId = activeChoiceDraft != null ? activeChoiceDraft.getMsgId() : 0L;
        int totalCards = countChoiceBlocksForMessage(msg);
        ChatChoiceHelper.ActiveChoiceDraft updated = ChatChoiceHelper.updateChoiceDraft(
                activeChoiceDraft,
                roomToken,
                msg.id,
                seg.getBlockIndex(),
                seg.getChoice(),
                next,
                totalCards
        );
        if (prevMsgId > 0L && updated != null && updated.getMsgId() != prevMsgId) {
            clearReEditingKeysForMessage(prevMsgId);
        }
        activeChoiceDraft = updated;
        if (hasActiveChoiceDraft()) {
            clearQuote();
            hidePlusPanel();
        }
        syncChoiceDraftUi();
        adapter.notifyDataSetChanged();
    }

    private ChatChoiceHelper.ChoiceSelection getDraftSelectionForCard(long msgId, int blockIndex) {
        return ChatChoiceHelper.getDraftSelection(activeChoiceDraft, msgId, blockIndex);
    }

    private ChatChoiceHelper.ChoiceSelection getAnsweredSelectionForCard(
            Models.ChatMessage msg,
            ChatChoiceHelper.MessageSegment.ChoiceSegment seg,
            int totalChoiceBlocks
    ) {
        if (msg == null || seg == null) return null;
        String storageKey = ChatChoiceHelper.buildStorageKey(roomToken, msg.id, seg.getBlockIndex());
        ChatChoiceHelper.ChoiceSelection inferred = ChatChoiceHelper.inferAnswerFromMessages(
                messages,
                msg.id,
                seg.getChoice(),
                totalChoiceBlocks,
                seg.getBlockIndex()
        );
        ChatChoiceHelper.ChoiceSelection localSubmitted = !storageKey.isEmpty()
                ? submittedChoiceAnswers.get(storageKey)
                : null;
        if (inferred != null && (localSubmitted == null || inferred.getReplyMsgId() >= localSubmitted.getReplyMsgId())) {
            return inferred;
        }
        if (localSubmitted != null) {
            return localSubmitted;
        }
        if (!storageKey.isEmpty()) {
            return ChatChoiceHelper.loadStoredAnswer(getContext(), storageKey, seg.getChoice());
        }
        return null;
    }

    private void startCardReselect(long msgId, int blockIndex) {
        String key = makeChoiceCardKey(msgId, blockIndex);
        reEditingChoiceKeys.add(key);
        if (activeChoiceDraft != null && activeChoiceDraft.getMsgId() != msgId) {
            clearReEditingKeysForMessage(activeChoiceDraft.getMsgId());
            activeChoiceDraft = null;
        }
        syncChoiceDraftUi();
        adapter.notifyDataSetChanged();
    }

    private void cancelCardReselect(long msgId, int blockIndex) {
        String key = makeChoiceCardKey(msgId, blockIndex);
        reEditingChoiceKeys.remove(key);
        activeChoiceDraft = ChatChoiceHelper.removeCardFromChoiceDraft(activeChoiceDraft, msgId, blockIndex);
        syncChoiceDraftUi();
        adapter.notifyDataSetChanged();
    }

    private void submitInputText() {
        hideMentionPanel();
        String txt = inputEdit.getText().toString().trim();
        ChatChoiceHelper.ActiveChoiceDraft choiceDraft = hasActiveChoiceDraft() ? activeChoiceDraft : null;
        if (choiceDraft != null) {
            List<ChatChoiceHelper.ChoiceDraftEntry> entries = ChatChoiceHelper.getOrderedDraftEntries(choiceDraft);
            Models.ChatMessage sourceMsg = null;
            for (Models.ChatMessage m : messages) {
                if (m != null && m.id == choiceDraft.getMsgId()) {
                    sourceMsg = m;
                    break;
                }
            }
            boolean forceIndexTag = sourceMsg != null
                    && ChatChoiceHelper.messageHasDuplicateChoiceTitles(sourceMsg.content);
            String payload = ChatChoiceHelper.formatMultiReplyText(choiceDraft, txt, forceIndexTag);
            if (payload.isEmpty()) return;

            for (ChatChoiceHelper.ChoiceDraftEntry entry : entries) {
                String storageKey = ChatChoiceHelper.buildStorageKey(
                        roomToken,
                        choiceDraft.getMsgId(),
                        entry.getBlockIndex()
                );
                ChatChoiceHelper.ChoiceSelection committed = entry.getSelection();
                if (!storageKey.isEmpty()) {
                    submittedChoiceAnswers.put(storageKey, committed);
                    ChatChoiceHelper.saveStoredAnswer(getContext(), storageKey, committed);
                }
                reEditingChoiceKeys.remove(makeChoiceCardKey(choiceDraft.getMsgId(), entry.getBlockIndex()));
            }
            long replyId = choiceDraft.getMsgId();
            String visibility = resolveCurrentSendVisibility();
            activeChoiceDraft = null;
            syncChoiceDraftUi();
            adapter.notifyDataSetChanged();
            callback.onSendText(payload, replyId, visibility);
            return;
        }

        if (txt.isEmpty()) return;
        String payload = !activeQuotePrefix.isEmpty() ? (activeQuotePrefix + "\n\n" + txt) : txt;
        callback.onSendText(payload, activeQuoteMsgId, resolveCurrentSendVisibility());
    }

    private void syncActionButtonState(String rawText) {
        int action = ChatComposerState.resolveActionButton(rawText, hasActiveChoiceDraft());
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
        hideMentionPanel();
        boolean hasTextOrChoice = ChatComposerState.resolveActionButton(
                inputEdit.getText().toString(),
                hasActiveChoiceDraft()
        ) == ChatComposerState.ACTION_SEND;
        boolean nextOpen = ChatComposerState.panelVisibleAfterToggle(plusPanelVisible, hasTextOrChoice);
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

    public void hideMentionPanel() {
        activeMentionQuery = null;
        if (mentionPanelVisible || mentionPanel.getVisibility() == View.VISIBLE) {
            mentionPanelVisible = false;
            mentionPanel.setVisibility(View.GONE);
        }
    }

    private void rebuildMentionPool() {
        allMentionCandidates.clear();
        allMentionCandidates.addAll(ChatMentionHelper.buildMentionCandidates(roomBotName, messages));
        knownMentionNames.clear();
        for (ChatMentionHelper.MentionCandidate c : allMentionCandidates) {
            knownMentionNames.add(c.getName());
        }
        if (mentionPanelVisible) {
            refreshMentionPicker();
        }
    }

    private void refreshMentionPicker() {
        if (suppressMentionRefresh) return;
        if (inputEdit == null) return;
        CharSequence text = inputEdit.getText();
        int selStart = inputEdit.getSelectionStart();
        int selEnd = inputEdit.getSelectionEnd();
        if (text == null || selStart < 0 || selStart != selEnd) {
            hideMentionPanel();
            return;
        }
        ChatMentionHelper.ActiveMentionQuery query = ChatMentionHelper.findActiveMentionQuery(text, selStart);
        if (query == null) {
            hideMentionPanel();
            return;
        }
        if (allMentionCandidates.isEmpty()) {
            rebuildMentionPool();
        }
        List<ChatMentionHelper.MentionCandidate> matches = ChatMentionHelper.filterCandidates(allMentionCandidates, query.getQuery());
        if (matches.isEmpty()) {
            hideMentionPanel();
            return;
        }
        activeMentionQuery = query;
        filteredMentionCandidates.clear();
        filteredMentionCandidates.addAll(matches);
        mentionAdapter.notifyDataSetChanged();

        int rowH = UiTheme.dp(getContext(), 44);
        int maxH = UiTheme.dp(getContext(), 200);
        int desiredH = Math.min(matches.size() * rowH, maxH);
        ViewGroup.LayoutParams lp = mentionListView.getLayoutParams();
        if (lp != null && lp.height != desiredH) {
            lp.height = desiredH;
            mentionListView.setLayoutParams(lp);
        }
        if (!mentionPanelVisible || mentionPanel.getVisibility() != View.VISIBLE) {
            mentionPanelVisible = true;
            mentionPanel.setVisibility(View.VISIBLE);
        }
    }

    private void onMentionCandidateSelected(ChatMentionHelper.MentionCandidate candidate) {
        if (candidate == null) return;
        ChatMentionHelper.ActiveMentionQuery query = activeMentionQuery;
        String current = inputEdit.getText() != null ? inputEdit.getText().toString() : "";
        if (query == null) {
            int pos = Math.max(0, inputEdit.getSelectionStart());
            query = ChatMentionHelper.findActiveMentionQuery(current, pos);
        }
        if (query == null) {
            hideMentionPanel();
            return;
        }
        ChatMentionHelper.MentionReplacement rep = ChatMentionHelper.applyMentionSelection(
                current,
                query.getMentionStart(),
                query.getCursorPos(),
                candidate.getName()
        );
        suppressMentionRefresh = true;
        try {
            inputEdit.setText(rep.getText());
            int safeCursor = Math.max(0, Math.min(rep.getCursorPos(), inputEdit.getText().length()));
            inputEdit.setSelection(safeCursor);
        } finally {
            suppressMentionRefresh = false;
        }
        hideMentionPanel();
        inputEdit.requestFocus();
    }

    public boolean handleBackPress() {
        if (mentionPanelVisible) {
            hideMentionPanel();
            return true;
        }
        if (ChatComposerState.shouldConsumeBackPress(plusPanelVisible)) {
            hidePlusPanel();
            return true;
        }
        return false;
    }

    public void configure(String roomToken, String title, String subtitle, boolean isAdmin) {
        this.roomToken = roomToken != null ? roomToken : "";
        this.isAdmin = isAdmin;
        this.roomBotName = ChatMentionHelper.DEFAULT_BOT_NAME;
        this.roomBaseTitle = (title != null && !title.trim().isEmpty()) ? title.trim() : "会话";
        this.roomMemberCount = 0;
        this.roomMembers.clear();
        this.roomAssistant = null;
        this.stealthMode = isAdmin && StealthModeHelper.isEnabled(getContext(), this.roomToken);
        expandedSystemNoticeIds.clear();
        activeChoiceDraft = null;
        reEditingChoiceKeys.clear();
        applyTitleDisplay();
        hideMentionPanel();
        clearQuote();
        syncChoiceDraftUi();
        syncStealthUi();
        rebuildMentionPool();
    }

    public boolean removeMessageById(long messageId) {
        if (messageId <= 0L) return false;
        boolean removed = false;
        for (int i = messages.size() - 1; i >= 0; i--) {
            Models.ChatMessage m = messages.get(i);
            if (m != null && m.id == messageId) {
                messages.remove(i);
                removed = true;
            }
        }
        if (activeQuoteMsgId == messageId) {
            clearQuote();
        }
        if (removed) {
            rebuildMentionPool();
            adapter.notifyDataSetChanged();
        }
        return removed;
    }

    private void toggleSystemNoticeExpanded(String noticeKey, boolean isLastItem) {
        boolean wasAtBottom = ChatAutoScrollPolicy.resolveEffectiveAtBottom(
                pinnedToBottom,
                isCurrentlyNearBottom(),
                autoScrollInFlight
        );
        boolean nowExpanded = SystemNoticeHelper.toggleExpanded(expandedSystemNoticeIds, noticeKey);
        adapter.notifyDataSetChanged();
        if (nowExpanded && isLastItem && wasAtBottom) {
            pinnedToBottom = true;
            scheduleScrollToTrueBottom();
        }
    }

    public void setBotName(String botName) {
        String clean = (botName != null && !botName.trim().isEmpty())
                ? botName.trim()
                : ChatMentionHelper.DEFAULT_BOT_NAME;
        if (!clean.equals(this.roomBotName)) {
            this.roomBotName = clean;
            rebuildMentionPool();
            adapter.notifyDataSetChanged();
        }
    }

    public void setSelfMentionNames(List<String> names) {
        selfMentionNames.clear();
        if (names != null) {
            selfMentionNames.addAll(names);
        }
        adapter.notifyDataSetChanged();
    }

    public void updateRoomMeta(String title, String botName) {
        updateRoomMeta(title, botName, roomMemberCount);
    }

    public void updateRoomMeta(String title, String botName, int memberCount) {
        if (title != null && !title.trim().isEmpty()) {
            roomBaseTitle = title.trim();
        }
        if (memberCount > 0) {
            roomMemberCount = memberCount;
        }
        applyTitleDisplay();
        setBotName(botName);
    }

    public void updateRoomMemberCount(int memberCount) {
        roomMemberCount = Math.max(0, memberCount);
        applyTitleDisplay();
    }

    public void setRoomMembers(List<Models.RoomMember> members) {
        setRoomMembers(members, this.roomAssistant);
    }

    public void setRoomMembers(List<Models.RoomMember> members, Models.RoomMember assistant) {
        roomMembers.clear();
        if (isAdmin && members != null) {
            roomMembers.addAll(members);
        }
        roomAssistant = isAdmin ? assistant : null;
        adapter.notifyDataSetChanged();
    }

    public String getRoomBaseTitle() {
        return roomBaseTitle;
    }

    private void applyTitleDisplay() {
        titleView.setText(roomBaseTitle);
        if (roomMemberCount > 0) {
            titleCountView.setText("(" + roomMemberCount + ")");
            titleCountView.setVisibility(View.VISIBLE);
        } else {
            titleCountView.setText("");
            titleCountView.setVisibility(View.GONE);
        }
        titleView.setContentDescription(RoomMembersHelper.formatRoomTitleWithCount(roomBaseTitle, roomMemberCount));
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
        rebuildMentionPool();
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
        rebuildMentionPool();
        adapter.notifyDataSetChanged();
        listView.setSelectionFromTop(firstVisiblePos + unique.size(), firstTop);
    }

    public void appendOrUpdateMessage(Models.ChatMessage msg) {
        appendOrUpdateMessage(msg, false);
    }

    public void appendOrUpdateMessage(Models.ChatMessage msg, boolean forceScrollToBottom) {
        mergeIncomingSseMessage(msg, forceScrollToBottom);
    }

    public ChatSendStateHelper.MergeIncomingResult mergeIncomingSseMessage(
            Models.ChatMessage msg,
            boolean forceScrollToBottom
    ) {
        if (msg == null) {
            return new ChatSendStateHelper.MergeIncomingResult(new ArrayList<>(messages), null, null, false);
        }
        boolean wasAtBottom = ChatAutoScrollPolicy.resolveEffectiveAtBottom(
                pinnedToBottom,
                isCurrentlyNearBottom(),
                autoScrollInFlight
        );
        boolean shouldScroll = ChatAutoScrollPolicy.shouldAutoScrollOnIncoming(wasAtBottom, forceScrollToBottom);

        ChatSendStateHelper.MergeIncomingResult res =
                ChatSendStateHelper.mergeIncomingServerMessage(messages, msg, isMine(msg));
        messages.clear();
        messages.addAll(res.getMessages());
        rebuildMentionPool();

        if (shouldScroll) {
            pinnedToBottom = true;
            userScrollActive = false;
        }
        adapter.notifyDataSetChanged();
        if (shouldScroll) {
            scheduleScrollToTrueBottom();
        }
        return res;
    }

    public void appendOptimisticMessage(Models.ChatMessage msg) {
        if (msg == null) return;
        messages.add(msg);
        rebuildMentionPool();
        pinnedToBottom = true;
        userScrollActive = false;
        adapter.notifyDataSetChanged();
        scheduleScrollToTrueBottom();
    }

    public void replaceLocalMessageWithServer(String localId, Models.ChatMessage serverMsg) {
        if (serverMsg == null) return;
        boolean wasAtBottom = ChatAutoScrollPolicy.resolveEffectiveAtBottom(
                pinnedToBottom,
                isCurrentlyNearBottom(),
                autoScrollInFlight
        );
        List<Models.ChatMessage> updated = ChatSendStateHelper.reconcileSendSuccess(messages, localId != null ? localId : "", serverMsg);
        messages.clear();
        messages.addAll(updated);
        rebuildMentionPool();
        adapter.notifyDataSetChanged();
        if (wasAtBottom) {
            pinnedToBottom = true;
            scheduleScrollToTrueBottom();
        }
    }

    public void markLocalMessageState(String localId, int sendState, String failReason) {
        if (localId == null || localId.isEmpty()) return;
        boolean changed = false;
        for (Models.ChatMessage m : messages) {
            if (localId.equals(m.localId)) {
                m.sendState = sendState;
                m.failReason = failReason != null ? failReason : "";
                changed = true;
                break;
            }
        }
        if (changed) {
            adapter.notifyDataSetChanged();
        }
    }

    public void removeLocalMessage(String localId) {
        if (localId == null || localId.isEmpty()) return;
        boolean removed = false;
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (localId.equals(messages.get(i).localId)) {
                messages.remove(i);
                removed = true;
                break;
            }
        }
        if (removed) {
            rebuildMentionPool();
            adapter.notifyDataSetChanged();
        }
    }

    public void mergeServerMessages(List<Models.ChatMessage> serverList, boolean forceScrollToBottom) {
        boolean wasAtBottom = ChatAutoScrollPolicy.resolveEffectiveAtBottom(
                pinnedToBottom,
                isCurrentlyNearBottom(),
                autoScrollInFlight
        );
        boolean hadMessages = !messages.isEmpty();
        List<Models.ChatMessage> merged = ChatSendStateHelper.mergeServerMessagesPreservingLocal(
                messages,
                serverList != null ? serverList : new ArrayList<>()
        );
        messages.clear();
        messages.addAll(merged);
        rebuildMentionPool();
        boolean shouldScroll = forceScrollToBottom || (!hadMessages && !messages.isEmpty()) || wasAtBottom;
        if (shouldScroll) {
            pinnedToBottom = true;
            userScrollActive = false;
        }
        adapter.notifyDataSetChanged();
        if (shouldScroll && !messages.isEmpty()) {
            scheduleScrollToTrueBottom();
        }
    }

    public Models.ChatMessage findLocalMessage(String localId) {
        if (localId == null || localId.isEmpty()) return null;
        for (Models.ChatMessage m : messages) {
            if (localId.equals(m.localId)) return m;
        }
        return null;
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
        // Optimistic sending (v2.5.3): never lock composer controls while messages are in flight.
    }

    public void clearInput() {
        hideMentionPanel();
        inputEdit.setText("");
        clearQuote();
        activeChoiceDraft = null;
        syncChoiceDraftUi();
    }

    public long getOldestMessageId() {
        return ChatSendStateHelper.extractOldestServerId(messages);
    }

    public long getLatestMessageId() {
        return ChatSendStateHelper.extractLatestServerId(messages);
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

    private void loadLocalThumbnailAsync(String localPath) {
        if (localPath == null || localPath.trim().isEmpty()) return;
        final String cacheKey = "localfile://" + localPath;
        Bitmap cached = thumbCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            return;
        }
        synchronized (loadingUrls) {
            if (loadingUrls.contains(cacheKey)) return;
            loadingUrls.add(cacheKey);
        }
        imgPool.execute(() -> {
            try {
                File f = new File(localPath);
                if (f.isFile()) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(localPath, opts);
                    int sample = 1;
                    int maxDim = Math.max(opts.outWidth, opts.outHeight);
                    while (maxDim / sample > 540) {
                        sample *= 2;
                    }
                    BitmapFactory.Options decOpts = new BitmapFactory.Options();
                    decOpts.inSampleSize = sample;
                    decOpts.inPreferredConfig = Bitmap.Config.RGB_565;
                    Bitmap bmp = BitmapFactory.decodeFile(localPath, decOpts);
                    if (bmp != null) {
                        thumbCache.put(cacheKey, bmp);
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
            } finally {
                synchronized (loadingUrls) {
                    loadingUrls.remove(cacheKey);
                }
            }
        });
    }

    private static final class MentionCandidateAdapter extends BaseAdapter {
        private final ChatView owner;

        MentionCandidateAdapter(ChatView owner) {
            this.owner = owner;
        }

        @Override
        public int getCount() {
            return owner.filteredMentionCandidates.size();
        }

        @Override
        public Object getItem(int position) {
            return owner.filteredMentionCandidates.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Context ctx = parent.getContext();
            UiTheme theme = owner.theme;
            ChatMentionHelper.MentionCandidate c = owner.filteredMentionCandidates.get(position);

            LinearLayout outer = new LinearLayout(ctx);
            outer.setOrientation(LinearLayout.VERTICAL);
            outer.setBackgroundColor(theme.bgCard);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 7));
            outer.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 43)));

            ChatAvatarHelper.AvatarSpec av = ChatAvatarHelper.resolve(c.getName(), c.getSenderRoleRaw(), false);
            TextView avatarTv = new TextView(ctx);
            avatarTv.setText(av.getLabel());
            avatarTv.setTextSize(11);
            avatarTv.setTypeface(Typeface.DEFAULT_BOLD);
            avatarTv.setTextColor(Color.WHITE);
            avatarTv.setGravity(Gravity.CENTER);
            avatarTv.setBackground(UiTheme.rounded(av.getColorArgb(), UiTheme.dp(ctx, 6)));
            int avSz = UiTheme.dp(ctx, 28);
            LayoutParams avLp = new LayoutParams(avSz, avSz);
            avLp.rightMargin = UiTheme.dp(ctx, 10);
            row.addView(avatarTv, avLp);

            TextView nameTv = new TextView(ctx);
            nameTv.setText(c.getName());
            nameTv.setTextSize(14);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);
            nameTv.setTextColor(theme.textPrimary);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(nameTv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView roleTv = new TextView(ctx);
            roleTv.setText(c.getRole().getBadgeLabel());
            roleTv.setTextSize(10);
            roleTv.setTypeface(Typeface.DEFAULT_BOLD);
            int pillBg;
            int pillText;
            if (c.getRole() == ChatMentionHelper.MentionRole.AI) {
                pillBg = theme.assistantBadgeBg;
                pillText = theme.assistantBadgeText;
            } else if (c.getRole() == ChatMentionHelper.MentionRole.OFFICIAL) {
                pillBg = theme.officialBadgeBg;
                pillText = theme.officialBadgeText;
            } else {
                pillBg = theme.night ? Color.parseColor("#2D333B") : Color.parseColor("#F1F5F9");
                pillText = theme.textSecondary;
            }
            roleTv.setTextColor(pillText);
            roleTv.setBackground(UiTheme.rounded(pillBg, UiTheme.dp(ctx, 4)));
            roleTv.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 2));
            LayoutParams rLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.leftMargin = UiTheme.dp(ctx, 8);
            row.addView(roleTv, rLp);

            View div = new View(ctx);
            div.setBackgroundColor(theme.divider);
            LayoutParams dLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            dLp.leftMargin = UiTheme.dp(ctx, 52);
            outer.addView(div, dLp);

            return outer;
        }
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

            if (msg.isSystemNotice()) {
                LinearLayout sysWrap = new LinearLayout(ctx);
                sysWrap.setOrientation(LinearLayout.VERTICAL);
                sysWrap.setGravity(Gravity.CENTER_HORIZONTAL);
                sysWrap.setPadding(UiTheme.dp(ctx, 26), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 26), UiTheme.dp(ctx, 6));

                String noticeKey = SystemNoticeHelper.noticeKey(msg, position);
                boolean expanded = owner.expandedSystemNoticeIds.contains(noticeKey);
                boolean isLastItem = position == owner.messages.size() - 1;
                String noticeBody = msg.content != null ? msg.content.trim() : "";

                LinearLayout capsule = new LinearLayout(ctx);
                capsule.setOrientation(LinearLayout.VERTICAL);
                capsule.setGravity(Gravity.CENTER_HORIZONTAL);
                capsule.setBackground(UiTheme.rounded(theme.bubbleSystem, UiTheme.dp(ctx, 10)));
                capsule.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 6));
                sysWrap.addView(capsule, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView sysTv = new TextView(ctx);
                sysTv.setTextSize(12);
                sysTv.setLineSpacing(UiTheme.dpf(ctx, 2f), 1.12f);
                sysTv.setTextColor(theme.textSecondary);
                sysTv.setLinkTextColor(theme.night ? Color.parseColor("#60A5FA") : Color.parseColor("#2563EB"));
                sysTv.setGravity(Gravity.START);
                if (expanded) {
                    sysTv.setMaxLines(Integer.MAX_VALUE);
                    sysTv.setEllipsize(null);
                } else {
                    sysTv.setMaxLines(SystemNoticeHelper.COLLAPSED_MAX_LINES);
                    sysTv.setEllipsize(TextUtils.TruncateAt.END);
                }
                MarkdownRenderer.renderSystemNotice(sysTv, noticeBody, theme);
                capsule.addView(sysTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView toggleTv = new TextView(ctx);
                toggleTv.setText(expanded ? SystemNoticeHelper.COLLAPSE_LABEL : SystemNoticeHelper.EXPAND_LABEL);
                toggleTv.setTextSize(11);
                toggleTv.setTypeface(Typeface.DEFAULT_BOLD);
                toggleTv.setTextColor(theme.night ? Color.parseColor("#60A5FA") : Color.parseColor("#2563EB"));
                toggleTv.setGravity(Gravity.CENTER);
                toggleTv.setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 1));

                boolean initialToggleVisible = expanded || SystemNoticeHelper.needsCollapseByTextHeuristic(noticeBody);
                toggleTv.setVisibility(initialToggleVisible ? View.VISIBLE : View.GONE);
                capsule.addView(toggleTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                OnClickListener toggleListener = v -> owner.toggleSystemNoticeExpanded(noticeKey, isLastItem);
                if (initialToggleVisible) {
                    capsule.setOnClickListener(toggleListener);
                    sysTv.setOnClickListener(toggleListener);
                    toggleTv.setOnClickListener(toggleListener);
                }

                // Refine expand/collapse visibility using actual post-layout line count & ellipsis metrics
                sysTv.post(() -> {
                    Layout layout = sysTv.getLayout();
                    if (layout == null) return;
                    int lineCount = layout.getLineCount();
                    int lastVisibleLine = Math.min(lineCount, SystemNoticeHelper.COLLAPSED_MAX_LINES) - 1;
                    int ellipsisCount = lastVisibleLine >= 0 ? layout.getEllipsisCount(lastVisibleLine) : 0;
                    boolean showToggle = SystemNoticeHelper.shouldShowToggle(expanded, lineCount, ellipsisCount);
                    toggleTv.setVisibility(showToggle ? View.VISIBLE : View.GONE);
                    if (showToggle) {
                        capsule.setOnClickListener(toggleListener);
                        sysTv.setOnClickListener(toggleListener);
                        toggleTv.setOnClickListener(toggleListener);
                    } else {
                        capsule.setOnClickListener(null);
                        sysTv.setOnClickListener(null);
                        toggleTv.setOnClickListener(null);
                        capsule.setClickable(false);
                    }
                });

                return sysWrap;
            }

            boolean mine = owner.isMine(msg);
            String sender = (msg.senderName != null && !msg.senderName.trim().isEmpty())
                    ? msg.senderName.trim()
                    : (mine ? "我" : "对方");
            String textBody = msg.content != null ? msg.content.trim() : "";
            boolean hasText = !textBody.isEmpty();
            boolean hasAtt = msg.hasAttachment();
            boolean isImageAtt = hasAtt && msg.isImageAttachment();
            boolean mentionsMe = !mine && hasText
                    && ChatMentionHelper.mentionsCurrentUser(textBody, owner.selfMentionNames, owner.knownMentionNames);

            // Outer horizontal row: [Peer Avatar] [Content Column] OR [Content Column] [Self Avatar]
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.TOP);
            int rowPadH = UiTheme.dp(ctx, ChatBubbleLayoutHelper.ROW_HORIZONTAL_PADDING_DP);
            row.setPadding(rowPadH, UiTheme.dp(ctx, 8), rowPadH, UiTheme.dp(ctx, 6));

            ChatAvatarHelper.AvatarSpec avSpec = ChatAvatarHelper.resolve(sender, msg.senderRole, mine);
            TextView avatarView = new TextView(ctx);
            avatarView.setText(avSpec.getLabel());
            avatarView.setTextSize(13);
            avatarView.setTypeface(Typeface.DEFAULT_BOLD);
            avatarView.setTextColor(Color.WHITE);
            avatarView.setGravity(Gravity.CENTER);
            avatarView.setBackground(UiTheme.rounded(avSpec.getColorArgb(), UiTheme.dp(ctx, 8)));
            int avSz = UiTheme.dp(ctx, 36);
            LayoutParams avLp = new LayoutParams(avSz, avSz);
            avLp.topMargin = UiTheme.dp(ctx, 2);
            if (mine) {
                avLp.leftMargin = UiTheme.dp(ctx, 8);
            } else {
                avLp.rightMargin = UiTheme.dp(ctx, 8);
            }

            LinearLayout contentCol = new LinearLayout(ctx);
            contentCol.setOrientation(LinearLayout.VERTICAL);
            contentCol.setGravity(mine ? Gravity.END : Gravity.START);
            LayoutParams colLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

            if (mine) {
                row.addView(contentCol, colLp);
                row.addView(avatarView, avLp);
            } else {
                row.addView(avatarView, avLp);
                row.addView(contentCol, colLp);
            }

            // Meta row: senderName + role badge ([官方] / [项目助手]) + MM-dd HH:mm + [@提到了你]
            LinearLayout metaRow = new LinearLayout(ctx);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            LayoutParams metaLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            metaLp.bottomMargin = UiTheme.dp(ctx, 5);
            contentCol.addView(metaRow, metaLp);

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

            if (msg.isAdminOnly()) {
                TextView stealthTag = new TextView(ctx);
                stealthTag.setText("🔒 仅内部可见");
                stealthTag.setTextSize(10);
                stealthTag.setTypeface(Typeface.DEFAULT_BOLD);
                int stBg = theme.night ? Color.parseColor("#451A03") : Color.parseColor("#FEF3C7");
                int stFg = theme.night ? Color.parseColor("#FBBF24") : Color.parseColor("#B45309");
                stealthTag.setTextColor(stFg);
                stealthTag.setBackground(UiTheme.rounded(stBg, UiTheme.dp(ctx, 4)));
                stealthTag.setPadding(UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1));
                LayoutParams stLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                stLp.leftMargin = UiTheme.dp(ctx, 6);
                metaRow.addView(stealthTag, stLp);
            }

            if (mentionsMe) {
                TextView atMeTv = new TextView(ctx);
                atMeTv.setText("@提到了你");
                atMeTv.setTextSize(10);
                atMeTv.setTypeface(Typeface.DEFAULT_BOLD);
                int atMeBg = theme.night ? Color.parseColor("#5C1D1D") : Color.parseColor("#FEE2E2");
                int atMeFg = theme.night ? Color.parseColor("#FCA5A5") : Color.parseColor("#DC2626");
                atMeTv.setTextColor(atMeFg);
                atMeTv.setBackground(UiTheme.rounded(atMeBg, UiTheme.dp(ctx, 4)));
                atMeTv.setPadding(UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1));
                LayoutParams amLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                amLp.leftMargin = UiTheme.dp(ctx, 6);
                metaRow.addView(atMeTv, amLp);
            }

            boolean showLeftStatus = mine && msg.isLocalPendingOrFailed();
            boolean hasTextBubble = hasText || (!hasAtt);
            boolean hasChoice = hasText && ChatChoiceHelper.hasChoiceBlocks(textBody);
            boolean hasTable = hasText && MarkdownTableParser.hasMarkdownTable(textBody);
            boolean fullWidthText = hasTextBubble && (hasChoice || hasTable || MarkdownPreviewFormatter.needsFullBubbleWidth(textBody));

            LinearLayout bodyHost = contentCol;
            if (showLeftStatus) {
                LinearLayout statusRow = new LinearLayout(ctx);
                statusRow.setOrientation(LinearLayout.HORIZONTAL);
                statusRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
                int statusRowWidth = fullWidthText
                        ? ViewGroup.LayoutParams.MATCH_PARENT
                        : ViewGroup.LayoutParams.WRAP_CONTENT;
                contentCol.addView(statusRow, new LayoutParams(statusRowWidth, ViewGroup.LayoutParams.WRAP_CONTENT));

                View indicator = buildSendStatusIndicator(ctx, msg);
                statusRow.addView(indicator);

                LinearLayout bodyHolder = new LinearLayout(ctx);
                bodyHolder.setOrientation(LinearLayout.VERTICAL);
                bodyHolder.setGravity(Gravity.END);
                LayoutParams bhLp = fullWidthText
                        ? new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        : new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                statusRow.addView(bodyHolder, bhLp);
                bodyHost = bodyHolder;
            }

            // Text bubble (only when text is present; pure image messages NEVER get wrapped in a green bubble!)
            if (hasTextBubble) {
                int widthMode = fullWidthText ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;

                LinearLayout bubble = new LinearLayout(ctx);
                bubble.setOrientation(LinearLayout.VERTICAL);
                if (msg.isAdminOnly()) {
                    GradientDrawable stealthBg = new GradientDrawable();
                    stealthBg.setColor(mine ? theme.bubbleMine : theme.bubbleOther);
                    stealthBg.setCornerRadius(UiTheme.dp(ctx, 10));
                    int dashBorder = theme.night ? Color.parseColor("#F59E0B") : Color.parseColor("#D97706");
                    stealthBg.setStroke(
                            Math.max(2, UiTheme.dp(ctx, 1)),
                            dashBorder,
                            UiTheme.dpf(ctx, 5f),
                            UiTheme.dpf(ctx, 3f)
                    );
                    bubble.setBackground(stealthBg);
                } else if (mentionsMe) {
                    int accentBorder = theme.night ? Color.parseColor("#D97706") : Color.parseColor("#F59E0B");
                    bubble.setBackground(UiTheme.roundedBordered(
                            theme.bubbleOther,
                            accentBorder,
                            Math.max(1, UiTheme.dp(ctx, 1)),
                            UiTheme.dp(ctx, 10)));
                } else {
                    bubble.setBackground(UiTheme.rounded(mine ? theme.bubbleMine : theme.bubbleOther, UiTheme.dp(ctx, 10)));
                }
                bubble.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 9));
                LayoutParams bLp = new LayoutParams(widthMode, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (!showLeftStatus) {
                    ChatBubbleLayoutHelper.BubbleMarginsDp bubbleMargins =
                            ChatBubbleLayoutHelper.resolveTextBubbleMarginsDp(mine, fullWidthText);
                    bLp.leftMargin = UiTheme.dp(ctx, bubbleMargins.getLeftMarginDp());
                    bLp.rightMargin = UiTheme.dp(ctx, bubbleMargins.getRightMarginDp());
                }
                bodyHost.addView(bubble, bLp);

                CopyTextLongClickListener copyListener = new CopyTextLongClickListener(ctx, textBody);
                if (hasChoice) {
                    bubble.setOnLongClickListener(copyListener);
                    List<ChatChoiceHelper.MessageSegment> segments = ChatChoiceHelper.parseMessageSegments(textBody);
                    int choiceBlockCount = 0;
                    for (ChatChoiceHelper.MessageSegment s : segments) {
                        if (s instanceof ChatChoiceHelper.MessageSegment.ChoiceSegment) {
                            choiceBlockCount++;
                        }
                    }
                    for (int sIdx = 0; sIdx < segments.size(); sIdx++) {
                        ChatChoiceHelper.MessageSegment seg = segments.get(sIdx);
                        if (seg instanceof ChatChoiceHelper.MessageSegment.MarkdownSegment) {
                            String mdPart = ((ChatChoiceHelper.MessageSegment.MarkdownSegment) seg).getContent();
                            addMarkdownOrTableBlock(ctx, bubble, mdPart, theme, mine, copyListener, sIdx > 0);
                        } else if (seg instanceof ChatChoiceHelper.MessageSegment.ChoiceSegment) {
                            ChatChoiceHelper.MessageSegment.ChoiceSegment cSeg =
                                    (ChatChoiceHelper.MessageSegment.ChoiceSegment) seg;
                            View cardView = buildNativeChoiceCard(ctx, msg, cSeg, choiceBlockCount, theme);
                            LayoutParams cardLp = new LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                            );
                            if (sIdx > 0) cardLp.topMargin = UiTheme.dp(ctx, 8);
                            bubble.addView(cardView, cardLp);
                        }
                    }
                } else if (!hasTable) {
                    TextView bodyTv = new TextView(ctx);
                    bodyTv.setTextSize(15);
                    bodyTv.setLineSpacing(UiTheme.dpf(ctx, 3f), 1.08f);
                    bodyTv.setTextColor(mine && !theme.night ? Color.parseColor("#0F172A") : theme.textPrimary);
                    bodyTv.setLinkTextColor(mine && !theme.night ? Color.parseColor("#0B57D0") : Color.parseColor("#60A5FA"));
                    MarkdownRenderer.renderChatBubble(
                            bodyTv,
                            textBody,
                            theme,
                            mine,
                            owner.knownMentionNames,
                            owner.selfMentionNames
                    );
                    bodyTv.setOnLongClickListener(copyListener);
                    bubble.addView(bodyTv, new LayoutParams(widthMode, ViewGroup.LayoutParams.WRAP_CONTENT));
                } else {
                    bubble.setOnLongClickListener(copyListener);
                    addMarkdownOrTableBlock(ctx, bubble, textBody, theme, mine, copyListener, false);
                }
            }

            // Attachment rendering: clean rounded image thumbnail (NO outer green bubble) OR clean file card
            if (hasAtt) {
                String attUrl = msg.resolvedAttachmentUrl(owner.roomToken);
                String localPath = msg.localAttachmentPath != null ? msg.localAttachmentPath.trim() : "";
                boolean useLocalImage = isImageAtt && attUrl.isEmpty() && !localPath.isEmpty();
                OnClickListener openListener = new AttachmentClickListener(owner.callback, msg);

                if (isImageAtt && (!attUrl.isEmpty() || useLocalImage)) {
                    String cacheKey = useLocalImage ? ("localfile://" + localPath) : attUrl;
                    Bitmap cached = owner.thumbCache.get(cacheKey);
                    int maxW = UiTheme.dp(ctx, 200);
                    int maxH = UiTheme.dp(ctx, 250);
                    int minDim = UiTheme.dp(ctx, 96);
                    int[] dims = (cached != null && !cached.isRecycled())
                            ? Models.computeThumbnailSize(cached.getWidth(), cached.getHeight(), maxW, maxH, minDim)
                            : new int[]{UiTheme.dp(ctx, 165), UiTheme.dp(ctx, 126)};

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
                        if (useLocalImage) {
                            owner.loadLocalThumbnailAsync(localPath);
                        } else {
                            owner.loadThumbnailAsync(ctx, attUrl);
                        }
                    }
                    imgCard.addView(iv, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                    if (cached == null || cached.isRecycled()) {
                        TextView loadingHint = new TextView(ctx);
                        loadingHint.setText(useLocalImage ? "正在准备图片..." : "图片加载中...");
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
                    bodyHost.addView(imgCard, icLp);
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
                    fnTv.setMaxWidth(UiTheme.dp(ctx, ChatBubbleLayoutHelper.FILE_CARD_TITLE_MAX_WIDTH_DP));
                    fnTv.setSingleLine(true);
                    fnTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                    infoCol.addView(fnTv, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    String sizeStr = Models.formatFileSize(msg.attachmentSize);
                    String actionHint = msg.isSending() ? "正在发送..." : (msg.isFailed() ? "发送失败" : "点击预览");
                    TextView hintTv = new TextView(ctx);
                    hintTv.setText((sizeStr.isEmpty() ? "" : (sizeStr + " · ")) + actionHint);
                    hintTv.setTextSize(11);
                    hintTv.setTextColor(msg.isFailed() ? Color.parseColor("#FA5151") : theme.textSecondary);
                    LayoutParams htLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    htLp.topMargin = UiTheme.dp(ctx, 2);
                    infoCol.addView(hintTv, htLp);

                    LayoutParams fcLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (hasText) fcLp.topMargin = UiTheme.dp(ctx, 6);
                    if (!showLeftStatus) {
                        ChatBubbleLayoutHelper.BubbleMarginsDp fileMargins =
                                ChatBubbleLayoutHelper.resolveFileCardMarginsDp(mine);
                        fcLp.leftMargin = UiTheme.dp(ctx, fileMargins.getLeftMarginDp());
                        fcLp.rightMargin = UiTheme.dp(ctx, fileMargins.getRightMarginDp());
                    }
                    bodyHost.addView(fileCard, fcLp);
                }
            }

            // Subtle "引用回复" + admin-only read receipt badge below delivered messages only
            if (!msg.isLocalPendingOrFailed()) {
                LinearLayout footerRow = new LinearLayout(ctx);
                footerRow.setOrientation(LinearLayout.HORIZONTAL);
                footerRow.setGravity(Gravity.CENTER_VERTICAL);
                LayoutParams frLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                frLp.topMargin = UiTheme.dp(ctx, 2);

                TextView quoteBtn = new TextView(ctx);
                quoteBtn.setText("引用回复");
                quoteBtn.setTextSize(12);
                quoteBtn.setTextColor(theme.textMuted);
                quoteBtn.setPadding(UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 2));
                quoteBtn.setOnClickListener(new QuoteClickListener(owner, msg));

                TextView receiptBadge = null;
                if (owner.isAdmin
                        && ReadReceiptHelper.shouldShowMessageReadStatus(true, msg, owner.roomMembers, owner.roomAssistant)) {
                    ReadReceiptHelper.MessageReadSummary summary =
                            ReadReceiptHelper.computeMessageReadSummary(msg, owner.roomMembers, owner.roomAssistant);
                    if (summary.getTotal() > 0 && !summary.getLabel().isEmpty()) {
                        receiptBadge = new TextView(ctx);
                        receiptBadge.setText(summary.getLabel());
                        receiptBadge.setTextSize(11);
                        receiptBadge.setTypeface(Typeface.DEFAULT_BOLD);
                        int bgColor;
                        int fgColor;
                        if (summary.getStatus() == ReadReceiptHelper.ReadStatus.ALL) {
                            bgColor = theme.night ? Color.parseColor("#133A29") : Color.parseColor("#E6F8EE");
                            fgColor = theme.night ? Color.parseColor("#34D399") : Color.parseColor("#07C160");
                        } else if (summary.getStatus() == ReadReceiptHelper.ReadStatus.PARTIAL) {
                            bgColor = theme.night ? Color.parseColor("#133A29") : Color.parseColor("#ECFDF5");
                            fgColor = theme.night ? Color.parseColor("#34D399") : Color.parseColor("#059669");
                        } else {
                            bgColor = theme.night ? Color.parseColor("#252B33") : Color.parseColor("#EEF2F6");
                            fgColor = theme.night ? Color.parseColor("#94A3B8") : Color.parseColor("#64748B");
                        }
                        receiptBadge.setTextColor(fgColor);
                        receiptBadge.setBackground(UiTheme.rounded(bgColor, UiTheme.dp(ctx, 10)));
                        receiptBadge.setPadding(UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 2));
                        receiptBadge.setContentDescription("消息已读状态：" + summary.getLabel() + "，点击查看详情");
                        receiptBadge.setOnClickListener(v -> {
                            if (owner.callback != null) {
                                owner.callback.onReadReceiptClick(msg);
                            }
                        });
                    }
                }

                TextView deleteBtn = null;
                if (owner.isAdmin && msg.isServerMessage()) {
                    deleteBtn = new TextView(ctx);
                    deleteBtn.setText("删除");
                    deleteBtn.setTextSize(12);
                    deleteBtn.setTextColor(theme.night ? Color.parseColor("#F87171") : Color.parseColor("#DC2626"));
                    deleteBtn.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 2));
                    deleteBtn.setOnClickListener(v -> {
                        if (owner.callback != null) {
                            owner.callback.onDeleteMessage(msg);
                        }
                    });
                }

                if (mine) {
                    if (deleteBtn != null) {
                        footerRow.addView(deleteBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    }
                    footerRow.addView(quoteBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    if (receiptBadge != null) {
                        LayoutParams rbLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rbLp.leftMargin = UiTheme.dp(ctx, 8);
                        footerRow.addView(receiptBadge, rbLp);
                    }
                } else {
                    if (receiptBadge != null) {
                        LayoutParams rbLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rbLp.rightMargin = UiTheme.dp(ctx, 8);
                        footerRow.addView(receiptBadge, rbLp);
                    }
                    footerRow.addView(quoteBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    if (deleteBtn != null) {
                        footerRow.addView(deleteBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    }
                }

                contentCol.addView(footerRow, frLp);
            }

            return row;
        }

        private View buildSendStatusIndicator(Context ctx, Models.ChatMessage msg) {
            if (msg.isSending()) {
                ProgressBar pb = new ProgressBar(ctx);
                pb.setIndeterminate(true);
                int sz = UiTheme.dp(ctx, 18);
                LayoutParams lp = new LayoutParams(sz, sz);
                lp.rightMargin = UiTheme.dp(ctx, 8);
                pb.setLayoutParams(lp);
                pb.setContentDescription("正在发送");
                return pb;
            }
            // WeChat-style red circle exclamation icon (#FA5151) with >= 36dp clickable hit target
            FrameLayout hitArea = new FrameLayout(ctx);
            int hitSz = UiTheme.dp(ctx, 36);
            LayoutParams hLp = new LayoutParams(hitSz, hitSz);
            hLp.rightMargin = UiTheme.dp(ctx, 2);
            hitArea.setLayoutParams(hLp);
            hitArea.setContentDescription("发送失败，点击重新发送或删除");
            hitArea.setOnClickListener(v -> {
                if (owner.callback != null) {
                    owner.callback.onFailedMessageClick(msg);
                }
            });

            TextView badge = new TextView(ctx);
            badge.setText("!");
            badge.setTextSize(13);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setTextColor(Color.WHITE);
            badge.setGravity(Gravity.CENTER);
            int circleSz = UiTheme.dp(ctx, 22);
            badge.setBackground(UiTheme.rounded(Color.parseColor("#FA5151"), circleSz / 2));
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(circleSz, circleSz);
            bLp.gravity = Gravity.CENTER;
            hitArea.addView(badge, bLp);
            return hitArea;
        }

        private void addMarkdownOrTableBlock(
                Context ctx,
                LinearLayout bubble,
                String markdown,
                UiTheme theme,
                boolean mine,
                OnLongClickListener copyListener,
                boolean addTopMargin
        ) {
            if (markdown == null || markdown.trim().isEmpty()) return;
            if (!MarkdownTableParser.hasMarkdownTable(markdown)) {
                TextView partTv = new TextView(ctx);
                partTv.setTextSize(15);
                partTv.setLineSpacing(UiTheme.dpf(ctx, 3f), 1.08f);
                partTv.setTextColor(mine && !theme.night ? Color.parseColor("#0F172A") : theme.textPrimary);
                partTv.setLinkTextColor(mine && !theme.night ? Color.parseColor("#0B57D0") : Color.parseColor("#60A5FA"));
                MarkdownRenderer.renderChatBubble(
                        partTv,
                        markdown,
                        theme,
                        mine,
                        owner.knownMentionNames,
                        owner.selfMentionNames
                );
                partTv.setOnLongClickListener(copyListener);
                LayoutParams partLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (addTopMargin) partLp.topMargin = UiTheme.dp(ctx, 8);
                bubble.addView(partTv, partLp);
                return;
            }
            List<MarkdownTableParser.Block> blocks = MarkdownTableParser.parse(markdown);
            for (int bIdx = 0; bIdx < blocks.size(); bIdx++) {
                MarkdownTableParser.Block blk = blocks.get(bIdx);
                if (blk instanceof MarkdownTableParser.TextBlock) {
                    TextView partTv = new TextView(ctx);
                    partTv.setTextSize(15);
                    partTv.setLineSpacing(UiTheme.dpf(ctx, 3f), 1.08f);
                    partTv.setTextColor(mine && !theme.night ? Color.parseColor("#0F172A") : theme.textPrimary);
                    partTv.setLinkTextColor(mine && !theme.night ? Color.parseColor("#0B57D0") : Color.parseColor("#60A5FA"));
                    MarkdownRenderer.renderChatBubble(
                            partTv,
                            ((MarkdownTableParser.TextBlock) blk).getMarkdown(),
                            theme,
                            mine,
                            owner.knownMentionNames,
                            owner.selfMentionNames
                    );
                    partTv.setOnLongClickListener(copyListener);
                    LayoutParams partLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (addTopMargin || bIdx > 0) partLp.topMargin = UiTheme.dp(ctx, 8);
                    bubble.addView(partTv, partLp);
                } else if (blk instanceof MarkdownTableParser.TableBlock) {
                    final MarkdownTableParser.TableBlock tb = (MarkdownTableParser.TableBlock) blk;
                    View tableCard = MarkdownTableViewBuilder.buildInlineTableCard(
                            ctx,
                            tb,
                            theme,
                            mine,
                            false,
                            v -> DocumentViewerActivity.openMarkdownTable(ctx, "表格查看", tb.getRawMarkdown()),
                            copyListener
                    );
                    LayoutParams tblLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (addTopMargin || bIdx > 0) tblLp.topMargin = UiTheme.dp(ctx, 8);
                    bubble.addView(tableCard, tblLp);
                }
            }
        }

        private View buildNativeChoiceCard(
                Context ctx,
                Models.ChatMessage msg,
                ChatChoiceHelper.MessageSegment.ChoiceSegment seg,
                int totalChoiceBlocks,
                UiTheme theme
        ) {
            ChatChoiceHelper.ChoiceSpec choice = seg.getChoice();
            boolean isMultiple = choice.isMultiple();
            String cardKey = owner.makeChoiceCardKey(msg.id, seg.getBlockIndex());
            boolean reEditing = owner.reEditingChoiceKeys.contains(cardKey);
            ChatChoiceHelper.ChoiceSelection answered = owner.getAnsweredSelectionForCard(msg, seg, totalChoiceBlocks);
            boolean isAnswered = answered != null && answered.isActive();
            boolean isLocked = isAnswered && !reEditing;
            ChatChoiceHelper.ChoiceSelection draftSel = owner.getDraftSelectionForCard(msg.id, seg.getBlockIndex());
            boolean isActivelyEditing = !isLocked && draftSel != null && draftSel.isActive();
            ChatChoiceHelper.ChoiceSelection displayed = isLocked
                    ? answered
                    : (draftSel != null ? draftSel : ChatChoiceHelper.createEmptySelection());

            Set<String> selectedIds = new HashSet<>(displayed.getSelectedIds());
            boolean noneSelected = displayed.getSelectedNone();

            int cardFill = theme.night ? Color.parseColor("#1D1F24") : Color.parseColor("#F8FAFC");
            int cardBorder = isActivelyEditing ? theme.accentGreen : theme.divider;
            int softGreenBg = theme.night ? Color.parseColor("#123721") : Color.parseColor("#ECFDF5");
            int softGreenText = theme.night ? Color.parseColor("#4ADE80") : Color.parseColor("#059669");
            int borderMuted = theme.night ? Color.parseColor("#3F4450") : Color.parseColor("#CBD5E1");

            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(UiTheme.roundedBordered(
                    cardFill,
                    cardBorder,
                    Math.max(1, UiTheme.dp(ctx, 1)),
                    UiTheme.dp(ctx, 10)
            ));
            card.setPadding(UiTheme.dp(ctx, 11), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 11), UiTheme.dp(ctx, 10));

            // Header row: title + mode badge (left) | answered/reselect or cancel (right)
            LinearLayout headRow = new LinearLayout(ctx);
            headRow.setOrientation(LinearLayout.HORIZONTAL);
            headRow.setGravity(Gravity.CENTER_VERTICAL);
            card.addView(headRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout titleGroup = new LinearLayout(ctx);
            titleGroup.setOrientation(LinearLayout.HORIZONTAL);
            titleGroup.setGravity(Gravity.CENTER_VERTICAL);
            headRow.addView(titleGroup, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView titleTv = new TextView(ctx);
            titleTv.setText(choice.getTitle());
            titleTv.setTextSize(14.5f);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            titleTv.setTextColor(theme.textPrimary);
            titleGroup.addView(titleTv, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView modeTag = new TextView(ctx);
            modeTag.setText(isMultiple ? "多选" : "单选");
            modeTag.setTextSize(11);
            modeTag.setTypeface(Typeface.DEFAULT_BOLD);
            modeTag.setTextColor(softGreenText);
            modeTag.setBackground(UiTheme.rounded(softGreenBg, UiTheme.dp(ctx, 8)));
            modeTag.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 2));
            LayoutParams mtLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mtLp.leftMargin = UiTheme.dp(ctx, 6);
            titleGroup.addView(modeTag, mtLp);

            if (isLocked) {
                TextView answeredTag = new TextView(ctx);
                answeredTag.setText("✓ 已回复");
                answeredTag.setTextSize(11);
                answeredTag.setTypeface(Typeface.DEFAULT_BOLD);
                answeredTag.setTextColor(softGreenText);
                answeredTag.setBackground(UiTheme.rounded(softGreenBg, UiTheme.dp(ctx, 8)));
                answeredTag.setPadding(UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 2));
                LayoutParams atLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                atLp.leftMargin = UiTheme.dp(ctx, 6);
                headRow.addView(answeredTag, atLp);

                TextView reselectBtn = new TextView(ctx);
                reselectBtn.setText("重选");
                reselectBtn.setTextSize(11.5f);
                reselectBtn.setTextColor(theme.textSecondary);
                reselectBtn.setBackground(UiTheme.roundedBordered(
                        theme.bgCard,
                        borderMuted,
                        Math.max(1, UiTheme.dp(ctx, 1)),
                        UiTheme.dp(ctx, 6)
                ));
                reselectBtn.setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 2));
                reselectBtn.setOnClickListener(v -> owner.startCardReselect(msg.id, seg.getBlockIndex()));
                LayoutParams rbLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rbLp.leftMargin = UiTheme.dp(ctx, 6);
                headRow.addView(reselectBtn, rbLp);
            } else if (isAnswered && reEditing) {
                TextView cancelBtn = new TextView(ctx);
                cancelBtn.setText("取消");
                cancelBtn.setTextSize(11.5f);
                cancelBtn.setTextColor(theme.textSecondary);
                cancelBtn.setBackground(UiTheme.roundedBordered(
                        theme.bgCard,
                        borderMuted,
                        Math.max(1, UiTheme.dp(ctx, 1)),
                        UiTheme.dp(ctx, 6)
                ));
                cancelBtn.setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 2), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 2));
                cancelBtn.setOnClickListener(v -> owner.cancelCardReselect(msg.id, seg.getBlockIndex()));
                LayoutParams cbLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cbLp.leftMargin = UiTheme.dp(ctx, 6);
                headRow.addView(cancelBtn, cbLp);
            }

            // Options list (strictly NO submit button and NO custom input inside card)
            List<ChatChoiceHelper.ChoiceOption> options = choice.getOptions();
            for (int i = 0; i < options.size(); i++) {
                final ChatChoiceHelper.ChoiceOption opt = options.get(i);
                boolean isSelected = selectedIds.contains(opt.getId());
                View optRow = buildChoiceOptionRow(
                        ctx,
                        isMultiple,
                        opt.getId(),
                        opt.getLabel(),
                        opt.getDesc(),
                        false,
                        isSelected,
                        isLocked,
                        theme,
                        softGreenBg,
                        borderMuted
                );
                if (!isLocked) {
                    optRow.setOnClickListener(v -> owner.onChoiceOptionClicked(msg, seg, opt.getId()));
                }
                LayoutParams oLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                oLp.topMargin = UiTheme.dp(ctx, i == 0 ? 9 : 7);
                card.addView(optRow, oLp);
            }

            if (choice.getAllowNone()) {
                View noneRow = buildChoiceOptionRow(
                        ctx,
                        isMultiple,
                        null,
                        choice.getNoneLabel(),
                        "",
                        true,
                        noneSelected,
                        isLocked,
                        theme,
                        softGreenBg,
                        borderMuted
                );
                if (!isLocked) {
                    noneRow.setOnClickListener(v -> owner.onChoiceNoneClicked(msg, seg));
                }
                LayoutParams nLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                nLp.topMargin = UiTheme.dp(ctx, 7);
                card.addView(noneRow, nLp);
            }

            return card;
        }

        private View buildChoiceOptionRow(
                Context ctx,
                boolean isMultiple,
                String optId,
                String label,
                String desc,
                boolean isNoneRow,
                boolean selected,
                boolean locked,
                UiTheme theme,
                int softGreenBg,
                int borderMuted
        ) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 9));
            row.setMinimumHeight(UiTheme.dp(ctx, 42));

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(UiTheme.dp(ctx, 8));
            bg.setColor(selected ? softGreenBg : theme.bgCard);
            int strokePx = Math.max(1, UiTheme.dp(ctx, selected ? 1 : 1));
            if (isNoneRow && !selected) {
                bg.setStroke(strokePx, borderMuted, UiTheme.dpf(ctx, 5f), UiTheme.dpf(ctx, 3f));
            } else {
                bg.setStroke(strokePx, selected ? theme.accentGreen : theme.divider);
            }
            row.setBackground(bg);
            if (locked && !selected) {
                row.setAlpha(0.58f);
            }

            // Radio or Checkbox indicator
            int indSz = UiTheme.dp(ctx, 18);
            FrameLayout indicator = new FrameLayout(ctx);
            GradientDrawable indBg = new GradientDrawable();
            if (isMultiple) {
                indBg.setCornerRadius(UiTheme.dp(ctx, 4));
                indBg.setColor(selected ? theme.accentGreen : theme.bgCard);
                indBg.setStroke(Math.max(1, UiTheme.dp(ctx, 1)), selected ? theme.accentGreen : borderMuted);
            } else {
                indBg.setShape(GradientDrawable.OVAL);
                indBg.setColor(theme.bgCard);
                indBg.setStroke(Math.max(2, UiTheme.dp(ctx, 1)), selected ? theme.accentGreen : borderMuted);
            }
            indicator.setBackground(indBg);

            if (selected) {
                if (isMultiple) {
                    TextView check = new TextView(ctx);
                    check.setText("✓");
                    check.setTextSize(11);
                    check.setTypeface(Typeface.DEFAULT_BOLD);
                    check.setTextColor(Color.WHITE);
                    check.setGravity(Gravity.CENTER);
                    FrameLayout.LayoutParams ckLp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                    indicator.addView(check, ckLp);
                } else {
                    View dot = new View(ctx);
                    dot.setBackground(UiTheme.circle(theme.accentGreen));
                    int dotSz = UiTheme.dp(ctx, 9);
                    FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(dotSz, dotSz);
                    dLp.gravity = Gravity.CENTER;
                    indicator.addView(dot, dLp);
                }
            }
            LayoutParams indLp = new LayoutParams(indSz, indSz);
            indLp.rightMargin = UiTheme.dp(ctx, 9);
            row.addView(indicator, indLp);

            // Option letter/id tag for regular options
            if (optId != null && !optId.isEmpty()) {
                TextView idTag = new TextView(ctx);
                idTag.setText(optId);
                idTag.setTextSize(11.5f);
                idTag.setTypeface(Typeface.DEFAULT_BOLD);
                idTag.setGravity(Gravity.CENTER);
                idTag.setTextColor(selected ? Color.WHITE : theme.textSecondary);
                idTag.setBackground(UiTheme.rounded(
                        selected ? theme.accentGreen : theme.bgSecondary,
                        UiTheme.dp(ctx, 5)
                ));
                idTag.setMinWidth(UiTheme.dp(ctx, 20));
                idTag.setPadding(UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 1));
                LayoutParams idLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                idLp.rightMargin = UiTheme.dp(ctx, 8);
                row.addView(idTag, idLp);
            }

            // Label + optional description
            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            row.addView(textCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView labelTv = new TextView(ctx);
            labelTv.setText(label);
            labelTv.setTextSize(14);
            labelTv.setTextColor(isNoneRow && !selected ? theme.textSecondary : theme.textPrimary);
            if (selected) {
                labelTv.setTypeface(Typeface.DEFAULT_BOLD);
            }
            textCol.addView(labelTv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            if (desc != null && !desc.isEmpty()) {
                TextView descTv = new TextView(ctx);
                descTv.setText(desc);
                descTv.setTextSize(12);
                descTv.setTextColor(theme.textMuted);
                LayoutParams dLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dLp.topMargin = UiTheme.dp(ctx, 2);
                textCol.addView(descTv, dLp);
            }

            return row;
        }
    }
}
