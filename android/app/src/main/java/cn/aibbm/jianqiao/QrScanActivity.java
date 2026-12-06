package cn.aibbm.jianqiao;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("deprecation")
public final class QrScanActivity extends Activity {
    public static final String EXTRA_AS_ROLE = "qr_extra_as_role";
    private static final int REQ_CAMERA_PERM = 2001;
    private static final int REQ_PICK_QR_IMAGE = 2002;

    public static void start(Context ctx, boolean isAdmin) {
        Intent i = new Intent(ctx, QrScanActivity.class);
        i.putExtra(EXTRA_AS_ROLE, isAdmin ? "admin" : "user");
        if (!(ctx instanceof Activity)) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        ctx.startActivity(i);
    }

    private static final class PreviewTextureListener implements TextureView.SurfaceTextureListener {
        private final QrScanActivity act;

        PreviewTextureListener(QrScanActivity act) {
            this.act = act;
        }

        @Override
        public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
            act.activeSurfaceTexture = surface;
            act.previewContainerWidth = width;
            act.previewContainerHeight = height;
            act.surfaceReady = true;
            act.openCameraIfPermitted();
        }

        @Override
        public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
            act.previewContainerWidth = width;
            act.previewContainerHeight = height;
            act.applyPreviewCenterCropTransform(width, height);
        }

        @Override
        public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
            act.surfaceReady = false;
            act.activeSurfaceTexture = null;
            act.releaseCamera();
            return true;
        }

        @Override
        public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
    }

    private static final class FramePreviewCallback implements Camera.PreviewCallback {
        private final QrScanActivity act;

        FramePreviewCallback(QrScanActivity act) {
            this.act = act;
        }

        @Override
        public void onPreviewFrame(byte[] data, Camera camera) {
            act.onCameraFrame(data, camera);
        }
    }

    private static final class ViewfinderOverlayView extends View {
        private final Paint scrimPaint = new Paint();
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ViewfinderOverlayView(Context ctx) {
            super(ctx);
            scrimPaint.setColor(Color.parseColor("#88000000"));
            borderPaint.setColor(Color.parseColor("#66FFFFFF"));
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(UiTheme.dp(ctx, 1));
            cornerPaint.setColor(Color.parseColor("#07C160"));
            cornerPaint.setStyle(Paint.Style.STROKE);
            cornerPaint.setStrokeWidth(UiTheme.dp(ctx, 4));
            cornerPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            int box = Math.min(w, h) * 68 / 100;
            int left = (w - box) / 2;
            int top = (h - box) / 2 - UiTheme.dp(getContext(), 28);
            int right = left + box;
            int bottom = top + box;

            canvas.drawRect(0, 0, w, top, scrimPaint);
            canvas.drawRect(0, bottom, w, h, scrimPaint);
            canvas.drawRect(0, top, left, bottom, scrimPaint);
            canvas.drawRect(right, top, w, bottom, scrimPaint);
            canvas.drawRect(left, top, right, bottom, borderPaint);

            int cLen = UiTheme.dp(getContext(), 22);
            // Top-left
            canvas.drawLine(left, top, left + cLen, top, cornerPaint);
            canvas.drawLine(left, top, left, top + cLen, cornerPaint);
            // Top-right
            canvas.drawLine(right - cLen, top, right, top, cornerPaint);
            canvas.drawLine(right, top, right, top + cLen, cornerPaint);
            // Bottom-left
            canvas.drawLine(left, bottom, left + cLen, bottom, cornerPaint);
            canvas.drawLine(left, bottom - cLen, left, bottom, cornerPaint);
            // Bottom-right
            canvas.drawLine(right - cLen, bottom, right, bottom, cornerPaint);
            canvas.drawLine(right, bottom - cLen, right, bottom, cornerPaint);
        }
    }

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService decodePool = Executors.newSingleThreadExecutor();
    private final ExecutorService ioPool = Executors.newSingleThreadExecutor();
    private final AtomicBoolean decodingFrame = new AtomicBoolean(false);
    private final AtomicBoolean scanLocked = new AtomicBoolean(false);

    private UiTheme theme;
    private String asRole = "";
    private FrameLayout rootLayout;

    // Stage 1: Scanner views
    private FrameLayout scannerStage;
    private TextureView previewTextureView;
    private SurfaceTexture activeSurfaceTexture;
    private Button torchBtn;
    private TextView scanHintView;
    private LinearLayout permDeniedBox;

    // Stage 2: Confirmation views
    private LinearLayout confirmStage;
    private TextView confirmDeviceBadge;
    private TextView confirmTitleView;
    private TextView confirmDeviceNameView;
    private TextView confirmAccountView;
    private TextView confirmErrorView;
    private Button confirmApproveBtn;
    private Button confirmCancelBtn;
    private ProgressBar confirmSpinner;

    private Camera camera;
    private boolean surfaceReady = false;
    private int previewContainerWidth = 0;
    private int previewContainerHeight = 0;
    private int previewWidth = 0;
    private int previewHeight = 0;
    private boolean torchSupported = false;
    private boolean torchEnabled = false;
    private long lastManualFocusMs = 0L;
    private long lastDecodeAttemptMs = 0L;
    private boolean inConfirmStage = false;
    private boolean confirmSubmitted = false;
    private String activeQrId = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        asRole = getIntent() != null ? getIntent().getStringExtra(EXTRA_AS_ROLE) : "";
        if (asRole == null) asRole = "";

        boolean night = isSystemNightMode();
        theme = new UiTheme(night);

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.BLACK);

        buildScannerStage();
        buildConfirmStage();

        rootLayout.addView(scannerStage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootLayout.addView(confirmStage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        confirmStage.setVisibility(View.GONE);

        setContentView(rootLayout);
        applySystemBarTheme(true);
        ensureCameraPermission();
    }

    private void buildScannerStage() {
        scannerStage = new FrameLayout(this);
        scannerStage.setBackgroundColor(Color.BLACK);

        previewTextureView = new TextureView(this);
        previewTextureView.setSurfaceTextureListener(new PreviewTextureListener(this));
        scannerStage.addView(previewTextureView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ViewfinderOverlayView overlay = new ViewfinderOverlayView(this);
        overlay.setOnClickListener(v -> triggerManualFocus());
        scannerStage.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 14), UiTheme.dp(this, 12), UiTheme.dp(this, 14));
        FrameLayout.LayoutParams tbLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.gravity = Gravity.TOP;
        scannerStage.addView(topBar, tbLp);

        Button backBtn = new Button(this);
        backBtn.setText("← 返回");
        backBtn.setTextSize(13);
        backBtn.setAllCaps(false);
        backBtn.setTextColor(Color.WHITE);
        backBtn.setBackground(UiTheme.rounded(Color.parseColor("#66000000"), UiTheme.dp(this, 8)));
        backBtn.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 4), UiTheme.dp(this, 12), UiTheme.dp(this, 4));
        backBtn.setMinWidth(0);
        backBtn.setMinimumWidth(0);
        backBtn.setMinHeight(0);
        backBtn.setMinimumHeight(0);
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 34)));

        TextView titleTv = new TextView(this);
        titleTv.setText("扫一扫登录电脑端");
        titleTv.setTextSize(17);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setGravity(Gravity.CENTER);
        topBar.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        torchBtn = new Button(this);
        torchBtn.setText("手电筒");
        torchBtn.setTextSize(12);
        torchBtn.setAllCaps(false);
        torchBtn.setTextColor(Color.WHITE);
        torchBtn.setBackground(UiTheme.rounded(Color.parseColor("#66000000"), UiTheme.dp(this, 8)));
        torchBtn.setPadding(UiTheme.dp(this, 10), UiTheme.dp(this, 4), UiTheme.dp(this, 10), UiTheme.dp(this, 4));
        torchBtn.setMinWidth(0);
        torchBtn.setMinimumWidth(0);
        torchBtn.setMinHeight(0);
        torchBtn.setMinimumHeight(0);
        torchBtn.setVisibility(View.INVISIBLE);
        torchBtn.setOnClickListener(v -> toggleTorch());
        topBar.addView(torchBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 34)));

        // Bottom hint + Album fallback button
        LinearLayout bottomBox = new LinearLayout(this);
        bottomBox.setOrientation(LinearLayout.VERTICAL);
        bottomBox.setGravity(Gravity.CENTER_HORIZONTAL);
        bottomBox.setPadding(UiTheme.dp(this, 24), UiTheme.dp(this, 12), UiTheme.dp(this, 24), UiTheme.dp(this, 36));
        FrameLayout.LayoutParams botLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        botLp.gravity = Gravity.BOTTOM;
        scannerStage.addView(bottomBox, botLp);

        scanHintView = new TextView(this);
        scanHintView.setText("请对准网页端或 Windows 桌面端「舰桥」登录二维码");
        scanHintView.setTextSize(13);
        scanHintView.setTextColor(Color.WHITE);
        scanHintView.setGravity(Gravity.CENTER);
        scanHintView.setPadding(0, 0, 0, UiTheme.dp(this, 16));
        bottomBox.addView(scanHintView);

        Button albumBtn = new Button(this);
        albumBtn.setText("从相册选择二维码");
        albumBtn.setTextSize(14);
        albumBtn.setAllCaps(false);
        albumBtn.setTextColor(Color.WHITE);
        albumBtn.setBackground(UiTheme.roundedBordered(Color.parseColor("#88000000"), Color.parseColor("#99FFFFFF"), UiTheme.dp(this, 1), UiTheme.dp(this, 20)));
        albumBtn.setPadding(UiTheme.dp(this, 20), UiTheme.dp(this, 8), UiTheme.dp(this, 20), UiTheme.dp(this, 8));
        albumBtn.setOnClickListener(v -> launchAlbumPicker());
        bottomBox.addView(albumBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 40)));

        // Permission denied guidance overlay
        permDeniedBox = new LinearLayout(this);
        permDeniedBox.setOrientation(LinearLayout.VERTICAL);
        permDeniedBox.setGravity(Gravity.CENTER);
        permDeniedBox.setBackgroundColor(Color.parseColor("#E6111111"));
        permDeniedBox.setPadding(UiTheme.dp(this, 28), UiTheme.dp(this, 28), UiTheme.dp(this, 28), UiTheme.dp(this, 28));
        permDeniedBox.setVisibility(View.GONE);

        TextView permTv = new TextView(this);
        permTv.setText("需要相机权限才能扫描二维码\n\n您可以授权相机权限，或直接点击下方「从相册选择二维码」识别截屏二维码。");
        permTv.setTextSize(14);
        permTv.setTextColor(Color.WHITE);
        permTv.setGravity(Gravity.CENTER);
        permTv.setPadding(0, 0, 0, UiTheme.dp(this, 18));
        permDeniedBox.addView(permTv);

        Button retryPermBtn = new Button(this);
        retryPermBtn.setText("授予相机权限");
        retryPermBtn.setTextColor(Color.WHITE);
        retryPermBtn.setAllCaps(false);
        retryPermBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(this, 10)));
        retryPermBtn.setOnClickListener(v -> requestCameraPermission());
        LinearLayout.LayoutParams rpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 42));
        rpLp.bottomMargin = UiTheme.dp(this, 10);
        permDeniedBox.addView(retryPermBtn, rpLp);

        Button settingsBtn = new Button(this);
        settingsBtn.setText("前往系统设置开启");
        settingsBtn.setTextColor(Color.WHITE);
        settingsBtn.setAllCaps(false);
        settingsBtn.setBackground(UiTheme.rounded(Color.parseColor("#334155"), UiTheme.dp(this, 10)));
        settingsBtn.setOnClickListener(v -> openAppSettings());
        permDeniedBox.addView(settingsBtn, rpLp);

        Button permAlbumBtn = new Button(this);
        permAlbumBtn.setText("从相册选择二维码");
        permAlbumBtn.setTextColor(Color.WHITE);
        permAlbumBtn.setAllCaps(false);
        permAlbumBtn.setBackground(UiTheme.rounded(Color.parseColor("#475569"), UiTheme.dp(this, 10)));
        permAlbumBtn.setOnClickListener(v -> launchAlbumPicker());
        permDeniedBox.addView(permAlbumBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 42)));

        scannerStage.addView(permDeniedBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void buildConfirmStage() {
        confirmStage = new LinearLayout(this);
        confirmStage.setOrientation(LinearLayout.VERTICAL);
        confirmStage.setBackgroundColor(theme.bgPrimary);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(theme.bgHeader);
        header.setPadding(UiTheme.dp(this, 12), UiTheme.dp(this, 10), UiTheme.dp(this, 12), UiTheme.dp(this, 10));
        confirmStage.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button closeBtn = new Button(this);
        closeBtn.setText("← 关闭");
        closeBtn.setTextSize(13);
        closeBtn.setAllCaps(false);
        closeBtn.setTextColor(theme.textPrimary);
        closeBtn.setBackground(UiTheme.rounded(theme.bgInput, UiTheme.dp(this, 8)));
        closeBtn.setPadding(UiTheme.dp(this, 10), UiTheme.dp(this, 4), UiTheme.dp(this, 10), UiTheme.dp(this, 4));
        closeBtn.setMinWidth(0);
        closeBtn.setMinimumWidth(0);
        closeBtn.setMinHeight(0);
        closeBtn.setMinimumHeight(0);
        closeBtn.setOnClickListener(v -> submitConfirm(false));
        header.addView(closeBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(this, 34)));

        TextView hTitle = new TextView(this);
        hTitle.setText("登录确认");
        hTitle.setTextSize(17);
        hTitle.setTypeface(Typeface.DEFAULT_BOLD);
        hTitle.setTextColor(theme.textPrimary);
        hTitle.setGravity(Gravity.CENTER);
        header.addView(hTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(new View(this), new LinearLayout.LayoutParams(UiTheme.dp(this, 56), UiTheme.dp(this, 1)));

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        int pad = UiTheme.dp(this, 24);
        center.setPadding(pad, pad, pad, pad);
        confirmStage.addView(center, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, UiTheme.dp(this, 1), UiTheme.dp(this, 16)));
        card.setPadding(UiTheme.dp(this, 22), UiTheme.dp(this, 26), UiTheme.dp(this, 22), UiTheme.dp(this, 26));
        center.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        confirmDeviceBadge = new TextView(this);
        confirmDeviceBadge.setText("Windows 桌面端");
        confirmDeviceBadge.setTextSize(13);
        confirmDeviceBadge.setTypeface(Typeface.DEFAULT_BOLD);
        confirmDeviceBadge.setTextColor(Color.WHITE);
        confirmDeviceBadge.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(this, 16)));
        confirmDeviceBadge.setPadding(UiTheme.dp(this, 14), UiTheme.dp(this, 6), UiTheme.dp(this, 14), UiTheme.dp(this, 6));
        card.addView(confirmDeviceBadge);

        confirmTitleView = new TextView(this);
        confirmTitleView.setText("确认登录舰桥");
        confirmTitleView.setTextSize(20);
        confirmTitleView.setTypeface(Typeface.DEFAULT_BOLD);
        confirmTitleView.setTextColor(theme.textPrimary);
        confirmTitleView.setGravity(Gravity.CENTER);
        confirmTitleView.setPadding(0, UiTheme.dp(this, 16), 0, UiTheme.dp(this, 6));
        card.addView(confirmTitleView);

        confirmDeviceNameView = new TextView(this);
        confirmDeviceNameView.setTextSize(13);
        confirmDeviceNameView.setTextColor(theme.textSecondary);
        confirmDeviceNameView.setGravity(Gravity.CENTER);
        confirmDeviceNameView.setPadding(0, 0, 0, UiTheme.dp(this, 16));
        card.addView(confirmDeviceNameView);

        confirmAccountView = new TextView(this);
        confirmAccountView.setTextSize(14);
        confirmAccountView.setTextColor(theme.textPrimary);
        confirmAccountView.setGravity(Gravity.CENTER);
        confirmAccountView.setBackground(UiTheme.rounded(theme.bgSecondary, UiTheme.dp(this, 10)));
        confirmAccountView.setPadding(UiTheme.dp(this, 14), UiTheme.dp(this, 12), UiTheme.dp(this, 14), UiTheme.dp(this, 12));
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        accLp.bottomMargin = UiTheme.dp(this, 18);
        card.addView(confirmAccountView, accLp);

        confirmErrorView = new TextView(this);
        confirmErrorView.setTextSize(13);
        confirmErrorView.setTextColor(theme.badgeRed);
        confirmErrorView.setGravity(Gravity.CENTER);
        confirmErrorView.setVisibility(View.GONE);
        confirmErrorView.setPadding(0, 0, 0, UiTheme.dp(this, 12));
        card.addView(confirmErrorView);

        confirmApproveBtn = new Button(this);
        confirmApproveBtn.setText("确认登录");
        confirmApproveBtn.setTextSize(16);
        confirmApproveBtn.setTypeface(Typeface.DEFAULT_BOLD);
        confirmApproveBtn.setAllCaps(false);
        confirmApproveBtn.setTextColor(Color.WHITE);
        confirmApproveBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(this, 10)));
        confirmApproveBtn.setOnClickListener(v -> submitConfirm(true));
        LinearLayout.LayoutParams appLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 46));
        appLp.bottomMargin = UiTheme.dp(this, 10);
        card.addView(confirmApproveBtn, appLp);

        confirmCancelBtn = new Button(this);
        confirmCancelBtn.setText("取消登录");
        confirmCancelBtn.setTextSize(14);
        confirmCancelBtn.setAllCaps(false);
        confirmCancelBtn.setTextColor(theme.textSecondary);
        confirmCancelBtn.setBackground(UiTheme.rounded(theme.bgInput, UiTheme.dp(this, 10)));
        confirmCancelBtn.setOnClickListener(v -> submitConfirm(false));
        card.addView(confirmCancelBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this, 42)));

        confirmSpinner = new ProgressBar(this);
        confirmSpinner.setVisibility(View.GONE);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(UiTheme.dp(this, 28), UiTheme.dp(this, 28));
        spLp.topMargin = UiTheme.dp(this, 12);
        card.addView(confirmSpinner, spLp);
    }

    private void ensureCameraPermission() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            permDeniedBox.setVisibility(View.GONE);
            openCameraIfPermitted();
        } else {
            requestCameraPermission();
        }
    }

    private void requestCameraPermission() {
        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_PERM);
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception ignored) {}
    }

    private void launchAlbumPicker() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try {
            startActivityForResult(Intent.createChooser(i, "选择包含登录二维码的图片"), REQ_PICK_QR_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开相册", Toast.LENGTH_SHORT).show();
        }
    }

    private void openCameraIfPermitted() {
        if (inConfirmStage || !surfaceReady || activeSurfaceTexture == null || camera != null) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            camera = Camera.open(Camera.CameraInfo.CAMERA_FACING_BACK);
            if (camera == null) {
                camera = Camera.open();
            }
            if (camera == null) {
                scanHintView.setText("未检测到可用摄像头，请点击下方「从相册选择二维码」");
                return;
            }
            Camera.Parameters params = camera.getParameters();
            List<String> focusModes = params.getSupportedFocusModes();
            if (focusModes != null) {
                if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) {
                    params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
                } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                    params.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                }
            }

            List<String> flashModes = params.getSupportedFlashModes();
            torchSupported = flashModes != null
                    && flashModes.contains(Camera.Parameters.FLASH_MODE_TORCH)
                    && flashModes.contains(Camera.Parameters.FLASH_MODE_OFF);
            torchEnabled = false;
            updateTorchButtonUi();

            int cw = previewContainerWidth > 0 ? previewContainerWidth : previewTextureView.getWidth();
            int ch = previewContainerHeight > 0 ? previewContainerHeight : previewTextureView.getHeight();
            if (cw <= 0 || ch <= 0) {
                cw = getResources().getDisplayMetrics().widthPixels;
                ch = getResources().getDisplayMetrics().heightPixels;
            }

            QrCameraLayoutHelper.PreviewSize best = choosePreviewSize(params.getSupportedPreviewSizes(), cw, ch);
            if (best != null) {
                params.setPreviewSize(best.getWidth(), best.getHeight());
            }
            try {
                camera.setParameters(params);
            } catch (Exception ignored) {}

            // Cache effective preview dimensions once so frame callback avoids per-frame getParameters() Binder calls
            Camera.Size actualSize = camera.getParameters().getPreviewSize();
            if (actualSize != null && actualSize.width > 0 && actualSize.height > 0) {
                previewWidth = actualSize.width;
                previewHeight = actualSize.height;
            } else if (best != null) {
                previewWidth = best.getWidth();
                previewHeight = best.getHeight();
            }

            camera.setDisplayOrientation(90);
            applyPreviewCenterCropTransform(cw, ch);
            camera.setPreviewTexture(activeSurfaceTexture);
            camera.setPreviewCallback(new FramePreviewCallback(this));
            camera.startPreview();
        } catch (Exception e) {
            releaseCamera();
            scanHintView.setText("相机初始化失败，请点击下方「从相册选择二维码」");
        }
    }

    private QrCameraLayoutHelper.PreviewSize choosePreviewSize(List<Camera.Size> sizes, int containerW, int containerH) {
        if (sizes == null || sizes.isEmpty()) return null;
        List<QrCameraLayoutHelper.PreviewSize> candidates = new ArrayList<>(sizes.size());
        for (Camera.Size s : sizes) {
            if (s != null && s.width > 0 && s.height > 0) {
                candidates.add(new QrCameraLayoutHelper.PreviewSize(s.width, s.height));
            }
        }
        return QrCameraLayoutHelper.chooseBestPreviewSize(candidates, containerW, containerH, 90);
    }

    private void applyPreviewCenterCropTransform(int containerW, int containerH) {
        if (previewTextureView == null || previewWidth <= 0 || previewHeight <= 0 || containerW <= 0 || containerH <= 0) {
            return;
        }
        QrCameraLayoutHelper.CenterCropLayout layout = QrCameraLayoutHelper.computeCenterCropLayout(
                previewWidth, previewHeight, containerW, containerH, 90);
        Matrix matrix = new Matrix();
        matrix.setScale(layout.getScaleX(), layout.getScaleY());
        matrix.postTranslate(layout.getTranslateX(), layout.getTranslateY());
        previewTextureView.setTransform(matrix);
    }

    private void triggerManualFocus() {
        Camera c = camera;
        if (c == null || inConfirmStage || scanLocked.get()) return;
        long now = System.currentTimeMillis();
        if (now - lastManualFocusMs < 800L) return;
        lastManualFocusMs = now;
        try {
            c.cancelAutoFocus();
        } catch (Exception ignored) {}
        try {
            c.autoFocus((success, cam) -> {
                if (cam == null || cam != camera) return;
                try {
                    Camera.Parameters p = cam.getParameters();
                    List<String> modes = p.getSupportedFocusModes();
                    if (modes != null && modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                        p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                        cam.setParameters(p);
                    }
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }

    private void toggleTorch() {
        Camera c = camera;
        if (c == null || !torchSupported) return;
        boolean next = !torchEnabled;
        try {
            Camera.Parameters p = c.getParameters();
            p.setFlashMode(next ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
            c.setParameters(p);
            torchEnabled = next;
            updateTorchButtonUi();
        } catch (Exception ignored) {}
    }

    private void updateTorchButtonUi() {
        if (torchBtn == null) return;
        if (!torchSupported) {
            torchBtn.setVisibility(View.INVISIBLE);
            return;
        }
        torchBtn.setVisibility(View.VISIBLE);
        torchBtn.setText(torchEnabled ? "关灯" : "手电筒");
        torchBtn.setBackground(UiTheme.rounded(
                torchEnabled ? Color.parseColor("#CC07C160") : Color.parseColor("#66000000"),
                UiTheme.dp(this, 8)
        ));
    }

    private void releaseCamera() {
        Camera c = camera;
        camera = null;
        previewWidth = 0;
        previewHeight = 0;
        torchEnabled = false;
        updateTorchButtonUi();
        if (c != null) {
            try {
                c.setPreviewCallback(null);
                c.stopPreview();
                c.release();
            } catch (Exception ignored) {}
        }
    }

    private void onCameraFrame(byte[] data, Camera cam) {
        if (data == null || cam == null || scanLocked.get() || inConfirmStage) return;
        final int w = previewWidth;
        final int h = previewHeight;
        if (w <= 0 || h <= 0 || data.length < w * h) return;

        long now = System.currentTimeMillis();
        if (now - lastDecodeAttemptMs < 120L) return;
        if (!decodingFrame.compareAndSet(false, true)) return;
        lastDecodeAttemptMs = now;

        final byte[] yCopy = new byte[w * h];
        System.arraycopy(data, 0, yCopy, 0, yCopy.length);

        decodePool.execute(() -> {
            try {
                String text = QrDecoder.decodeGrayscale(yCopy, w, h);
                if (text != null && !text.trim().isEmpty()) {
                    uiHandler.post(() -> handleDecodedText(text));
                }
            } catch (Exception ignored) {
            } finally {
                decodingFrame.set(false);
            }
        });
    }

    private void decodeAlbumImage(Uri uri) {
        if (uri == null) return;
        scanHintView.setText("正在识别相册二维码...");
        decodePool.execute(() -> {
            try {
                byte[] bytes;
                try (InputStream in = getContentResolver().openInputStream(uri);
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    if (in == null) throw new IllegalStateException("无法读取图片");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    bytes = bos.toByteArray();
                }
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                int sample = 1;
                int longest = Math.max(bounds.outWidth, bounds.outHeight);
                while (longest / sample > 1600) sample *= 2;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                if (bmp == null) throw new IllegalStateException("无法解码图片");

                int bw = bmp.getWidth();
                int bh = bmp.getHeight();
                int[] pixels = new int[bw * bh];
                bmp.getPixels(pixels, 0, bw, 0, 0, bw, bh);
                bmp.recycle();

                String decoded = QrDecoder.decodeArgb(pixels, bw, bh);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (decoded == null || decoded.trim().isEmpty()) {
                        scanHintView.setText("未在所选图片中识别到二维码，请重试");
                        Toast.makeText(this, "未识别到有效二维码", Toast.LENGTH_SHORT).show();
                    } else {
                        handleDecodedText(decoded);
                    }
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    scanHintView.setText("识别失败，请重新选择图片或使用相机扫码");
                });
            }
        });
    }

    private void handleDecodedText(String rawText) {
        if (inConfirmStage || !scanLocked.compareAndSet(false, true)) return;

        String qrId = QrLoginContract.parseQrLoginId(rawText);
        if (qrId.isEmpty()) {
            scanHintView.setText("不支持的二维码：仅支持舰桥网页端或 Windows 桌面端登录二维码");
            Toast.makeText(this, "无效的舰桥登录二维码", Toast.LENGTH_SHORT).show();
            uiHandler.postDelayed(() -> {
                if (!isFinishing() && !isDestroyed() && !inConfirmStage) {
                    scanLocked.set(false);
                    scanHintView.setText("请对准网页端或 Windows 桌面端「舰桥」登录二维码");
                }
            }, 1800L);
            return;
        }

        scanHintView.setText("已识别二维码，正在校验设备信息...");
        releaseCamera();
        ioPool.execute(() -> {
            try {
                QrLoginContract.QrScanResult res = ApiClient.qrScan(QrScanActivity.this, qrId, asRole);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (res.ok) {
                        showConfirmStage(qrId, res);
                    } else {
                        scanHintView.setText(res.errorMessage);
                        Toast.makeText(QrScanActivity.this, res.errorMessage, Toast.LENGTH_LONG).show();
                        uiHandler.postDelayed(() -> {
                            if (!isFinishing() && !isDestroyed() && !inConfirmStage) {
                                scanLocked.set(false);
                                openCameraIfPermitted();
                            }
                        }, 2000L);
                    }
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    String msg = "网络异常：" + e.getMessage();
                    scanHintView.setText(msg);
                    Toast.makeText(QrScanActivity.this, msg, Toast.LENGTH_SHORT).show();
                    scanLocked.set(false);
                    openCameraIfPermitted();
                });
            }
        });
    }

    private void showConfirmStage(String qrId, QrLoginContract.QrScanResult info) {
        inConfirmStage = true;
        confirmSubmitted = false;
        activeQrId = (info.qrId != null && !info.qrId.isEmpty()) ? info.qrId : qrId;

        applySystemBarTheme(theme.night);
        scannerStage.setVisibility(View.GONE);
        confirmStage.setVisibility(View.VISIBLE);

        String targetLabel = info.clientTypeLabel();
        confirmDeviceBadge.setText(targetLabel);
        confirmTitleView.setText("确认登录舰桥" + targetLabel);

        String dev = (info.deviceName != null && !info.deviceName.trim().isEmpty())
                ? ("目标设备：" + info.deviceName.trim())
                : "正在请求授权登录";
        if (info.expiresIn > 0) {
            dev = dev + "（" + info.expiresIn + "s 内有效）";
        }
        confirmDeviceNameView.setText(dev);

        String roleStr = info.roleLabel();
        String disp = (info.displayName != null && !info.displayName.trim().isEmpty()) ? info.displayName.trim() : "当前账号";
        confirmAccountView.setText("授权账号：" + (roleStr.isEmpty() ? disp : (roleStr + " · " + disp)));
        confirmErrorView.setVisibility(View.GONE);
        setConfirmLoading(false);
    }

    private void submitConfirm(boolean approve) {
        if (confirmSubmitted || activeQrId.isEmpty()) {
            finish();
            return;
        }
        confirmSubmitted = true;
        confirmErrorView.setVisibility(View.GONE);
        setConfirmLoading(true);
        final String qrId = activeQrId;

        ioPool.execute(() -> {
            try {
                QrLoginContract.QrConfirmResult res = ApiClient.qrConfirm(QrScanActivity.this, qrId, approve);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setConfirmLoading(false);
                    if (res.ok) {
                        Toast.makeText(QrScanActivity.this, approve ? "已确认授权电脑端登录" : "已取消本次扫码登录", Toast.LENGTH_SHORT).show();
                        finish();
                    } else if (!approve) {
                        finish();
                    } else {
                        confirmSubmitted = false;
                        confirmErrorView.setText(res.errorMessage);
                        confirmErrorView.setVisibility(View.VISIBLE);
                    }
                });
            } catch (Exception e) {
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setConfirmLoading(false);
                    if (!approve) {
                        finish();
                        return;
                    }
                    confirmSubmitted = false;
                    confirmErrorView.setText("网络异常：" + e.getMessage());
                    confirmErrorView.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private void setConfirmLoading(boolean loading) {
        confirmApproveBtn.setEnabled(!loading);
        confirmCancelBtn.setEnabled(!loading);
        confirmApproveBtn.setAlpha(loading ? 0.6f : 1.0f);
        confirmSpinner.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA_PERM) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                permDeniedBox.setVisibility(View.GONE);
                openCameraIfPermitted();
            } else {
                permDeniedBox.setVisibility(View.VISIBLE);
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_QR_IMAGE && resultCode == RESULT_OK && data != null) {
            decodeAlbumImage(data.getData());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!inConfirmStage && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            permDeniedBox.setVisibility(View.GONE);
            openCameraIfPermitted();
        }
    }

    @Override
    protected void onPause() {
        releaseCamera();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (inConfirmStage && !confirmSubmitted && !activeQrId.isEmpty()) {
            submitConfirm(false);
            return;
        }
        super.onBackPressed();
    }

    private boolean isSystemNightMode() {
        int uiMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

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
        }
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        releaseCamera();
        decodePool.shutdownNow();
        ioPool.shutdownNow();
        super.onDestroy();
    }
}
