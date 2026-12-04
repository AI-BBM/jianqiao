package cn.aibbm.webchat;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ChatView extends LinearLayout {
    public interface Callback {
        void onBackClick();
        void onRefreshClick();
        void onLoadMoreClick(long beforeId);
        void onSendText(String text);
        void onPickAttachment();
        void onOpenAttachment(Models.ChatMessage msg);
    }

    private final UiTheme theme;
    private final Callback callback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService imgPool = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> thumbCache = new LruCache<>(24);
    private final Set<String> loadingUrls = new HashSet<>();

    private final TextView titleView;
    private final TextView subtitleView;
    private final Button loadMoreBtn;
    private final ListView listView;
    private final EditText inputEdit;
    private final Button sendBtn;
    private final Button attachBtn;
    private final MessageAdapter adapter;

    private final List<Models.ChatMessage> messages = new ArrayList<>();
    private String roomToken = "";
    private boolean isAdmin = false;
    private boolean hasMore = false;

    public ChatView(Context ctx, UiTheme theme, Callback callback) {
        super(ctx);
        this.theme = theme;
        this.callback = callback;

        setOrientation(LinearLayout.VERTICAL);
        setBackgroundColor(theme.bgPrimary);

        // Header bar
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(theme.bgHeader);
        header.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 10));
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button backBtn = new Button(ctx);
        backBtn.setText("← 返回");
        backBtn.setTextSize(13);
        backBtn.setAllCaps(false);
        backBtn.setTextColor(theme.textPrimary);
        backBtn.setBackground(UiTheme.rounded(theme.bgInput, UiTheme.dp(ctx, 8)));
        backBtn.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 4));
        backBtn.setMinWidth(0);
        backBtn.setMinimumWidth(0);
        backBtn.setMinHeight(0);
        backBtn.setMinimumHeight(0);
        backBtn.setOnClickListener(v -> callback.onBackClick());
        header.addView(backBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 34)));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(UiTheme.dp(ctx, 10), 0, UiTheme.dp(ctx, 10), 0);
        header.addView(titleCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        titleView = new TextView(ctx);
        titleView.setText("会话");
        titleView.setTextSize(16);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(theme.textPrimary);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleView);

        subtitleView = new TextView(ctx);
        subtitleView.setTextSize(11);
        subtitleView.setTextColor(theme.textSecondary);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(subtitleView);

        Button refreshBtn = new Button(ctx);
        refreshBtn.setText("刷新");
        refreshBtn.setTextSize(12);
        refreshBtn.setAllCaps(false);
        refreshBtn.setTextColor(theme.textPrimary);
        refreshBtn.setBackground(UiTheme.rounded(theme.bgInput, UiTheme.dp(ctx, 8)));
        refreshBtn.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 4));
        refreshBtn.setMinWidth(0);
        refreshBtn.setMinimumWidth(0);
        refreshBtn.setMinHeight(0);
        refreshBtn.setMinimumHeight(0);
        refreshBtn.setOnClickListener(v -> callback.onRefreshClick());
        header.addView(refreshBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 34)));

        View topDiv = new View(ctx);
        topDiv.setBackgroundColor(theme.divider);
        addView(topDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 1)));

        // Message list with "Load more" header
        listView = new ListView(ctx);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setBackgroundColor(theme.bgPrimary);
        listView.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);

        LinearLayout headerWrap = new LinearLayout(ctx);
        headerWrap.setGravity(Gravity.CENTER);
        headerWrap.setPadding(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 4));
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
        headerWrap.addView(loadMoreBtn);
        listView.addHeaderView(headerWrap, null, false);

        adapter = new MessageAdapter(this);
        listView.setAdapter(adapter);
        addView(listView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View botDiv = new View(ctx);
        botDiv.setBackgroundColor(theme.divider);
        addView(botDiv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 1)));

        // Bottom composer
        LinearLayout composer = new LinearLayout(ctx);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.BOTTOM);
        composer.setBackgroundColor(theme.bgHeader);
        composer.setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 8));
        addView(composer, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        attachBtn = new Button(ctx);
        attachBtn.setText("+");
        attachBtn.setTextSize(20);
        attachBtn.setTextColor(theme.textPrimary);
        attachBtn.setBackground(UiTheme.rounded(theme.bgInput, UiTheme.dp(ctx, 10)));
        attachBtn.setPadding(0, 0, 0, 0);
        attachBtn.setMinWidth(0);
        attachBtn.setMinimumWidth(0);
        attachBtn.setOnClickListener(v -> callback.onPickAttachment());
        LayoutParams attLp = new LayoutParams(UiTheme.dp(ctx, 40), UiTheme.dp(ctx, 40));
        attLp.rightMargin = UiTheme.dp(ctx, 8);
        composer.addView(attachBtn, attLp);

        inputEdit = new EditText(ctx);
        inputEdit.setHint("输入消息...");
        inputEdit.setTextSize(15);
        inputEdit.setTextColor(theme.textPrimary);
        inputEdit.setHintTextColor(theme.textMuted);
        inputEdit.setMaxLines(4);
        inputEdit.setImeOptions(EditorInfo.IME_ACTION_SEND);
        inputEdit.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 10)));
        inputEdit.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8));
        LayoutParams editLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        editLp.rightMargin = UiTheme.dp(ctx, 8);
        composer.addView(inputEdit, editLp);

        sendBtn = new Button(ctx);
        sendBtn.setText("发送");
        sendBtn.setTextSize(14);
        sendBtn.setTypeface(Typeface.DEFAULT_BOLD);
        sendBtn.setAllCaps(false);
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 10)));
        sendBtn.setPadding(UiTheme.dp(ctx, 14), 0, UiTheme.dp(ctx, 14), 0);
        sendBtn.setMinWidth(0);
        sendBtn.setMinimumWidth(0);
        sendBtn.setOnClickListener(v -> {
            String txt = inputEdit.getText().toString().trim();
            if (!txt.isEmpty()) {
                callback.onSendText(txt);
            }
        });
        composer.addView(sendBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 40)));
    }

    public void configure(String roomToken, String title, String subtitle, boolean isAdmin) {
        this.roomToken = roomToken != null ? roomToken : "";
        this.isAdmin = isAdmin;
        titleView.setText(title != null && !title.isEmpty() ? title : "会话");
        subtitleView.setText(subtitle != null ? subtitle : "");
        subtitleView.setVisibility(subtitle != null && !subtitle.isEmpty() ? View.VISIBLE : View.GONE);
    }

    public String getRoomToken() {
        return roomToken;
    }

    public void setMessages(List<Models.ChatMessage> list, boolean scrollToBottom) {
        messages.clear();
        if (list != null) {
            messages.addAll(list);
        }
        adapter.notifyDataSetChanged();
        if (scrollToBottom && !messages.isEmpty()) {
            listView.post(() -> listView.setSelection(adapter.getCount()));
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
        messages.addAll(0, unique);
        adapter.notifyDataSetChanged();
        listView.setSelection(unique.size());
    }

    public void appendOrUpdateMessage(Models.ChatMessage msg) {
        if (msg == null) return;
        for (int i = 0; i < messages.size(); i++) {
            if (msg.id > 0 && messages.get(i).id == msg.id) {
                messages.set(i, msg);
                adapter.notifyDataSetChanged();
                return;
            }
        }
        messages.add(msg);
        adapter.notifyDataSetChanged();
        listView.post(() -> listView.setSelection(adapter.getCount()));
    }

    public void setHasMore(boolean hasMore) {
        this.hasMore = hasMore;
        loadMoreBtn.setVisibility(hasMore ? View.VISIBLE : View.GONE);
    }

    public void setSending(boolean sending) {
        sendBtn.setEnabled(!sending);
        attachBtn.setEnabled(!sending);
        sendBtn.setAlpha(sending ? 0.6f : 1.0f);
    }

    public void clearInput() {
        inputEdit.setText("");
    }

    public long getOldestMessageId() {
        if (messages.isEmpty()) return 0L;
        return messages.get(0).id;
    }

    public long getLatestMessageId() {
        if (messages.isEmpty()) return 0L;
        return messages.get(messages.size() - 1).id;
    }

    public void destroy() {
        imgPool.shutdownNow();
    }

    private boolean isMine(Models.ChatMessage msg) {
        if (msg == null) return false;
        if (isAdmin) {
            return "staff".equalsIgnoreCase(msg.senderRole) || "admin".equalsIgnoreCase(msg.senderRole);
        }
        return "customer".equalsIgnoreCase(msg.senderRole) || "user".equalsIgnoreCase(msg.senderRole);
    }

    private void loadThumbnailAsync(Context ctx, String url, ImageView target) {
        Bitmap cached = thumbCache.get(url);
        if (cached != null) {
            target.setImageBitmap(cached);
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
                    while (maxDim / sample > 720) {
                        sample *= 2;
                    }
                    BitmapFactory.Options decOpts = new BitmapFactory.Options();
                    decOpts.inSampleSize = sample;
                    Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, decOpts);
                    if (bmp != null) {
                        thumbCache.put(url, bmp);
                        mainHandler.post(adapter::notifyDataSetChanged);
                    }
                }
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
            wrapper.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 6));

            if ("system".equalsIgnoreCase(msg.senderRole)) {
                wrapper.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView sysTv = new TextView(ctx);
                sysTv.setText(msg.content);
                sysTv.setTextSize(12);
                sysTv.setTextColor(theme.textSecondary);
                sysTv.setBackground(UiTheme.rounded(theme.bubbleSystem, UiTheme.dp(ctx, 12)));
                sysTv.setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 4));
                wrapper.addView(sysTv);
                return wrapper;
            }

            boolean mine = owner.isMine(msg);
            wrapper.setGravity(mine ? Gravity.END : Gravity.START);

            String meta = (msg.senderName != null && !msg.senderName.isEmpty() ? msg.senderName : (mine ? "我" : "对方"));
            String ts = Models.formatTimestamp(msg.createdAt);
            if (!ts.isEmpty()) {
                meta = meta + " · " + ts;
            }

            TextView metaTv = new TextView(ctx);
            metaTv.setText(meta);
            metaTv.setTextSize(11);
            metaTv.setTextColor(theme.textMuted);
            metaTv.setPadding(UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 4), UiTheme.dp(ctx, 3));
            wrapper.addView(metaTv);

            LinearLayout bubble = new LinearLayout(ctx);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setBackground(UiTheme.rounded(mine ? theme.bubbleMine : theme.bubbleOther, UiTheme.dp(ctx, 12)));
            int padH = UiTheme.dp(ctx, 12);
            int padV = UiTheme.dp(ctx, 9);
            bubble.setPadding(padH, padV, padH, padV);
            LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (mine) {
                bLp.leftMargin = UiTheme.dp(ctx, 56);
            } else {
                bLp.rightMargin = UiTheme.dp(ctx, 56);
            }
            wrapper.addView(bubble, bLp);

            if (msg.content != null && !msg.content.trim().isEmpty()) {
                TextView bodyTv = new TextView(ctx);
                bodyTv.setText(msg.content.trim());
                bodyTv.setTextSize(15);
                bodyTv.setTextColor(mine && !theme.night ? Color.parseColor("#0F172A") : theme.textPrimary);
                bodyTv.setTextIsSelectable(true);
                bubble.addView(bodyTv);
            }

            if (msg.hasAttachment()) {
                String attUrl = msg.resolvedAttachmentUrl(owner.roomToken);
                OnClickListener openListener = new AttachmentClickListener(owner.callback, msg);
                if (msg.isImageAttachment() && !attUrl.isEmpty()) {
                    ImageView iv = new ImageView(ctx);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    iv.setBackgroundColor(theme.bgInput);
                    LayoutParams ivLp = new LayoutParams(UiTheme.dp(ctx, 180), UiTheme.dp(ctx, 140));
                    ivLp.topMargin = (msg.content != null && !msg.content.trim().isEmpty()) ? UiTheme.dp(ctx, 6) : 0;
                    bubble.addView(iv, ivLp);
                    owner.loadThumbnailAsync(ctx, attUrl, iv);
                    iv.setOnClickListener(openListener);
                }

                LinearLayout fileCard = new LinearLayout(ctx);
                fileCard.setOrientation(LinearLayout.VERTICAL);
                fileCard.setBackground(UiTheme.roundedBordered(theme.bgSecondary, theme.divider, UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 8)));
                fileCard.setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 8));
                LayoutParams fcLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                fcLp.topMargin = UiTheme.dp(ctx, 6);
                bubble.addView(fileCard, fcLp);

                TextView fnTv = new TextView(ctx);
                String name = (msg.attachmentName != null && !msg.attachmentName.isEmpty()) ? msg.attachmentName : "附件文件";
                fnTv.setText("[附件] " + name);
                fnTv.setTextSize(13);
                fnTv.setTypeface(Typeface.DEFAULT_BOLD);
                fnTv.setTextColor(theme.textPrimary);
                fileCard.addView(fnTv);

                String sizeStr = Models.formatFileSize(msg.attachmentSize);
                TextView hintTv = new TextView(ctx);
                hintTv.setText((sizeStr.isEmpty() ? "" : (sizeStr + " · ")) + "点击打开/下载");
                hintTv.setTextSize(11);
                hintTv.setTextColor(theme.textSecondary);
                fileCard.addView(hintTv);

                fileCard.setOnClickListener(openListener);
            }

            return wrapper;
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
}
