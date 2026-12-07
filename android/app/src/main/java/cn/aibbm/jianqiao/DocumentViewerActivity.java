package cn.aibbm.jianqiao;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Insets;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.pdf.PdfRenderer;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DocumentViewerActivity extends Activity {
    public static final String EXTRA_URL = "doc_extra_url";
    public static final String EXTRA_NAME = "doc_extra_name";
    public static final String EXTRA_MIME = "doc_extra_mime";
    public static final String EXTRA_LOCAL_PATH = "doc_extra_local_path";
    public static final String EXTRA_TABLE_MARKDOWN = "doc_extra_table_markdown";

    private static final int MAX_TEXT_PREVIEW_BYTES = 2 * 1024 * 1024;
    private static final int MENU_ID_SAVE_GALLERY = 1;
    private static final int MENU_ID_SAVE_DOWNLOADS = 2;
    private static final int MENU_ID_OPEN_EXTERNAL = 3;

    private static final class RawImageMeta {
        final int rawWidth;
        final int rawHeight;
        final int exifOrientation;

        RawImageMeta(int rawWidth, int rawHeight, int exifOrientation) {
            this.rawWidth = rawWidth;
            this.rawHeight = rawHeight;
            this.exifOrientation = exifOrientation;
        }
    }

    public static void openMarkdownTable(Context ctx, String title, String tableMarkdown) {
        if (ctx == null || tableMarkdown == null || tableMarkdown.trim().isEmpty()) return;
        Intent i = new Intent(ctx, DocumentViewerActivity.class);
        i.putExtra(EXTRA_TABLE_MARKDOWN, tableMarkdown);
        i.putExtra(EXTRA_NAME, (title != null && !title.trim().isEmpty()) ? title.trim() : "表格全屏查看");
        if (!(ctx instanceof Activity)) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        ctx.startActivity(i);
    }

    public static void openAttachment(Context ctx, String url, String fileName, String mimeType) {
        Intent i = new Intent(ctx, DocumentViewerActivity.class);
        i.putExtra(EXTRA_URL, url != null ? url : "");
        i.putExtra(EXTRA_NAME, fileName != null ? fileName : "");
        i.putExtra(EXTRA_MIME, mimeType != null ? mimeType : "");
        if (!(ctx instanceof Activity)) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        ctx.startActivity(i);
    }

    public static void openLocalFile(Context ctx, File file, String displayName, String mimeType) {
        Intent i = new Intent(ctx, DocumentViewerActivity.class);
        i.putExtra(EXTRA_LOCAL_PATH, file != null ? file.getAbsolutePath() : "");
        i.putExtra(EXTRA_NAME, displayName != null ? displayName : (file != null ? file.getName() : ""));
        i.putExtra(EXTRA_MIME, mimeType != null ? mimeType : "");
        if (!(ctx instanceof Activity)) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        ctx.startActivity(i);
    }

    private static final class DownloadCacheHandler implements FileDownloader.CacheCallback {
        private final DocumentViewerActivity act;

        DownloadCacheHandler(DocumentViewerActivity act) {
            this.act = act;
        }

        @Override
        public void onSuccess(File file, String resolvedName, String resolvedMime, boolean fromCache) {
            act.uiHandler.post(() -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                act.onFileReady(file, resolvedName, resolvedMime, fromCache);
            });
        }

        @Override
        public void onError(String message) {
            act.uiHandler.post(() -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                act.showErrorCard(message != null ? message : "附件下载失败");
            });
        }
    }

    private static final class PdfSwipeHandler implements ZoomableImageView.OnHorizontalSwipeListener {
        private final DocumentViewerActivity act;

        PdfSwipeHandler(DocumentViewerActivity act) {
            this.act = act;
        }

        @Override
        public void onSwipeNext() {
            if (act.pdfPageIndex + 1 < act.pdfPageCount) act.showPdfPage(act.pdfPageIndex + 1);
        }

        @Override
        public void onSwipePrev() {
            if (act.pdfPageIndex > 0) act.showPdfPage(act.pdfPageIndex - 1);
        }
    }

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioPool = Executors.newSingleThreadExecutor();
    private final Object pdfLock = new Object();

    private UiTheme theme;
    private LinearLayout headerBar;
    private View headerDivider;
    private TextView titleView;
    private TextView subtitleView;
    private Button shareBtn;
    private Button moreBtn;
    private FrameLayout contentContainer;
    private LinearLayout loadingPanel;
    private TextView loadingText;
    private MarkdownTableParser.TableFullscreenConfig tableFullscreenConfig;

    private File currentFile;
    private String currentDisplayName = "";
    private String currentMime = "*/*";
    private volatile boolean isSavingToGallery = false;
    private volatile boolean isSavingToDownloads = false;

    // PDF state
    private ParcelFileDescriptor pdfPfd;
    private PdfRenderer pdfRenderer;
    private int pdfPageIndex = 0;
    private int pdfPageCount = 0;
    private final LruCache<Integer, Bitmap> pdfCache = new LruCache<>(5);
    private ZoomableImageView pdfImageView;
    private TextView pdfPageIndicator;
    private Button pdfPrevBtn;
    private Button pdfNextBtn;

    // Animated drawable & HD zoomable image view refs for cleanup
    private AnimatedImageDrawable activeAnimatedDrawable;
    private ZoomableImageView activeZoomImageView;

    // Native spreadsheet (.xlsx / .csv) viewer state (zero WebView)
    private static final float SPREADSHEET_MIN_FONT_SP = 11f;
    private static final float SPREADSHEET_MAX_FONT_SP = 18f;
    private XlsxParser.WorkbookData activeWorkbook;
    private int activeSheetIndex = 0;
    private float spreadsheetFontSp = 13f;
    private boolean spreadsheetLandscape = false;
    private LinearLayout spreadsheetSheetTabsRow;
    private TextView spreadsheetStatsView;
    private TextView spreadsheetFontSizeView;
    private Button spreadsheetOrientBtn;
    private FrameLayout spreadsheetGridHost;

    // Native in-app video player state (TextureView + MediaPlayer, zero WebView)
    private boolean isVideoMode = false;
    private File activeVideoFile;
    private FrameLayout videoStage;
    private TextureView videoTextureView;
    private Surface videoSurface;
    private MediaPlayer videoMediaPlayer;
    private ProgressBar videoLoadingSpinner;
    private LinearLayout videoControlsPanel;
    private Button videoPlayPauseBtn;
    private Button videoMuteBtn;
    private Button videoOrientationBtn;
    private SeekBar videoSeekBar;
    private TextView videoTimeView;
    private int videoWidth = 0;
    private int videoHeight = 0;
    private long videoDurationMs = 0L;
    private long videoSavedPositionMs = 0L;
    private boolean videoPrepared = false;
    private boolean videoCompleted = false;
    private boolean videoMuted = false;
    private boolean videoLandscape = false;
    private boolean videoControlsVisible = true;
    private boolean videoUserSeeking = false;
    private AudioManager videoAudioManager;
    private AudioFocusRequest videoAudioFocusRequest;

    private final Runnable videoProgressTick = new Runnable() {
        @Override
        public void run() {
            if (!isVideoMode || videoMediaPlayer == null || !videoPrepared) return;
            try {
                if (!videoUserSeeking) {
                    long pos = Math.max(0L, videoMediaPlayer.getCurrentPosition());
                    videoSavedPositionMs = pos;
                    updateVideoProgressUi(pos, videoDurationMs);
                }
                if (videoMediaPlayer.isPlaying()) {
                    uiHandler.postDelayed(this, VideoPlaybackHelper.PROGRESS_POLL_INTERVAL_MS);
                }
            } catch (Exception ignored) {}
        }
    };

    private final Runnable videoAutoHideControls = () -> {
        if (!isVideoMode || videoMediaPlayer == null || !videoPrepared) return;
        try {
            if (videoMediaPlayer.isPlaying() && !videoUserSeeking && videoControlsVisible) {
                setVideoControlsVisible(false);
            }
        } catch (Exception ignored) {}
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String initialTableMd = getIntent() != null ? getIntent().getStringExtra(EXTRA_TABLE_MARKDOWN) : null;
        tableFullscreenConfig = MarkdownTableParser.resolveFullscreenConfig(initialTableMd);
        if (tableFullscreenConfig.getForceSensorLandscape()) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else if (tableFullscreenConfig.getLockPortrait()) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }

        boolean night = isSystemNightMode();
        theme = new UiTheme(night);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgPrimary);

        // Top toolbar (hidden in fullscreen table mode)
        headerBar = new LinearLayout(this);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setBackgroundColor(theme.bgHeader);
        headerBar.setPadding(UiTheme.dp(this, 10), UiTheme.dp(this, 10), UiTheme.dp(this, 10), UiTheme.dp(this, 10));
        root.addView(headerBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button backBtn = makeToolbarButton("← 返回", v -> finish());
        headerBar.addView(backBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 34)));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(UiTheme.dp(this, 8), 0, UiTheme.dp(this, 8), 0);
        headerBar.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        titleView = new TextView(this);
        titleView.setText("文档预览");
        titleView.setTextSize(15);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(theme.textPrimary);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleCol.addView(titleView);

        subtitleView = new TextView(this);
        subtitleView.setTextSize(11);
        subtitleView.setTextColor(theme.textSecondary);
        subtitleView.setSingleLine(true);
        titleCol.addView(subtitleView);

        shareBtn = makePrimaryToolbarButton("分享", v -> shareCurrentFile());
        shareBtn.setEnabled(false);
        shareBtn.setAlpha(0.45f);
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                UiTheme.dp(this, 34)
        );
        shareLp.rightMargin = UiTheme.dp(this, 6);
        headerBar.addView(shareBtn, shareLp);

        moreBtn = makeToolbarButton("⋯", this::showMoreActionsMenu);
        moreBtn.setTextSize(16);
        moreBtn.setTypeface(Typeface.DEFAULT_BOLD);
        moreBtn.setGravity(Gravity.CENTER);
        moreBtn.setPadding(0, 0, 0, 0);
        moreBtn.setContentDescription("更多操作");
        moreBtn.setEnabled(false);
        moreBtn.setAlpha(0.45f);
        headerBar.addView(moreBtn, new LinearLayout.LayoutParams(UiTheme.dp(this, 36), UiTheme.dp(this, 34)));

        headerDivider = new View(this);
        headerDivider.setBackgroundColor(theme.divider);
        root.addView(headerDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 1)));

        if (!tableFullscreenConfig.getShowTopHeader()) {
            headerBar.setVisibility(View.GONE);
            headerDivider.setVisibility(View.GONE);
        }

        contentContainer = new FrameLayout(this);
        contentContainer.setBackgroundColor(theme.bgPrimary);
        root.addView(contentContainer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        loadingPanel = new LinearLayout(this);
        loadingPanel.setOrientation(LinearLayout.VERTICAL);
        loadingPanel.setGravity(Gravity.CENTER);
        ProgressBar pb = new ProgressBar(this);
        loadingPanel.addView(pb);
        loadingText = new TextView(this);
        loadingText.setText("正在准备文件...");
        loadingText.setTextSize(13);
        loadingText.setTextColor(theme.textSecondary);
        loadingText.setPadding(0, UiTheme.dp(this, 10), 0, 0);
        loadingPanel.addView(loadingText);
        contentContainer.addView(loadingPanel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        if (tableFullscreenConfig.getImmersiveSystemBars()) {
            applyImmersiveTableWindow(night);
        } else {
            applySystemBarTheme(night);
        }
        beginLoadFromIntent(getIntent());
    }

    private Button makeToolbarButton(String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setTextColor(theme.textPrimary);
        b.setBackground(UiTheme.rounded(theme.bgInput, UiTheme.dp(this, 8)));
        b.setPadding(UiTheme.dp(this, 10), UiTheme.dp(this, 4), UiTheme.dp(this, 10), UiTheme.dp(this, 4));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setOnClickListener(listener);
        return b;
    }

    private Button makePrimaryToolbarButton(String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(this, 8)));
        b.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 4), UiTheme.dp(this, 12), UiTheme.dp(this, 4));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setOnClickListener(listener);
        return b;
    }

    private void beginLoadFromIntent(Intent intent) {
        if (intent == null) {
            showErrorCard("参数缺失，无法打开文件");
            return;
        }
        String tableMd = intent.getStringExtra(EXTRA_TABLE_MARKDOWN);
        if (tableMd != null && !tableMd.trim().isEmpty()) {
            String title = intent.getStringExtra(EXTRA_NAME);
            showFullscreenMarkdownTable(title, tableMd);
            return;
        }

        String localPath = intent.getStringExtra(EXTRA_LOCAL_PATH);
        String url = intent.getStringExtra(EXTRA_URL);
        String name = intent.getStringExtra(EXTRA_NAME);
        String mime = intent.getStringExtra(EXTRA_MIME);

        currentDisplayName = (name != null && !name.trim().isEmpty()) ? name.trim() : "附件";
        currentMime = AppState.resolveMimeType(currentDisplayName, mime);
        titleView.setText(currentDisplayName);
        subtitleView.setText("加载中...");

        if (localPath != null && !localPath.trim().isEmpty()) {
            File f = new File(localPath);
            if (f.isFile()) {
                onFileReady(f, currentDisplayName, currentMime, true);
                return;
            }
        }

        if (url == null || url.trim().isEmpty()) {
            showErrorCard("附件链接为空");
            return;
        }

        File existingCache = FileDownloader.getCachedAttachmentFile(getApplicationContext(), url, currentDisplayName);
        if (existingCache != null && existingCache.isFile() && existingCache.length() > 0) {
            loadingText.setText("命中本地缓存，正在打开...");
            onFileReady(existingCache, currentDisplayName, currentMime, true);
            return;
        }

        loadingText.setText("正在下载附件...");
        FileDownloader.downloadToCache(getApplicationContext(), url, currentDisplayName, currentMime, new DownloadCacheHandler(this));
    }

    private void onFileReady(File file, String resolvedName, String resolvedMime, boolean fromCache) {
        currentFile = file;
        if (resolvedName != null && !resolvedName.trim().isEmpty()) {
            currentDisplayName = resolvedName.trim();
        }
        currentMime = AppState.resolveMimeType(currentDisplayName, resolvedMime);
        titleView.setText(currentDisplayName);
        String sizeStr = Models.formatFileSize(file.length());
        subtitleView.setText((sizeStr.isEmpty() ? "" : (sizeStr + " · ")) + (fromCache ? "本地缓存" : "已下载"));

        shareBtn.setEnabled(true);
        shareBtn.setAlpha(1.0f);
        moreBtn.setEnabled(true);
        moreBtn.setAlpha(1.0f);

        int kind = DocFormat.detect(currentDisplayName, currentMime);
        switch (kind) {
            case DocFormat.KIND_PDF:
                renderPdf(file);
                break;
            case DocFormat.KIND_DOCX:
                renderDocx(file);
                break;
            case DocFormat.KIND_IMAGE:
                renderImage(file);
                break;
            case DocFormat.KIND_TEXT:
                renderText(file);
                break;
            case DocFormat.KIND_VIDEO:
                renderVideo(file);
                break;
            case DocFormat.KIND_SPREADSHEET:
                renderSpreadsheet(file);
                break;
            default:
                if (DocFormat.isLegacyXls(currentDisplayName, currentMime)) {
                    renderUnsupportedFallback(
                            file,
                            "旧版 .xls 二进制格式暂不支持应用内直接渲染，请点击「用其他应用打开」查看，或另存为 .xlsx"
                    );
                } else {
                    renderUnsupportedFallback(file, "暂不支持应用内预览此文件格式");
                }
                break;
        }
    }

    // ==================== PDF Viewer (PdfRenderer) ====================

    private void renderPdf(File file) {
        loadingText.setText("正在渲染 PDF...");
        ioPool.execute(() -> {
            try {
                ParcelFileDescriptor pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer renderer = new PdfRenderer(pfd);
                int count = renderer.getPageCount();
                if (count <= 0) {
                    renderer.close();
                    pfd.close();
                    throw new IllegalStateException("PDF 文件没有可显示的页面");
                }
                synchronized (pdfLock) {
                    pdfPfd = pfd;
                    pdfRenderer = renderer;
                    pdfPageCount = count;
                    pdfPageIndex = 0;
                }
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setupPdfUi();
                    showPdfPage(0);
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    renderUnsupportedFallback(file, "无法在应用内解析该 PDF 文件（" + safeErr(e) + "）");
                });
            }
        });
    }

    private void setupPdfUi() {
        contentContainer.removeAllViews();

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(theme.night ? Color.parseColor("#0B0B0B") : Color.parseColor("#D8DEE6"));

        pdfImageView = new ZoomableImageView(this);
        pdfImageView.setBackgroundColor(Color.TRANSPARENT);
        pdfImageView.setOnHorizontalSwipeListener(new PdfSwipeHandler(this));
        wrap.addView(pdfImageView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View botDiv = new View(this);
        botDiv.setBackgroundColor(theme.divider);
        wrap.addView(botDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 1)));

        LinearLayout navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setGravity(Gravity.CENTER_VERTICAL);
        navBar.setBackgroundColor(theme.bgHeader);
        navBar.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 8), UiTheme.dp(this, 12), UiTheme.dp(this, 8));
        wrap.addView(navBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        pdfPrevBtn = makeToolbarButton("上一页", v -> {
            if (pdfPageIndex > 0) showPdfPage(pdfPageIndex - 1);
        });
        navBar.addView(pdfPrevBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 36)));

        pdfPageIndicator = new TextView(this);
        pdfPageIndicator.setGravity(Gravity.CENTER);
        pdfPageIndicator.setTextSize(14);
        pdfPageIndicator.setTypeface(Typeface.DEFAULT_BOLD);
        pdfPageIndicator.setTextColor(theme.textPrimary);
        pdfPageIndicator.setText("1 / " + pdfPageCount);
        pdfPageIndicator.setOnClickListener(v -> showPdfPageJumpDialog());
        navBar.addView(pdfPageIndicator, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button zoomOutBtn = makeToolbarButton("－", v -> pdfImageView.zoomByStep(Math.max(1.0f, pdfImageView.getCurrentZoom() - 0.5f)));
        LinearLayout.LayoutParams zoLp = new LinearLayout.LayoutParams(UiTheme.dp(this, 36), UiTheme.dp(this, 36));
        zoLp.rightMargin = UiTheme.dp(this, 6);
        navBar.addView(zoomOutBtn, zoLp);

        Button zoomInBtn = makeToolbarButton("＋", v -> pdfImageView.zoomByStep(Math.min(5.0f, pdfImageView.getCurrentZoom() + 0.5f)));
        LinearLayout.LayoutParams ziLp = new LinearLayout.LayoutParams(UiTheme.dp(this, 36), UiTheme.dp(this, 36));
        ziLp.rightMargin = UiTheme.dp(this, 8);
        navBar.addView(zoomInBtn, ziLp);

        pdfNextBtn = makeToolbarButton("下一页", v -> {
            if (pdfPageIndex + 1 < pdfPageCount) showPdfPage(pdfPageIndex + 1);
        });
        navBar.addView(pdfNextBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 36)));

        contentContainer.addView(wrap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showPdfPage(int index) {
        if (index < 0 || index >= pdfPageCount) return;
        pdfPageIndex = index;
        pdfPageIndicator.setText((index + 1) + " / " + pdfPageCount);
        pdfPrevBtn.setEnabled(index > 0);
        pdfPrevBtn.setAlpha(index > 0 ? 1.0f : 0.45f);
        pdfNextBtn.setEnabled(index + 1 < pdfPageCount);
        pdfNextBtn.setAlpha(index + 1 < pdfPageCount ? 1.0f : 0.45f);

        Bitmap cached = pdfCache.get(index);
        if (cached != null && !cached.isRecycled()) {
            pdfImageView.setImageBitmap(cached);
            return;
        }

        final int targetWidth = Math.min(2048, Math.max(1080, getResources().getDisplayMetrics().widthPixels * 2));
        ioPool.execute(() -> {
            Bitmap bmp = renderPdfPageBitmap(index, targetWidth);
            if (bmp != null) {
                pdfCache.put(index, bmp);
                uiHandler.post(() -> {
                    if (!isFinishing() && !isDestroyed() && pdfPageIndex == index && pdfImageView != null) {
                        pdfImageView.setImageBitmap(bmp);
                    }
                });
            }
        });
    }

    private Bitmap renderPdfPageBitmap(int index, int targetWidth) {
        synchronized (pdfLock) {
            if (pdfRenderer == null || index < 0 || index >= pdfPageCount) return null;
            PdfRenderer.Page page = null;
            try {
                page = pdfRenderer.openPage(index);
                int pw = Math.max(1, page.getWidth());
                int ph = Math.max(1, page.getHeight());
                int bmpW = targetWidth;
                int bmpH = Math.max(1, Math.round((float) targetWidth * ph / pw));
                if (bmpH > 4096) {
                    bmpH = 4096;
                    bmpW = Math.max(1, Math.round((float) bmpH * pw / ph));
                }
                Bitmap bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(Color.WHITE);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bitmap;
            } catch (Exception e) {
                return null;
            } finally {
                if (page != null) {
                    try {
                        page.close();
                    } catch (Exception ignored) {}
                }
            }
        }
    }

    private void showPdfPageJumpDialog() {
        if (pdfPageCount <= 1) return;
        String[] items = new String[pdfPageCount];
        for (int i = 0; i < pdfPageCount; i++) {
            items[i] = "第 " + (i + 1) + " 页";
        }
        new AlertDialog.Builder(this)
                .setTitle("跳转到页面（共 " + pdfPageCount + " 页）")
                .setItems(items, (d, which) -> showPdfPage(which))
                .show();
    }

    // ==================== Native Spreadsheet Viewer (.xlsx / .csv, Zero WebView) ====================

    private void renderSpreadsheet(File file) {
        loadingText.setText("正在解析表格文件...");
        final String nameSnapshot = currentDisplayName;
        final String mimeSnapshot = currentMime;
        ioPool.execute(() -> {
            try {
                XlsxParser.WorkbookData wb = XlsxParser.parseFile(file, nameSnapshot, mimeSnapshot);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (wb == null || wb.getSheets().isEmpty()) {
                        renderUnsupportedFallback(file, "表格内容为空，无法在应用内预览");
                    } else {
                        showSpreadsheetViewer(wb);
                    }
                });
            } catch (Throwable e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    renderUnsupportedFallback(file, "无法在应用内解析该表格文件（" + safeErr(e) + "）");
                });
            }
        });
    }

    private void showSpreadsheetViewer(XlsxParser.WorkbookData wb) {
        activeWorkbook = wb;
        activeSheetIndex = 0;
        contentContainer.removeAllViews();

        if (currentFile != null) {
            String sizeStr = Models.formatFileSize(currentFile.length());
            int sheetCount = wb.getSheets().size();
            String sheetLabel = sheetCount > 1 ? (sheetCount + " 个工作表") : ("csv".equals(wb.getSourceType()) ? "CSV 表格" : "1 个工作表");
            subtitleView.setText((sizeStr.isEmpty() ? "" : (sizeStr + " · ")) + sheetLabel);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bgPrimary);

        // Control bar: stats + font size A-/A+ + Landscape/Portrait toggle
        LinearLayout ctrlBar = new LinearLayout(this);
        ctrlBar.setOrientation(LinearLayout.HORIZONTAL);
        ctrlBar.setGravity(Gravity.CENTER_VERTICAL);
        ctrlBar.setBackgroundColor(theme.bgSection);
        ctrlBar.setPadding(UiTheme.dp(this, 10), UiTheme.dp(this, 6), UiTheme.dp(this, 10), UiTheme.dp(this, 6));
        root.addView(ctrlBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        spreadsheetStatsView = new TextView(this);
        spreadsheetStatsView.setTextSize(12f);
        spreadsheetStatsView.setTextColor(theme.textSecondary);
        spreadsheetStatsView.setSingleLine(true);
        spreadsheetStatsView.setEllipsize(TextUtils.TruncateAt.END);
        ctrlBar.addView(spreadsheetStatsView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button fontDownBtn = makeToolbarButton("A-", v -> adjustSpreadsheetFontSize(-1f));
        LinearLayout.LayoutParams fdLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 30));
        fdLp.rightMargin = UiTheme.dp(this, 4);
        ctrlBar.addView(fontDownBtn, fdLp);

        spreadsheetFontSizeView = new TextView(this);
        spreadsheetFontSizeView.setText(((int) spreadsheetFontSp) + "sp");
        spreadsheetFontSizeView.setTextSize(11.5f);
        spreadsheetFontSizeView.setTextColor(theme.textSecondary);
        spreadsheetFontSizeView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fsLp = new LinearLayout.LayoutParams(UiTheme.dp(this, 34), ViewGroup.LayoutParams.WRAP_CONTENT);
        fsLp.rightMargin = UiTheme.dp(this, 4);
        ctrlBar.addView(spreadsheetFontSizeView, fsLp);

        Button fontUpBtn = makeToolbarButton("A+", v -> adjustSpreadsheetFontSize(1f));
        LinearLayout.LayoutParams fuLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 30));
        fuLp.rightMargin = UiTheme.dp(this, 8);
        ctrlBar.addView(fontUpBtn, fuLp);

        spreadsheetOrientBtn = makeToolbarButton(spreadsheetLandscape ? "竖屏" : "横屏", v -> toggleSpreadsheetOrientation());
        ctrlBar.addView(spreadsheetOrientBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 30)));

        View ctrlDiv = new View(this);
        ctrlDiv.setBackgroundColor(theme.divider);
        root.addView(ctrlDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 1)));

        // Multi-sheet tab strip when workbook has > 1 sheets
        if (wb.getSheets().size() > 1) {
            HorizontalScrollView tabScroll = new HorizontalScrollView(this);
            tabScroll.setHorizontalScrollBarEnabled(false);
            tabScroll.setBackgroundColor(theme.bgHeader);

            spreadsheetSheetTabsRow = new LinearLayout(this);
            spreadsheetSheetTabsRow.setOrientation(LinearLayout.HORIZONTAL);
            spreadsheetSheetTabsRow.setGravity(Gravity.CENTER_VERTICAL);
            spreadsheetSheetTabsRow.setPadding(UiTheme.dp(this, 10), UiTheme.dp(this, 6), UiTheme.dp(this, 10), UiTheme.dp(this, 6));
            tabScroll.addView(spreadsheetSheetTabsRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(tabScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View tabDiv = new View(this);
            tabDiv.setBackgroundColor(theme.divider);
            root.addView(tabDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 1)));
            rebuildSpreadsheetSheetTabs();
        } else {
            spreadsheetSheetTabsRow = null;
        }

        spreadsheetGridHost = new FrameLayout(this);
        spreadsheetGridHost.setBackgroundColor(theme.bgCard);
        root.addView(spreadsheetGridHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        contentContainer.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        renderActiveSheetGrid();
    }

    private void rebuildSpreadsheetSheetTabs() {
        if (spreadsheetSheetTabsRow == null || activeWorkbook == null) return;
        spreadsheetSheetTabsRow.removeAllViews();
        List<XlsxParser.SheetData> sheets = activeWorkbook.getSheets();
        for (int i = 0; i < sheets.size(); i++) {
            final int sheetIdx = i;
            boolean selected = (i == activeSheetIndex);
            TextView tab = new TextView(this);
            tab.setText(sheets.get(i).getName());
            tab.setTextSize(12.5f);
            tab.setSingleLine(true);
            tab.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tab.setTextColor(selected ? Color.WHITE : theme.textPrimary);
            tab.setBackground(selected
                    ? UiTheme.rounded(theme.accentGreen, UiTheme.dp(this, 14))
                    : UiTheme.roundedBordered(theme.bgInput, theme.divider, UiTheme.dp(this, 1), UiTheme.dp(this, 14)));
            tab.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 5), UiTheme.dp(this, 12), UiTheme.dp(this, 5));
            tab.setOnClickListener(v -> {
                if (activeSheetIndex != sheetIdx) {
                    activeSheetIndex = sheetIdx;
                    rebuildSpreadsheetSheetTabs();
                    renderActiveSheetGrid();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = UiTheme.dp(this, 8);
            spreadsheetSheetTabsRow.addView(tab, lp);
        }
    }

    private void adjustSpreadsheetFontSize(float deltaSp) {
        float next = Math.max(SPREADSHEET_MIN_FONT_SP, Math.min(SPREADSHEET_MAX_FONT_SP, spreadsheetFontSp + deltaSp));
        if (Math.abs(next - spreadsheetFontSp) < 0.01f) return;
        spreadsheetFontSp = next;
        if (spreadsheetFontSizeView != null) {
            spreadsheetFontSizeView.setText(((int) spreadsheetFontSp) + "sp");
        }
        renderActiveSheetGrid();
    }

    private void toggleSpreadsheetOrientation() {
        spreadsheetLandscape = !spreadsheetLandscape;
        setRequestedOrientation(spreadsheetLandscape
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        if (spreadsheetOrientBtn != null) {
            spreadsheetOrientBtn.setText(spreadsheetLandscape ? "竖屏" : "横屏");
        }
    }

    private void renderActiveSheetGrid() {
        if (spreadsheetGridHost == null || activeWorkbook == null) return;
        List<XlsxParser.SheetData> sheets = activeWorkbook.getSheets();
        if (activeSheetIndex < 0 || activeSheetIndex >= sheets.size()) return;
        XlsxParser.SheetData sheet = sheets.get(activeSheetIndex);

        if (spreadsheetStatsView != null) {
            String stats = sheet.getTotalRows() + " 行 × " + sheet.getTotalCols() + " 列";
            if (sheet.getTruncated()) {
                stats += "（已预览前 " + sheet.getRowCount() + "×" + sheet.getColCount() + "）";
            }
            spreadsheetStatsView.setText(stats);
        }

        spreadsheetGridHost.removeAllViews();
        int rowCount = sheet.getRowCount();
        int colCount = sheet.getColCount();
        if (rowCount == 0 || colCount == 0) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("当前工作表「" + sheet.getName() + "」暂无数据");
            emptyTv.setTextSize(14f);
            emptyTv.setTextColor(theme.textSecondary);
            emptyTv.setGravity(Gravity.CENTER);
            spreadsheetGridHost.addView(emptyTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }

        // Index merge regions for O(1) lookup
        Map<Long, XlsxParser.MergeRegion> mergeStartMap = new HashMap<>();
        boolean[][] hiddenByHorizontalMerge = new boolean[rowCount][colCount];
        boolean[][] coveredByVerticalMerge = new boolean[rowCount][colCount];
        for (XlsxParser.MergeRegion m : sheet.getMerges()) {
            long key = (((long) m.getStartRow()) << 32) | (m.getStartCol() & 0xffffffffL);
            mergeStartMap.put(key, m);
            for (int r = m.getStartRow(); r <= m.getEndRow() && r < rowCount; r++) {
                for (int c = m.getStartCol(); c <= m.getEndCol() && c < colCount; c++) {
                    if (r == m.getStartRow() && c > m.getStartCol()) {
                        hiddenByHorizontalMerge[r][c] = true;
                    } else if (r > m.getStartRow()) {
                        if (c > m.getStartCol()) {
                            hiddenByHorizontalMerge[r][c] = true;
                        } else {
                            coveredByVerticalMerge[r][c] = true;
                        }
                    }
                }
            }
        }

        // Estimate adaptive column widths (skip multi-column merged banners so titles don't blow up col A)
        int minColPx = UiTheme.dp(this, 60);
        int maxColPx = UiTheme.dp(this, 220);
        int rowNumWidthPx = UiTheme.dp(this, 40);
        float charWidthPx = UiTheme.dpf(this, spreadsheetFontSp * 0.78f);
        int cellHorizPadPx = UiTheme.dp(this, 16);
        int[] colWidthsPx = new int[colCount];
        for (int c = 0; c < colCount; c++) {
            float maxUnits = 3.0f;
            int scanRows = Math.min(rowCount, 120);
            for (int r = 0; r < scanRows; r++) {
                long key = (((long) r) << 32) | (c & 0xffffffffL);
                XlsxParser.MergeRegion m = mergeStartMap.get(key);
                if (m != null && m.getEndCol() > m.getStartCol()) continue;
                String cell = sheet.getRows().get(r).get(c);
                if (cell.isEmpty()) continue;
                float units = estimateTextUnits(cell);
                if (units > maxUnits) maxUnits = units;
            }
            int estimated = Math.round(maxUnits * charWidthPx) + cellHorizPadPx;
            colWidthsPx[c] = Math.max(minColPx, Math.min(maxColPx, estimated));
        }

        int borderColor = theme.divider;
        int colHeaderBg = theme.night ? Color.parseColor("#23272F") : Color.parseColor("#EEF2F7");
        int rowNumBg = theme.night ? Color.parseColor("#1E2229") : Color.parseColor("#F4F6F9");
        int tableHeaderBg = theme.night ? Color.parseColor("#1D3326") : Color.parseColor("#E9F7EF");
        int zebraBg = theme.night ? Color.parseColor("#181A1F") : Color.parseColor("#FAFBFC");
        int normalBg = theme.bgCard;
        int strokePx = Math.max(1, UiTheme.dp(this, 1));
        int cellPadH = UiTheme.dp(this, 8);
        int cellPadV = UiTheme.dp(this, 6);

        // Identify likely header row (row 0, or row 1 if row 0 is a wide merged banner)
        XlsxParser.MergeRegion row0Merge = mergeStartMap.get(0L);
        int headerRowIdx = (row0Merge != null && row0Merge.getEndCol() - row0Merge.getStartCol() >= 2 && rowCount > 1) ? 1 : 0;

        ScrollView vScroll = new ScrollView(this);
        vScroll.setFillViewport(true);
        vScroll.setBackgroundColor(theme.bgCard);

        HorizontalScrollView hScroll = new HorizontalScrollView(this);
        hScroll.setFillViewport(false);

        LinearLayout gridCol = new LinearLayout(this);
        gridCol.setOrientation(LinearLayout.VERTICAL);

        // Column letter header row (A, B, C...)
        LinearLayout colHeaderRow = new LinearLayout(this);
        colHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView cornerCell = buildGridCellView("", Math.max(10f, spreadsheetFontSp - 1.5f), true, Gravity.CENTER, colHeaderBg, theme.textSecondary, borderColor, strokePx, cellPadH, cellPadV);
        colHeaderRow.addView(cornerCell, new LinearLayout.LayoutParams(rowNumWidthPx, ViewGroup.LayoutParams.MATCH_PARENT));
        for (int c = 0; c < colCount; c++) {
            TextView colTv = buildGridCellView(
                    XlsxParser.columnIndexToLetters(c),
                    Math.max(10.5f, spreadsheetFontSp - 1.5f),
                    true,
                    Gravity.CENTER,
                    colHeaderBg,
                    theme.textSecondary,
                    borderColor,
                    strokePx,
                    cellPadH,
                    cellPadV
            );
            colHeaderRow.addView(colTv, new LinearLayout.LayoutParams(colWidthsPx[c], ViewGroup.LayoutParams.MATCH_PARENT));
        }
        gridCol.addView(colHeaderRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Data rows
        List<List<String>> rows = sheet.getRows();
        for (int r = 0; r < rowCount; r++) {
            final int rowIdx = r;
            List<String> rowValues = rows.get(r);
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);

            TextView rowNumTv = buildGridCellView(
                    String.valueOf(r + 1),
                    Math.max(10f, spreadsheetFontSp - 2f),
                    false,
                    Gravity.CENTER,
                    rowNumBg,
                    theme.textMuted,
                    borderColor,
                    strokePx,
                    UiTheme.dp(this, 4),
                    cellPadV
            );
            rowLayout.addView(rowNumTv, new LinearLayout.LayoutParams(rowNumWidthPx, ViewGroup.LayoutParams.MATCH_PARENT));

            boolean isHeaderRow = (r == headerRowIdx);
            int defaultRowBg = isHeaderRow ? tableHeaderBg : ((r % 2 == 1) ? zebraBg : normalBg);

            for (int c = 0; c < colCount; c++) {
                if (hiddenByHorizontalMerge[r][c]) {
                    continue;
                }
                final int colIdx = c;
                long key = (((long) r) << 32) | (c & 0xffffffffL);
                XlsxParser.MergeRegion merge = mergeStartMap.get(key);
                int spanCols = 1;
                if (merge != null && merge.getEndCol() > merge.getStartCol()) {
                    spanCols = Math.min(colCount - c, merge.getEndCol() - merge.getStartCol() + 1);
                } else if (coveredByVerticalMerge[r][c]) {
                    // Match merged width on covered rows below a multi-column vertical merge
                    for (XlsxParser.MergeRegion m : sheet.getMerges()) {
                        if (r > m.getStartRow() && r <= m.getEndRow() && c == m.getStartCol() && m.getEndCol() > m.getStartCol()) {
                            spanCols = Math.min(colCount - c, m.getEndCol() - m.getStartCol() + 1);
                            break;
                        }
                    }
                }

                int cellWidthPx = 0;
                for (int k = 0; k < spanCols; k++) {
                    cellWidthPx += colWidthsPx[c + k];
                }

                final String cellText = coveredByVerticalMerge[r][c] ? "" : rowValues.get(c);
                boolean isMergedBanner = (spanCols > 1 && r <= 1 && !cellText.isEmpty());
                boolean bold = isHeaderRow || isMergedBanner;
                int bg = isMergedBanner ? tableHeaderBg : defaultRowBg;
                int gravity = isMergedBanner
                        ? (Gravity.CENTER)
                        : (isHeaderRow ? (Gravity.CENTER_VERTICAL | Gravity.START) : (Gravity.CENTER_VERTICAL | Gravity.START));
                float textSp = isMergedBanner ? Math.min(SPREADSHEET_MAX_FONT_SP, spreadsheetFontSp + 1.5f) : spreadsheetFontSp;

                TextView cellTv = buildGridCellView(
                        cellText,
                        textSp,
                        bold,
                        gravity,
                        bg,
                        theme.textPrimary,
                        borderColor,
                        strokePx,
                        cellPadH,
                        cellPadV
                );
                cellTv.setOnClickListener(v -> showSpreadsheetCellDialog(
                        sheet.getName(),
                        XlsxParser.formatCellCoord(rowIdx, colIdx),
                        cellText
                ));
                rowLayout.addView(cellTv, new LinearLayout.LayoutParams(cellWidthPx, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            gridCol.addView(rowLayout, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Truncation banner if sheet exceeded preview bounds
        if (sheet.getTruncated()) {
            TextView truncTv = new TextView(this);
            truncTv.setText(
                    "已展示前 " + sheet.getRowCount() + " 行 × " + sheet.getColCount()
                            + " 列（共 " + sheet.getTotalRows() + " 行 × " + sheet.getTotalCols()
                            + " 列），完整查看或编辑请点右上角「⋯」→「用其他应用打开」"
            );
            truncTv.setTextSize(12.5f);
            truncTv.setTextColor(theme.textSecondary);
            truncTv.setBackgroundColor(theme.bgSection);
            truncTv.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 12), UiTheme.dp(this, 12), UiTheme.dp(this, 16));
            gridCol.addView(truncTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        hScroll.addView(gridCol, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        vScroll.addView(hScroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spreadsheetGridHost.addView(vScroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private TextView buildGridCellView(
            String text,
            float textSp,
            boolean bold,
            int gravity,
            int bgColor,
            int textColor,
            int borderColor,
            int strokePx,
            int padH,
            int padV
    ) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(textSp);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        tv.setTextColor(textColor);
        tv.setGravity(gravity);
        tv.setLineSpacing(UiTheme.dp(this, 2), 1.12f);
        tv.setPadding(padH, padV, padH, padV);
        tv.setBackground(UiTheme.roundedBordered(bgColor, borderColor, strokePx, 0));
        return tv;
    }

    private static float estimateTextUnits(String text) {
        float maxLineUnits = 0f;
        float cur = 0f;
        int limit = Math.min(text.length(), 80);
        for (int i = 0; i < limit; i++) {
            char ch = text.charAt(i);
            if (ch == '\n' || ch == '\r') {
                if (cur > maxLineUnits) maxLineUnits = cur;
                cur = 0f;
            } else if (ch > 0x7F) {
                cur += 1.65f;
            } else {
                cur += 0.92f;
            }
        }
        if (cur > maxLineUnits) maxLineUnits = cur;
        return maxLineUnits;
    }

    private void showSpreadsheetCellDialog(String sheetName, String coord, String content) {
        if (isFinishing() || isDestroyed()) return;
        final String display = (content != null && !content.isEmpty()) ? content : "（空单元格）";
        ScrollView sv = new ScrollView(this);
        TextView tv = new TextView(this);
        tv.setText(display);
        tv.setTextSize(15f);
        tv.setTextColor(theme.textPrimary);
        tv.setTextIsSelectable(true);
        tv.setLineSpacing(UiTheme.dp(this, 3), 1.2f);
        int pad = UiTheme.dp(this, 20);
        tv.setPadding(pad, UiTheme.dp(this, 14), pad, UiTheme.dp(this, 14));
        sv.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("单元格 " + coord + "（" + sheetName + "）")
                .setView(sv)
                .setNegativeButton("关闭", null);
        if (content != null && !content.isEmpty()) {
            builder.setPositiveButton("复制内容", (d, which) -> {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("cell_" + coord, content));
                        Toast.makeText(DocumentViewerActivity.this, "已复制单元格 " + coord + " 内容", Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable ignored) {}
            });
        }
        builder.show();
    }

    // ==================== Word DOCX Viewer (ZipInputStream + XmlPullParser) ====================

    private void renderDocx(File file) {
        loadingText.setText("正在解析 Word 文档...");
        ioPool.execute(() -> {
            try {
                DocxParser.DocxDocument doc = DocxParser.parse(file);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (doc.blocks.isEmpty()) {
                        renderUnsupportedFallback(file, "文档内容为空或使用了暂不支持的 Word 排版元素");
                    } else {
                        showDocxDocument(doc);
                    }
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    renderUnsupportedFallback(file, "无法在应用内解析该 DOCX 文档（" + safeErr(e) + "）");
                });
            }
        });
    }

    private void showDocxDocument(DocxParser.DocxDocument doc) {
        contentContainer.removeAllViews();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(theme.bgPrimary);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = UiTheme.dp(this, 16);
        page.setPadding(pad, pad, pad, UiTheme.dp(this, 28));
        page.setBackgroundColor(theme.bgCard);
        scroll.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        for (DocxParser.Block b : doc.blocks) {
            switch (b.type) {
                case DocxParser.TYPE_HEADING: {
                    TextView tv = new TextView(this);
                    tv.setText(b.text);
                    float sp = b.headingLevel <= 1 ? 21f : (b.headingLevel == 2 ? 18f : 16f);
                    tv.setTextSize(sp);
                    tv.setTypeface(Typeface.DEFAULT_BOLD);
                    tv.setTextColor(theme.textPrimary);
                    tv.setTextIsSelectable(true);
                    tv.setLineSpacing(UiTheme.dp(this, 3), 1.15f);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = UiTheme.dp(this, 14);
                    lp.bottomMargin = UiTheme.dp(this, 6);
                    page.addView(tv, lp);
                    break;
                }
                case DocxParser.TYPE_LIST_ITEM: {
                    TextView tv = new TextView(this);
                    tv.setText("•  " + b.text);
                    tv.setTextSize(15f);
                    if (b.bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
                    tv.setTextColor(theme.textPrimary);
                    tv.setTextIsSelectable(true);
                    tv.setLineSpacing(UiTheme.dp(this, 3), 1.2f);
                    int indent = UiTheme.dp(this, 12 + Math.min(4, b.listLevel) * 14);
                    tv.setPadding(indent, UiTheme.dp(this, 3), 0, UiTheme.dp(this, 3));
                    page.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    break;
                }
                case DocxParser.TYPE_PARAGRAPH: {
                    TextView tv = new TextView(this);
                    tv.setText(b.text);
                    tv.setTextSize(15f);
                    if (b.bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
                    tv.setTextColor(theme.textPrimary);
                    tv.setTextIsSelectable(true);
                    tv.setLineSpacing(UiTheme.dp(this, 4), 1.25f);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = UiTheme.dp(this, 4);
                    lp.bottomMargin = UiTheme.dp(this, 6);
                    page.addView(tv, lp);
                    break;
                }
                case DocxParser.TYPE_TABLE: {
                    HorizontalScrollView hsv = new HorizontalScrollView(this);
                    TableLayout table = new TableLayout(this);
                    table.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, UiTheme.dp(this, 1), UiTheme.dp(this, 6)));
                    for (int rIdx = 0; rIdx < b.tableRows.size(); rIdx++) {
                        List<String> rowCells = b.tableRows.get(rIdx);
                        TableRow tr = new TableRow(this);
                        if (rIdx == 0) {
                            tr.setBackgroundColor(theme.bgSection);
                        }
                        for (String cell : rowCells) {
                            TextView cellTv = new TextView(this);
                            cellTv.setText(cell);
                            cellTv.setTextSize(13f);
                            if (rIdx == 0) cellTv.setTypeface(Typeface.DEFAULT_BOLD);
                            cellTv.setTextColor(theme.textPrimary);
                            cellTv.setTextIsSelectable(true);
                            cellTv.setBackground(UiTheme.roundedBordered(
                                    rIdx == 0 ? theme.bgSection : theme.bgCard,
                                    theme.divider,
                                    UiTheme.dp(this, 1),
                                    0));
                            cellTv.setPadding(UiTheme.dp(this, 10), UiTheme.dp(this, 7), UiTheme.dp(this, 10), UiTheme.dp(this, 7));
                            cellTv.setMaxWidth(UiTheme.dp(this, 240));
                            tr.addView(cellTv);
                        }
                        table.addView(tr);
                    }
                    hsv.addView(table);
                    LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    tLp.topMargin = UiTheme.dp(this, 10);
                    tLp.bottomMargin = UiTheme.dp(this, 10);
                    page.addView(hsv, tLp);
                    break;
                }
                case DocxParser.TYPE_IMAGE: {
                    if (b.imageBytes != null && b.imageBytes.length > 0) {
                        Bitmap bmp = decodeSampledBitmap(b.imageBytes, 1440);
                        if (bmp != null) {
                            ImageView iv = new ImageView(this);
                            iv.setAdjustViewBounds(true);
                            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                            iv.setImageBitmap(bmp);
                            iv.setOnClickListener(v -> showInlineBitmapZoomDialog(bmp));
                            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            iLp.topMargin = UiTheme.dp(this, 10);
                            iLp.bottomMargin = UiTheme.dp(this, 10);
                            page.addView(iv, iLp);
                        }
                    }
                    break;
                }
                default:
                    break;
            }
        }

        contentContainer.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showInlineBitmapZoomDialog(Bitmap bmp) {
        ZoomableImageView ziv = new ZoomableImageView(this);
        ziv.setBackgroundColor(Color.BLACK);
        ziv.setImageBitmap(bmp);
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(ziv)
                .setPositiveButton("关闭", null)
                .create();
        dlg.show();
    }

    // ==================== Fullscreen Markdown Table Viewer ====================

    private void showFullscreenMarkdownTable(String title, String rawMarkdown) {
        MarkdownTableParser.TableFullscreenConfig cfg = tableFullscreenConfig != null
                ? tableFullscreenConfig
                : MarkdownTableParser.resolveFullscreenConfig(rawMarkdown);
        if (!cfg.getShowTopHeader()) {
            if (headerBar != null) headerBar.setVisibility(View.GONE);
            if (headerDivider != null) headerDivider.setVisibility(View.GONE);
        }

        List<MarkdownTableParser.Block> blocks = MarkdownTableParser.parse(rawMarkdown);
        MarkdownTableParser.TableBlock tableBlock = null;
        for (MarkdownTableParser.Block b : blocks) {
            if (b instanceof MarkdownTableParser.TableBlock) {
                tableBlock = (MarkdownTableParser.TableBlock) b;
                break;
            }
        }

        contentContainer.removeAllViews();
        final View tableView;
        if (tableBlock != null) {
            tableView = MarkdownTableViewBuilder.buildFullscreenTableView(
                    this,
                    tableBlock,
                    theme,
                    cfg.getContentTopClearanceDp(),
                    cfg.getContentSidePaddingDp()
            );
            contentContainer.addView(
                    tableView,
                    new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            );
        } else {
            tableView = null;
            showTextReader(rawMarkdown);
        }

        if (cfg.getShowFloatingBackButton()) {
            final TextView floatingBack = MarkdownTableViewBuilder.buildFloatingBackButton(
                    this,
                    theme,
                    cfg,
                    v -> finish()
            );
            final int baseLeftMargin = UiTheme.dp(this, 12);
            final int baseTopMargin = UiTheme.dp(this, 10);
            FrameLayout.LayoutParams backLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.START
            );
            backLp.leftMargin = baseLeftMargin;
            backLp.topMargin = baseTopMargin;
            contentContainer.addView(floatingBack, backLp);

            contentContainer.setOnApplyWindowInsetsListener((view, insets) -> {
                int safeLeft = 0;
                int safeTop = 0;
                int safeRight = 0;
                int safeBottom = 0;

                if (Build.VERSION.SDK_INT >= 30) {
                    Insets sys = insets.getInsets(
                            WindowInsets.Type.displayCutout() | WindowInsets.Type.navigationBars()
                    );
                    safeLeft = sys.left;
                    safeTop = sys.top;
                    safeRight = sys.right;
                    safeBottom = sys.bottom;
                } else {
                    safeLeft = insets.getSystemWindowInsetLeft();
                    safeTop = insets.getSystemWindowInsetTop();
                    safeRight = insets.getSystemWindowInsetRight();
                    safeBottom = insets.getSystemWindowInsetBottom();
                    if (Build.VERSION.SDK_INT >= 28) {
                        DisplayCutout cutout = insets.getDisplayCutout();
                        if (cutout != null) {
                            safeLeft = Math.max(safeLeft, cutout.getSafeInsetLeft());
                            safeTop = Math.max(safeTop, cutout.getSafeInsetTop());
                            safeRight = Math.max(safeRight, cutout.getSafeInsetRight());
                            safeBottom = Math.max(safeBottom, cutout.getSafeInsetBottom());
                        }
                    }
                }

                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) floatingBack.getLayoutParams();
                if (lp != null) {
                    lp.leftMargin = safeLeft + baseLeftMargin;
                    lp.topMargin = safeTop + baseTopMargin;
                    floatingBack.setLayoutParams(lp);
                }
                if (tableView != null) {
                    MarkdownTableViewBuilder.applyFullscreenTableInsets(
                            tableView,
                            safeLeft,
                            safeTop,
                            safeRight,
                            safeBottom,
                            cfg
                    );
                }
                return insets;
            });
            contentContainer.requestApplyInsets();
        }
    }

    // ==================== Image Viewer (Album-Grade 4096px + BitmapRegionDecoder + GIF) ====================

    private void renderImage(File file) {
        loadingText.setText("正在加载高清图片...");
        ioPool.execute(() -> {
            try {
                boolean isGif = "gif".equals(DocFormat.extractExtension(currentDisplayName))
                        || "image/gif".equalsIgnoreCase(currentMime);
                if (isGif && Build.VERSION.SDK_INT >= 28) {
                    ImageDecoder.Source src = ImageDecoder.createSource(file);
                    Drawable drawable = ImageDecoder.decodeDrawable(src);
                    uiHandler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        showImageDrawable(drawable);
                    });
                    return;
                }

                RawImageMeta meta = readRawImageMeta(file);
                Bitmap bmp = decodeSafeImageBitmap(file, ImageZoomDecodeHelper.DEFAULT_MAX_DECODE_DIM, meta);
                if (bmp == null) {
                    throw new IllegalStateException("图片解码失败");
                }
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    showImageBitmap(bmp, file, meta);
                });
            } catch (Throwable e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    renderUnsupportedFallback(file, "图片加载失败（" + safeErr(e) + "）");
                });
            }
        });
    }

    private void showImageBitmap(Bitmap bmp, File sourceFile, RawImageMeta meta) {
        releaseActiveZoomImageView();
        contentContainer.removeAllViews();
        ZoomableImageView ziv = new ZoomableImageView(this);
        ziv.setBackgroundColor(Color.BLACK);
        if (sourceFile != null && meta != null && meta.rawWidth > 0 && meta.rawHeight > 0) {
            ziv.setOriginalImageSource(sourceFile, meta.rawWidth, meta.rawHeight, meta.exifOrientation);
        }
        ziv.setImageBitmap(bmp);
        activeZoomImageView = ziv;
        contentContainer.addView(ziv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showImageDrawable(Drawable drawable) {
        releaseActiveZoomImageView();
        contentContainer.removeAllViews();
        ZoomableImageView ziv = new ZoomableImageView(this);
        ziv.setBackgroundColor(Color.BLACK);
        ziv.setImageDrawable(drawable);
        if (Build.VERSION.SDK_INT >= 28 && drawable instanceof AnimatedImageDrawable) {
            activeAnimatedDrawable = (AnimatedImageDrawable) drawable;
            activeAnimatedDrawable.start();
        }
        activeZoomImageView = ziv;
        contentContainer.addView(ziv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void releaseActiveZoomImageView() {
        if (activeZoomImageView != null) {
            activeZoomImageView.releaseResources();
            activeZoomImageView = null;
        }
    }

    // ==================== Text / Code Reader ====================

    private void renderText(File file) {
        loadingText.setText("正在读取文本...");
        ioPool.execute(() -> {
            try {
                boolean truncated = file.length() > MAX_TEXT_PREVIEW_BYTES;
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                try (FileInputStream fis = new FileInputStream(file)) {
                    byte[] buf = new byte[16384];
                    int total = 0;
                    int n;
                    while ((n = fis.read(buf)) > 0) {
                        int take = Math.min(n, MAX_TEXT_PREVIEW_BYTES - total);
                        if (take > 0) {
                            bos.write(buf, 0, take);
                            total += take;
                        }
                        if (total >= MAX_TEXT_PREVIEW_BYTES) break;
                    }
                }
                String text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                if (text.startsWith("\uFEFF")) {
                    text = text.substring(1);
                }
                if (truncated) {
                    text = text + "\n\n--- [文件超过 2 MB，已截断显示；如需查看完整文件请点击右上角「⋯」→「其他应用打开」] ---";
                }
                final String finalText = text;
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    showTextReader(finalText);
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    renderUnsupportedFallback(file, "文本读取失败（" + safeErr(e) + "）");
                });
            }
        });
    }

    private void showTextReader(String content) {
        contentContainer.removeAllViews();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(theme.bgCard);

        boolean isMarkdown = DocFormat.isMarkdownFile(currentDisplayName, currentMime);
        if (isMarkdown && MarkdownTableParser.hasMarkdownTable(content)) {
            LinearLayout docCol = new LinearLayout(this);
            docCol.setOrientation(LinearLayout.VERTICAL);
            int pad = UiTheme.dp(this, 16);
            docCol.setPadding(pad, pad, pad, UiTheme.dp(this, 28));
            List<MarkdownTableParser.Block> blocks = MarkdownTableParser.parse(content);
            for (int i = 0; i < blocks.size(); i++) {
                MarkdownTableParser.Block b = blocks.get(i);
                if (b instanceof MarkdownTableParser.TextBlock) {
                    TextView tv = new TextView(this);
                    tv.setTextSize(15f);
                    tv.setTypeface(Typeface.DEFAULT);
                    tv.setTextColor(theme.textPrimary);
                    tv.setLineSpacing(UiTheme.dp(this, 3), 1.2f);
                    MarkdownRenderer.renderMarkdownDocument(tv, ((MarkdownTableParser.TextBlock) b).getMarkdown(), theme);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) lp.topMargin = UiTheme.dp(this, 10);
                    docCol.addView(tv, lp);
                } else if (b instanceof MarkdownTableParser.TableBlock) {
                    final MarkdownTableParser.TableBlock tb = (MarkdownTableParser.TableBlock) b;
                    View tableCard = MarkdownTableViewBuilder.buildInlineTableCard(
                            this,
                            tb,
                            theme,
                            false,
                            true,
                            v -> openMarkdownTable(DocumentViewerActivity.this, currentDisplayName + " · 表格", tb.getRawMarkdown()),
                            null
                    );
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = UiTheme.dp(this, i > 0 ? 10 : 2);
                    lp.bottomMargin = UiTheme.dp(this, 4);
                    docCol.addView(tableCard, lp);
                }
            }
            scroll.addView(docCol, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            contentContainer.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }

        boolean isCodeLike = !isMarkdown && DocFormat.isCodeLikeText(currentDisplayName);
        TextView tv = new TextView(this);
        tv.setTextSize(isCodeLike ? 13f : 15f);
        tv.setTypeface(isCodeLike ? Typeface.MONOSPACE : Typeface.DEFAULT);
        tv.setTextColor(theme.textPrimary);
        tv.setLineSpacing(UiTheme.dp(this, 3), 1.2f);
        int pad = UiTheme.dp(this, 16);
        tv.setPadding(pad, pad, pad, UiTheme.dp(this, 28));

        if (isMarkdown) {
            MarkdownRenderer.renderMarkdownDocument(tv, content, theme);
        } else {
            tv.setTextIsSelectable(true);
            tv.setText(content);
        }

        if (isCodeLike) {
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setFillViewport(true);
            hsv.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            scroll.addView(hsv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            scroll.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        contentContainer.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ==================== Native Video Player (TextureView + MediaPlayer) ====================

    private void renderVideo(File file) {
        releaseVideoPlayer();
        isVideoMode = true;
        activeVideoFile = file;
        videoWidth = 0;
        videoHeight = 0;
        videoDurationMs = 0L;
        videoSavedPositionMs = 0L;
        videoPrepared = false;
        videoCompleted = false;
        videoMuted = false;
        videoLandscape = false;
        videoControlsVisible = true;
        videoUserSeeking = false;

        contentContainer.removeAllViews();

        videoStage = new FrameLayout(this);
        videoStage.setBackgroundColor(Color.BLACK);
        videoStage.setOnClickListener(v -> toggleVideoControlsVisibility());

        videoTextureView = new TextureView(this);
        FrameLayout.LayoutParams texLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
        );
        videoStage.addView(videoTextureView, texLp);

        videoLoadingSpinner = new ProgressBar(this);
        FrameLayout.LayoutParams spinLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        );
        videoStage.addView(videoLoadingSpinner, spinLp);

        // WeChat-style translucent bottom playback control bar
        videoControlsPanel = new LinearLayout(this);
        videoControlsPanel.setOrientation(LinearLayout.VERTICAL);
        videoControlsPanel.setBackground(UiTheme.roundedBordered(
                Color.argb(208, 18, 20, 24),
                Color.argb(72, 255, 255, 255),
                Math.max(1, UiTheme.dp(this, 1)),
                UiTheme.dp(this, 14)
        ));
        videoControlsPanel.setPadding(
                UiTheme.dp(this, 14),
                UiTheme.dp(this, 10),
                UiTheme.dp(this, 14),
                UiTheme.dp(this, 10)
        );
        videoControlsPanel.setClickable(true);

        // Row 1: SeekBar + time readout
        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        videoControlsPanel.addView(seekRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        videoSeekBar = new SeekBar(this);
        videoSeekBar.setMax(VideoPlaybackHelper.DEFAULT_SEEK_MAX);
        videoSeekBar.setProgress(0);
        try {
            int green = Color.parseColor("#07C160");
            if (videoSeekBar.getProgressDrawable() != null) {
                videoSeekBar.getProgressDrawable().setColorFilter(green, PorterDuff.Mode.SRC_IN);
            }
            if (videoSeekBar.getThumb() != null) {
                videoSeekBar.getThumb().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
            }
        } catch (Exception ignored) {}
        videoSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                long previewMs = VideoPlaybackHelper.seekProgressToPositionMs(
                        progress, videoDurationMs, VideoPlaybackHelper.DEFAULT_SEEK_MAX);
                videoTimeView.setText(VideoPlaybackHelper.formatProgressText(previewMs, videoDurationMs));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                videoUserSeeking = true;
                cancelVideoControlsAutoHide();
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                videoUserSeeking = false;
                if (videoMediaPlayer == null || !videoPrepared) return;
                long targetMs = VideoPlaybackHelper.seekProgressToPositionMs(
                        seekBar.getProgress(), videoDurationMs, VideoPlaybackHelper.DEFAULT_SEEK_MAX);
                videoSavedPositionMs = targetMs;
                videoCompleted = false;
                seekMediaPlayerSafely(videoMediaPlayer, targetMs);
                updateVideoProgressUi(targetMs, videoDurationMs);
                updateVideoPlayButtonLabel();
                if (isVideoCurrentlyPlaying()) {
                    scheduleVideoControlsAutoHide();
                }
            }
        });
        seekRow.addView(videoSeekBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        videoTimeView = new TextView(this);
        videoTimeView.setText("00:00 / 00:00");
        videoTimeView.setTextSize(12);
        videoTimeView.setTextColor(Color.parseColor("#E5E7EB"));
        videoTimeView.setTypeface(Typeface.MONOSPACE);
        videoTimeView.setPadding(UiTheme.dp(this, 8), 0, 0, 0);
        seekRow.addView(videoTimeView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // Row 2: Play/Pause, Mute/Unmute, Landscape/Portrait buttons
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        actionRowLp.topMargin = UiTheme.dp(this, 8);
        videoControlsPanel.addView(actionRow, actionRowLp);

        videoPlayPauseBtn = makeVideoControlButton("播放", true, v -> toggleVideoPlayPause());
        actionRow.addView(videoPlayPauseBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                UiTheme.dp(this, 34)
        ));

        View spacer = new View(this);
        actionRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        videoMuteBtn = makeVideoControlButton("静音", false, v -> toggleVideoMute());
        LinearLayout.LayoutParams muteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                UiTheme.dp(this, 34)
        );
        muteLp.rightMargin = UiTheme.dp(this, 8);
        actionRow.addView(videoMuteBtn, muteLp);

        videoOrientationBtn = makeVideoControlButton("横屏", false, v -> toggleVideoOrientation());
        actionRow.addView(videoOrientationBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                UiTheme.dp(this, 34)
        ));

        final int baseSideMargin = UiTheme.dp(this, 14);
        final int baseBottomMargin = UiTheme.dp(this, 16);
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
        );
        panelLp.leftMargin = baseSideMargin;
        panelLp.rightMargin = baseSideMargin;
        panelLp.bottomMargin = baseBottomMargin;
        videoStage.addView(videoControlsPanel, panelLp);

        videoStage.setOnApplyWindowInsetsListener((view, insets) -> {
            int safeLeft = 0;
            int safeTop = 0;
            int safeRight = 0;
            int safeBottom = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets sys = insets.getInsets(
                        WindowInsets.Type.displayCutout() | WindowInsets.Type.navigationBars()
                );
                safeLeft = sys.left;
                safeTop = sys.top;
                safeRight = sys.right;
                safeBottom = sys.bottom;
            } else {
                safeLeft = insets.getSystemWindowInsetLeft();
                safeTop = insets.getSystemWindowInsetTop();
                safeRight = insets.getSystemWindowInsetRight();
                safeBottom = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 28) {
                    DisplayCutout cutout = insets.getDisplayCutout();
                    if (cutout != null) {
                        safeLeft = Math.max(safeLeft, cutout.getSafeInsetLeft());
                        safeTop = Math.max(safeTop, cutout.getSafeInsetTop());
                        safeRight = Math.max(safeRight, cutout.getSafeInsetRight());
                        safeBottom = Math.max(safeBottom, cutout.getSafeInsetBottom());
                    }
                }
            }
            if (videoControlsPanel != null) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) videoControlsPanel.getLayoutParams();
                if (lp != null) {
                    lp.leftMargin = safeLeft + baseSideMargin;
                    lp.rightMargin = safeRight + baseSideMargin;
                    lp.bottomMargin = safeBottom + baseBottomMargin;
                    videoControlsPanel.setLayoutParams(lp);
                }
            }
            if (headerBar != null) {
                int basePad = UiTheme.dp(this, 10);
                if (videoLandscape) {
                    headerBar.setPadding(basePad + safeLeft, basePad + safeTop, basePad + safeRight, basePad);
                } else {
                    headerBar.setPadding(basePad, basePad, basePad, basePad);
                }
            }
            return insets;
        });

        videoStage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                updateFittedVideoLayout();
            }
        });

        videoTextureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surfaceTexture, int width, int height) {
                if (isFinishing() || isDestroyed() || !isVideoMode) return;
                if (videoSurface != null) {
                    try {
                        videoSurface.release();
                    } catch (Exception ignored) {}
                }
                videoSurface = new Surface(surfaceTexture);
                if (videoMediaPlayer != null && videoPrepared) {
                    try {
                        videoMediaPlayer.setSurface(videoSurface);
                        updateFittedVideoLayout();
                    } catch (Exception ignored) {}
                } else {
                    prepareVideoMediaPlayer(file);
                }
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surfaceTexture, int width, int height) {
                updateFittedVideoLayout();
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surfaceTexture) {
                if (videoMediaPlayer != null) {
                    try {
                        videoMediaPlayer.setSurface(null);
                    } catch (Exception ignored) {}
                }
                if (videoSurface != null) {
                    try {
                        videoSurface.release();
                    } catch (Exception ignored) {}
                    videoSurface = null;
                }
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surfaceTexture) {}
        });

        contentContainer.addView(videoStage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        videoStage.requestApplyInsets();
    }

    private Button makeVideoControlButton(String text, boolean primary, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        int bg = primary ? Color.parseColor("#07C160") : Color.argb(60, 255, 255, 255);
        b.setBackground(UiTheme.rounded(bg, UiTheme.dp(this, 8)));
        b.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 4), UiTheme.dp(this, 12), UiTheme.dp(this, 4));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setOnClickListener(listener);
        return b;
    }

    private void prepareVideoMediaPlayer(File file) {
        if (file == null || !file.isFile() || videoSurface == null) {
            fallbackVideoToUnsupported(file, VideoPlaybackHelper.formatPlaybackErrorMessage(0, 0));
            return;
        }
        try {
            MediaPlayer mp = new MediaPlayer();
            videoMediaPlayer = mp;
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
            mp.setDataSource(file.getAbsolutePath());
            mp.setSurface(videoSurface);

            mp.setOnVideoSizeChangedListener((player, width, height) -> {
                if (player != videoMediaPlayer) return;
                if (width > 0 && height > 0) {
                    videoWidth = width;
                    videoHeight = height;
                    updateFittedVideoLayout();
                }
            });

            mp.setOnPreparedListener(player -> {
                if (isFinishing() || isDestroyed() || player != videoMediaPlayer) return;
                videoPrepared = true;
                videoCompleted = false;
                videoDurationMs = Math.max(0L, player.getDuration());
                if (player.getVideoWidth() > 0 && player.getVideoHeight() > 0) {
                    videoWidth = player.getVideoWidth();
                    videoHeight = player.getVideoHeight();
                }
                if (videoLoadingSpinner != null) {
                    videoLoadingSpinner.setVisibility(View.GONE);
                }
                updateFittedVideoLayout();
                float vol = videoMuted ? 0f : 1f;
                player.setVolume(vol, vol);
                if (videoSavedPositionMs > 0L && videoDurationMs > 0L) {
                    seekMediaPlayerSafely(player, VideoPlaybackHelper.clampPositionMs(videoSavedPositionMs, videoDurationMs));
                }
                requestVideoAudioFocus();
                player.start();
                setKeepScreenOn(true);
                updateVideoProgressUi(videoSavedPositionMs, videoDurationMs);
                updateVideoPlayButtonLabel();
                startVideoProgressPolling();
                scheduleVideoControlsAutoHide();
            });

            mp.setOnCompletionListener(player -> {
                if (isFinishing() || isDestroyed() || player != videoMediaPlayer) return;
                videoCompleted = true;
                videoSavedPositionMs = videoDurationMs;
                stopVideoProgressPolling();
                cancelVideoControlsAutoHide();
                setKeepScreenOn(false);
                abandonVideoAudioFocus();
                updateVideoProgressUi(videoDurationMs, videoDurationMs);
                updateVideoPlayButtonLabel();
                setVideoControlsVisible(true);
            });

            mp.setOnErrorListener((player, what, extra) -> {
                if (isFinishing() || isDestroyed()) return true;
                fallbackVideoToUnsupported(file, VideoPlaybackHelper.formatPlaybackErrorMessage(what, extra));
                return true;
            });

            mp.prepareAsync();
        } catch (Throwable t) {
            fallbackVideoToUnsupported(file, VideoPlaybackHelper.formatPlaybackErrorMessage(0, 0));
        }
    }

    private void fallbackVideoToUnsupported(File file, String reason) {
        releaseVideoPlayer();
        if (videoLandscape) {
            videoLandscape = false;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            restoreNormalSystemBars();
        }
        if (headerBar != null) headerBar.setVisibility(View.VISIBLE);
        if (headerDivider != null) headerDivider.setVisibility(View.VISIBLE);
        renderUnsupportedFallback(file, reason);
    }

    private void updateFittedVideoLayout() {
        if (videoStage == null || videoTextureView == null) return;
        int stageW = videoStage.getWidth();
        int stageH = videoStage.getHeight();
        if (stageW <= 0 || stageH <= 0) return;
        VideoPlaybackHelper.FittedSize fitted = VideoPlaybackHelper.computeFittedVideoSize(
                videoWidth, videoHeight, stageW, stageH);
        if (fitted.getWidth() <= 0 || fitted.getHeight() <= 0) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) videoTextureView.getLayoutParams();
        if (lp == null) {
            lp = new FrameLayout.LayoutParams(fitted.getWidth(), fitted.getHeight(), Gravity.CENTER);
        } else {
            lp.width = fitted.getWidth();
            lp.height = fitted.getHeight();
            lp.gravity = Gravity.CENTER;
        }
        videoTextureView.setLayoutParams(lp);
    }

    private void toggleVideoPlayPause() {
        if (videoMediaPlayer == null || !videoPrepared) return;
        try {
            if (videoMediaPlayer.isPlaying()) {
                videoSavedPositionMs = Math.max(0L, videoMediaPlayer.getCurrentPosition());
                videoMediaPlayer.pause();
                stopVideoProgressPolling();
                cancelVideoControlsAutoHide();
                setKeepScreenOn(false);
                abandonVideoAudioFocus();
                setVideoControlsVisible(true);
            } else {
                if (videoCompleted) {
                    seekMediaPlayerSafely(videoMediaPlayer, 0L);
                    videoSavedPositionMs = 0L;
                    videoCompleted = false;
                }
                requestVideoAudioFocus();
                videoMediaPlayer.start();
                setKeepScreenOn(true);
                startVideoProgressPolling();
                scheduleVideoControlsAutoHide();
            }
            updateVideoPlayButtonLabel();
        } catch (Exception ignored) {}
    }

    private void toggleVideoMute() {
        videoMuted = !videoMuted;
        if (videoMediaPlayer != null && videoPrepared) {
            try {
                float vol = videoMuted ? 0f : 1f;
                videoMediaPlayer.setVolume(vol, vol);
            } catch (Exception ignored) {}
        }
        if (videoMuteBtn != null) {
            videoMuteBtn.setText(videoMuted ? "取消静音" : "静音");
        }
        if (isVideoCurrentlyPlaying()) {
            scheduleVideoControlsAutoHide();
        }
    }

    private void toggleVideoOrientation() {
        videoLandscape = !videoLandscape;
        if (videoLandscape) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            applyImmersiveTableWindow(true);
            if (videoOrientationBtn != null) videoOrientationBtn.setText("竖屏");
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            restoreNormalSystemBars();
            if (videoOrientationBtn != null) videoOrientationBtn.setText("横屏");
        }
        if (videoStage != null) {
            videoStage.requestApplyInsets();
        }
        if (isVideoCurrentlyPlaying()) {
            scheduleVideoControlsAutoHide();
        }
    }

    private void toggleVideoControlsVisibility() {
        setVideoControlsVisible(!videoControlsVisible);
    }

    private void setVideoControlsVisible(boolean visible) {
        videoControlsVisible = visible;
        int vis = visible ? View.VISIBLE : View.GONE;
        if (videoControlsPanel != null) {
            videoControlsPanel.setVisibility(vis);
        }
        if (headerBar != null) {
            headerBar.setVisibility(vis);
        }
        if (headerDivider != null) {
            headerDivider.setVisibility(vis);
        }
        if (visible && isVideoCurrentlyPlaying()) {
            scheduleVideoControlsAutoHide();
        } else {
            cancelVideoControlsAutoHide();
        }
    }

    private void updateVideoProgressUi(long positionMs, long durationMs) {
        if (videoSeekBar != null) {
            videoSeekBar.setProgress(VideoPlaybackHelper.positionToSeekProgress(
                    positionMs, durationMs, VideoPlaybackHelper.DEFAULT_SEEK_MAX));
        }
        if (videoTimeView != null) {
            videoTimeView.setText(VideoPlaybackHelper.formatProgressText(positionMs, durationMs));
        }
    }

    private void updateVideoPlayButtonLabel() {
        if (videoPlayPauseBtn == null) return;
        videoPlayPauseBtn.setText(
                VideoPlaybackHelper.resolvePlayButtonLabel(isVideoCurrentlyPlaying(), videoCompleted)
        );
    }

    private boolean isVideoCurrentlyPlaying() {
        try {
            return videoMediaPlayer != null && videoPrepared && videoMediaPlayer.isPlaying();
        } catch (Exception ignored) {
            return false;
        }
    }

    private void seekMediaPlayerSafely(MediaPlayer mp, long targetMs) {
        if (mp == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                mp.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST);
            } else {
                mp.seekTo((int) targetMs);
            }
        } catch (Exception ignored) {
            try {
                mp.seekTo((int) targetMs);
            } catch (Exception ignored2) {}
        }
    }

    private void startVideoProgressPolling() {
        uiHandler.removeCallbacks(videoProgressTick);
        uiHandler.post(videoProgressTick);
    }

    private void stopVideoProgressPolling() {
        uiHandler.removeCallbacks(videoProgressTick);
    }

    private void scheduleVideoControlsAutoHide() {
        uiHandler.removeCallbacks(videoAutoHideControls);
        uiHandler.postDelayed(videoAutoHideControls, VideoPlaybackHelper.CONTROLS_AUTO_HIDE_MS);
    }

    private void cancelVideoControlsAutoHide() {
        uiHandler.removeCallbacks(videoAutoHideControls);
    }

    private void setKeepScreenOn(boolean keepOn) {
        Window w = getWindow();
        if (w == null) return;
        if (keepOn) {
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void requestVideoAudioFocus() {
        try {
            if (videoAudioManager == null) {
                videoAudioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            }
            if (videoAudioManager == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                if (videoAudioFocusRequest == null) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build();
                    videoAudioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(attrs)
                            .setAcceptsDelayedFocusGain(false)
                            .build();
                }
                videoAudioManager.requestAudioFocus(videoAudioFocusRequest);
            }
        } catch (Exception ignored) {}
    }

    private void abandonVideoAudioFocus() {
        try {
            if (videoAudioManager != null && Build.VERSION.SDK_INT >= 26 && videoAudioFocusRequest != null) {
                videoAudioManager.abandonAudioFocusRequest(videoAudioFocusRequest);
            }
        } catch (Exception ignored) {}
    }

    private void releaseVideoPlayer() {
        isVideoMode = false;
        videoPrepared = false;
        videoCompleted = false;
        videoUserSeeking = false;
        stopVideoProgressPolling();
        cancelVideoControlsAutoHide();
        setKeepScreenOn(false);
        abandonVideoAudioFocus();
        if (videoMediaPlayer != null) {
            try {
                if (videoMediaPlayer.isPlaying()) {
                    videoMediaPlayer.stop();
                }
            } catch (Exception ignored) {}
            try {
                videoMediaPlayer.reset();
            } catch (Exception ignored) {}
            try {
                videoMediaPlayer.release();
            } catch (Exception ignored) {}
            videoMediaPlayer = null;
        }
        if (videoSurface != null) {
            try {
                videoSurface.release();
            } catch (Exception ignored) {}
            videoSurface = null;
        }
        activeVideoFile = null;
        videoTextureView = null;
        videoStage = null;
        videoLoadingSpinner = null;
        videoControlsPanel = null;
        videoPlayPauseBtn = null;
        videoMuteBtn = null;
        videoOrientationBtn = null;
        videoSeekBar = null;
        videoTimeView = null;
    }

    @SuppressWarnings("deprecation")
    private void restoreNormalSystemBars() {
        Window w = getWindow();
        if (w != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    w.setDecorFitsSystemWindows(true);
                    WindowInsetsController controller = w.getInsetsController();
                    if (controller != null) {
                        controller.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    }
                } catch (Throwable ignored) {}
            } else {
                View decor = w.getDecorView();
                if (decor != null) {
                    decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                }
            }
        }
        if (headerBar != null) {
            int basePad = UiTheme.dp(this, 10);
            headerBar.setPadding(basePad, basePad, basePad, basePad);
        }
        applySystemBarTheme(theme != null && theme.night);
    }

    // ==================== Unsupported / Legacy Fallback ====================

    private void renderUnsupportedFallback(File file, String reason) {
        contentContainer.removeAllViews();

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.CENTER);
        int p = UiTheme.dp(this, 24);
        outer.setPadding(p, p, p, p);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, UiTheme.dp(this, 1), UiTheme.dp(this, 14)));
        card.setPadding(UiTheme.dp(this, 22), UiTheme.dp(this, 24), UiTheme.dp(this, 22), UiTheme.dp(this, 24));
        outer.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String ext = DocFormat.extractExtension(currentDisplayName).toUpperCase(java.util.Locale.ROOT);
        TextView badge = new TextView(this);
        badge.setText(ext.isEmpty() ? "FILE" : ext);
        badge.setTextSize(16);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(this, 12)));
        badge.setPadding(UiTheme.dp(this, 18), UiTheme.dp(this, 10), UiTheme.dp(this, 18), UiTheme.dp(this, 10));
        card.addView(badge);

        TextView nameTv = new TextView(this);
        nameTv.setText(currentDisplayName);
        nameTv.setTextSize(16);
        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
        nameTv.setTextColor(theme.textPrimary);
        nameTv.setGravity(Gravity.CENTER);
        nameTv.setPadding(0, UiTheme.dp(this, 14), 0, UiTheme.dp(this, 6));
        card.addView(nameTv);

        TextView hintTv = new TextView(this);
        String sizeStr = file != null ? Models.formatFileSize(file.length()) : "";
        hintTv.setText((sizeStr.isEmpty() ? "" : (sizeStr + "\n")) + reason);
        hintTv.setTextSize(13);
        hintTv.setTextColor(theme.textSecondary);
        hintTv.setGravity(Gravity.CENTER);
        hintTv.setPadding(0, 0, 0, UiTheme.dp(this, 18));
        card.addView(hintTv);

        Button openBtn = new Button(this);
        openBtn.setText("用其他应用打开");
        openBtn.setTextSize(15);
        openBtn.setTypeface(Typeface.DEFAULT_BOLD);
        openBtn.setAllCaps(false);
        openBtn.setTextColor(Color.WHITE);
        openBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(this, 10)));
        openBtn.setOnClickListener(v -> openExternally());
        card.addView(openBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 44)));

        contentContainer.addView(outer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showErrorCard(String message) {
        contentContainer.removeAllViews();
        TextView tv = new TextView(this);
        tv.setText(message);
        tv.setTextSize(14);
        tv.setTextColor(theme.badgeRed);
        tv.setGravity(Gravity.CENTER);
        int p = UiTheme.dp(this, 24);
        tv.setPadding(p, p, p, p);
        contentContainer.addView(tv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void pauseVideoPlaybackIfNeeded() {
        if (!isVideoMode || videoMediaPlayer == null || !videoPrepared) return;
        try {
            if (videoMediaPlayer.isPlaying()) {
                videoSavedPositionMs = Math.max(0L, videoMediaPlayer.getCurrentPosition());
                videoMediaPlayer.pause();
                stopVideoProgressPolling();
                cancelVideoControlsAutoHide();
                setKeepScreenOn(false);
                abandonVideoAudioFocus();
                updateVideoProgressUi(videoSavedPositionMs, videoDurationMs);
                updateVideoPlayButtonLabel();
                setVideoControlsVisible(true);
            }
        } catch (Exception ignored) {}
    }

    private void shareCurrentFile() {
        if (currentFile == null || !currentFile.isFile()) {
            Toast.makeText(this, "文件尚未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        pauseVideoPlaybackIfNeeded();
        final File fileSnapshot = currentFile;
        final String displaySnapshot = currentDisplayName;
        final String mimeSnapshot = AttachmentShareHelper.resolveShareMimeType(displaySnapshot, currentMime);
        final boolean insideRoot = AttachmentShareHelper.isFileInsideDownloadsRoot(getApplicationContext(), fileSnapshot);
        if (!AttachmentShareHelper.needsShareCopy(insideRoot, fileSnapshot.getName(), mimeSnapshot)) {
            AttachmentShareHelper.ExportResult res = AttachmentShareHelper.launchPreparedShare(
                    this, fileSnapshot, displaySnapshot, mimeSnapshot);
            if (!res.getSuccess() && !res.getMessage().isEmpty()) {
                Toast.makeText(this, res.getMessage(), Toast.LENGTH_SHORT).show();
            }
            return;
        }
        ioPool.execute(() -> {
            File prepared = AttachmentShareHelper.prepareShareableFile(
                    getApplicationContext(), fileSnapshot, displaySnapshot, mimeSnapshot);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (prepared == null) {
                    Toast.makeText(this, "准备分享文件失败，请稍后重试", Toast.LENGTH_SHORT).show();
                    return;
                }
                AttachmentShareHelper.ExportResult res = AttachmentShareHelper.launchPreparedShare(
                        DocumentViewerActivity.this, prepared, displaySnapshot, mimeSnapshot);
                if (!res.getSuccess() && !res.getMessage().isEmpty()) {
                    Toast.makeText(DocumentViewerActivity.this, res.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void showMoreActionsMenu(View anchor) {
        if (currentFile == null || !currentFile.isFile()) {
            Toast.makeText(this, "文件尚未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isVideoMode) {
            cancelVideoControlsAutoHide();
        }
        AttachmentShareHelper.MoreMenuSpec menuSpec = AttachmentShareHelper.resolveMoreMenuSpec(
                currentDisplayName, currentMime);
        PopupMenu popup = new PopupMenu(this, anchor);
        if (menuSpec.getShowSaveToGallery()) {
            popup.getMenu().add(0, MENU_ID_SAVE_GALLERY, 0, "保存到相册");
        }
        if (menuSpec.getShowSaveToDownloads()) {
            popup.getMenu().add(0, MENU_ID_SAVE_DOWNLOADS, 1, "保存到下载");
        }
        if (menuSpec.getShowOpenWithOtherApp()) {
            popup.getMenu().add(0, MENU_ID_OPEN_EXTERNAL, 2, "其他应用打开");
        }
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == MENU_ID_SAVE_GALLERY) {
                saveCurrentFileToGallery();
                return true;
            }
            if (id == MENU_ID_SAVE_DOWNLOADS) {
                saveCurrentFileToDownloads();
                return true;
            }
            if (id == MENU_ID_OPEN_EXTERNAL) {
                openExternally();
                return true;
            }
            return false;
        });
        popup.setOnDismissListener(menu -> {
            if (isVideoMode && isVideoCurrentlyPlaying()) {
                scheduleVideoControlsAutoHide();
            }
        });
        popup.show();
    }

    private void saveCurrentFileToGallery() {
        if (currentFile == null || !currentFile.isFile()) {
            Toast.makeText(this, "文件尚未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isSavingToGallery) {
            Toast.makeText(this, "正在保存到相册，请稍候...", Toast.LENGTH_SHORT).show();
            return;
        }
        isSavingToGallery = true;
        final File fileSnapshot = currentFile;
        final String displaySnapshot = currentDisplayName;
        final String mimeSnapshot = currentMime;
        Toast.makeText(this, "正在保存到相册...", Toast.LENGTH_SHORT).show();
        ioPool.execute(() -> {
            AttachmentShareHelper.ExportResult result;
            try {
                result = AttachmentShareHelper.saveToSystemGallery(
                        getApplicationContext(), fileSnapshot, displaySnapshot, mimeSnapshot);
            } finally {
                isSavingToGallery = false;
            }
            final AttachmentShareHelper.ExportResult finalResult = result;
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(
                        DocumentViewerActivity.this,
                        finalResult.getMessage(),
                        finalResult.getSuccess() ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG
                ).show();
            });
        });
    }

    private void saveCurrentFileToDownloads() {
        if (currentFile == null || !currentFile.isFile()) {
            Toast.makeText(this, "文件尚未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isSavingToDownloads) {
            Toast.makeText(this, "正在保存到下载，请稍候...", Toast.LENGTH_SHORT).show();
            return;
        }
        isSavingToDownloads = true;
        final File fileSnapshot = currentFile;
        final String displaySnapshot = currentDisplayName;
        final String mimeSnapshot = currentMime;
        Toast.makeText(this, "正在保存到下载...", Toast.LENGTH_SHORT).show();
        ioPool.execute(() -> {
            AttachmentShareHelper.ExportResult result;
            try {
                result = AttachmentShareHelper.saveToPublicDownloads(
                        getApplicationContext(), fileSnapshot, displaySnapshot, mimeSnapshot);
            } finally {
                isSavingToDownloads = false;
            }
            final AttachmentShareHelper.ExportResult finalResult = result;
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(
                        DocumentViewerActivity.this,
                        finalResult.getMessage(),
                        finalResult.getSuccess() ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG
                ).show();
            });
        });
    }

    private void openExternally() {
        if (currentFile == null || !currentFile.isFile()) {
            Toast.makeText(this, "文件尚未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        pauseVideoPlaybackIfNeeded();
        final File fileSnapshot = currentFile;
        final String displaySnapshot = currentDisplayName;
        final String mimeSnapshot = AttachmentShareHelper.resolveShareMimeType(displaySnapshot, currentMime);
        ioPool.execute(() -> FileDownloader.exportCachedToPublicDownloads(
                getApplicationContext(), fileSnapshot, displaySnapshot, mimeSnapshot));

        final boolean insideRoot = AttachmentShareHelper.isFileInsideDownloadsRoot(getApplicationContext(), fileSnapshot);
        if (!AttachmentShareHelper.needsShareCopy(insideRoot, fileSnapshot.getName(), mimeSnapshot)) {
            FileDownloader.openLocalFileWithSystemApp(getApplicationContext(), fileSnapshot.getName(), mimeSnapshot);
            return;
        }
        ioPool.execute(() -> {
            File prepared = AttachmentShareHelper.prepareShareableFile(
                    getApplicationContext(), fileSnapshot, displaySnapshot, mimeSnapshot);
            uiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (prepared == null) {
                    Toast.makeText(DocumentViewerActivity.this, "准备外部打开文件失败", Toast.LENGTH_SHORT).show();
                    return;
                }
                FileDownloader.openLocalFileWithSystemApp(getApplicationContext(), prepared.getName(), mimeSnapshot);
            });
        });
    }

    private static Bitmap decodeSampledBitmap(byte[] bytes, int maxDim) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        int sample = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDim);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
    }

    private static RawImageMeta readRawImageMeta(File file) {
        int rawW = 0;
        int rawH = 0;
        int orient = ImageZoomDecodeHelper.EXIF_NORMAL;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            rawW = Math.max(0, bounds.outWidth);
            rawH = Math.max(0, bounds.outHeight);
        } catch (Throwable ignored) {}
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            orient = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Throwable ignored) {}
        return new RawImageMeta(rawW, rawH, orient);
    }

    private static Bitmap decodeSafeImageBitmap(File file, int maxDim, RawImageMeta meta) {
        Bitmap bmp = null;
        boolean decodedByImageDecoder = false;
        try {
            bmp = decodeSampledBitmapFile(file, maxDim, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError oom) {
            try {
                bmp = decodeSampledBitmapFile(file, ImageZoomDecodeHelper.FALLBACK_MAX_DECODE_DIM, Bitmap.Config.ARGB_8888);
            } catch (OutOfMemoryError oom2) {
                try {
                    bmp = decodeSampledBitmapFile(file, ImageZoomDecodeHelper.LOW_MEM_MAX_DECODE_DIM, Bitmap.Config.RGB_565);
                } catch (Throwable ignored) {}
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}

        if (bmp == null && Build.VERSION.SDK_INT >= 28) {
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(file);
                bmp = ImageDecoder.decodeBitmap(src, (decoder, info, source) -> {
                    int w = info.getSize().getWidth();
                    int h = info.getSize().getHeight();
                    int sample = ImageZoomDecodeHelper.computeSafeSampleSize(
                            w, h, maxDim, ImageZoomDecodeHelper.DEFAULT_MAX_DECODE_PIXELS);
                    if (sample > 1) {
                        decoder.setTargetSampleSize(sample);
                    }
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                decodedByImageDecoder = (bmp != null);
            } catch (Throwable ignored) {}
        }
        // ImageDecoder (API 28+) already applies EXIF orientation automatically — only rotate BitmapFactory results!
        if (bmp != null && !decodedByImageDecoder) {
            int orient = meta != null ? meta.exifOrientation : ImageZoomDecodeHelper.EXIF_NORMAL;
            bmp = applyExifOrientation(orient, bmp);
        }
        return bmp;
    }

    private static Bitmap applyExifOrientation(int orient, Bitmap bmp) {
        try {
            Matrix m = new Matrix();
            switch (orient) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    m.postRotate(90f);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    m.postRotate(180f);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    m.postRotate(270f);
                    break;
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                    m.postScale(-1f, 1f);
                    break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                    m.postScale(1f, -1f);
                    break;
                case ExifInterface.ORIENTATION_TRANSPOSE:
                    m.postRotate(90f);
                    m.postScale(-1f, 1f);
                    break;
                case ExifInterface.ORIENTATION_TRANSVERSE:
                    m.postRotate(270f);
                    m.postScale(-1f, 1f);
                    break;
                default:
                    return bmp;
            }
            Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (rotated != bmp) {
                bmp.recycle();
            }
            return rotated;
        } catch (Throwable ignored) {
            return bmp;
        }
    }

    private static Bitmap decodeSampledBitmapFile(File file, int maxDim, Bitmap.Config cfg) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int sample = ImageZoomDecodeHelper.computeSafeSampleSize(
                bounds.outWidth, bounds.outHeight, maxDim, ImageZoomDecodeHelper.DEFAULT_MAX_DECODE_PIXELS);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = cfg;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
    }

    private static int computeSampleSize(int w, int h, int maxDim) {
        return ImageZoomDecodeHelper.computeSafeSampleSize(w, h, maxDim, ImageZoomDecodeHelper.DEFAULT_MAX_DECODE_PIXELS);
    }

    private static String safeErr(Throwable e) {
        String m = e != null ? e.getMessage() : "";
        return (m != null && !m.trim().isEmpty()) ? m.trim() : "格式异常";
    }

    private boolean isSystemNightMode() {
        int uiMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void applyImmersiveTableWindow(boolean isDark) {
        Window w = getWindow();
        if (w == null) return;
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.parseColor(isDark ? "#111111" : "#EDEDED"));

        if (Build.VERSION.SDK_INT >= 28) {
            try {
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                w.setAttributes(lp);
            } catch (Throwable ignored) {}
        }

        if (Build.VERSION.SDK_INT >= 30) {
            try {
                w.setDecorFitsSystemWindows(false);
                WindowInsetsController controller = w.getInsetsController();
                if (controller != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    controller.setSystemBarsAppearance(isDark ? 0 : mask, mask);
                    controller.hide(WindowInsets.Type.statusBars());
                    controller.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    );
                }
            } catch (Throwable ignored) {}
        } else {
            View decor = w.getDecorView();
            if (decor != null) {
                int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
                if (!isDark) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= 27) {
                        flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                }
                decor.setSystemUiVisibility(flags);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void applySystemBarTheme(boolean isDark) {
        int bgColor = Color.parseColor(isDark ? "#111111" : "#EDEDED");
        int navColor = Color.parseColor(isDark ? "#191919" : "#F7F7F7");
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
    protected void onPause() {
        super.onPause();
        if (isVideoMode && videoMediaPlayer != null && videoPrepared) {
            try {
                videoSavedPositionMs = Math.max(0L, videoMediaPlayer.getCurrentPosition());
                if (videoMediaPlayer.isPlaying()) {
                    videoMediaPlayer.pause();
                }
            } catch (Exception ignored) {}
            stopVideoProgressPolling();
            cancelVideoControlsAutoHide();
            setKeepScreenOn(false);
            abandonVideoAudioFocus();
            updateVideoProgressUi(videoSavedPositionMs, videoDurationMs);
            updateVideoPlayButtonLabel();
            setVideoControlsVisible(true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isVideoMode && videoMediaPlayer != null && videoPrepared) {
            long target = VideoPlaybackHelper.clampPositionMs(videoSavedPositionMs, videoDurationMs);
            seekMediaPlayerSafely(videoMediaPlayer, target);
            updateVideoProgressUi(target, videoDurationMs);
            updateVideoPlayButtonLabel();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && ((tableFullscreenConfig != null && tableFullscreenConfig.getImmersiveSystemBars())
                || (isVideoMode && videoLandscape))) {
            applyImmersiveTableWindow(isVideoMode || (theme != null && theme.night));
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (tableFullscreenConfig != null && tableFullscreenConfig.getImmersiveSystemBars()) {
            applyImmersiveTableWindow(theme != null && theme.night);
            if (contentContainer != null) {
                contentContainer.requestApplyInsets();
            }
        } else if (isVideoMode) {
            if (videoLandscape) {
                applyImmersiveTableWindow(true);
            }
            if (videoStage != null) {
                videoStage.post(this::updateFittedVideoLayout);
                videoStage.requestApplyInsets();
            }
        }
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        activeWorkbook = null;
        spreadsheetGridHost = null;
        spreadsheetSheetTabsRow = null;
        releaseVideoPlayer();
        releaseActiveZoomImageView();
        if (Build.VERSION.SDK_INT >= 28 && activeAnimatedDrawable != null) {
            try {
                activeAnimatedDrawable.stop();
            } catch (Exception ignored) {}
            activeAnimatedDrawable = null;
        }
        ioPool.shutdownNow();
        synchronized (pdfLock) {
            pdfCache.evictAll();
            if (pdfRenderer != null) {
                try {
                    pdfRenderer.close();
                } catch (Exception ignored) {}
                pdfRenderer = null;
            }
            if (pdfPfd != null) {
                try {
                    pdfPfd.close();
                } catch (Exception ignored) {}
                pdfPfd = null;
            }
        }
        super.onDestroy();
    }
}
