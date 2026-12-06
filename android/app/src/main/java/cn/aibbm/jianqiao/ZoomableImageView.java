package cn.aibbm.jianqiao;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewParent;
import android.widget.ImageView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class ZoomableImageView extends ImageView {
    public interface OnHorizontalSwipeListener {
        void onSwipeNext();
        void onSwipePrev();
    }

    private static final float MIN_SCALE = ImageZoomDecodeHelper.MIN_SCALE;
    private static final long REGION_DEBOUNCE_MS = 70L;

    private final Matrix matrix = new Matrix();
    private final float[] matrixVals = new float[9];
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Paint regionPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF regionDrawDstRect = new RectF();
    private final AtomicInteger regionRequestGen = new AtomicInteger(0);
    private final Object decoderLock = new Object();

    private ExecutorService regionExecutor;
    private BitmapRegionDecoder regionDecoder;
    private boolean regionDecoderFailed = false;
    private File originalFile;
    private int originalRawWidth = 0;
    private int originalRawHeight = 0;
    private int originalExifOrientation = ImageZoomDecodeHelper.EXIF_NORMAL;

    private Bitmap regionBitmap;
    private RectF regionBaseRect;

    private float baseScale = 1.0f;
    private float currentZoom = 1.0f;
    private float maxScale = ImageZoomDecodeHelper.MIN_MAX_SCALE;
    private final PointF lastTouch = new PointF();
    private boolean dragging = false;
    private OnHorizontalSwipeListener swipeListener;
    private final Runnable debouncedRegionTask = this::triggerRegionDecode;

    private static final class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
        private final ZoomableImageView view;

        ScaleListener(ZoomableImageView view) {
            this.view = view;
        }

        @Override
        public boolean onScale(ScaleGestureDetector detector) {
            float factor = detector.getScaleFactor();
            if (Float.isNaN(factor) || Float.isInfinite(factor) || factor <= 0f) {
                return false;
            }
            view.applyZoom(view.currentZoom * factor, detector.getFocusX(), detector.getFocusY());
            return true;
        }
    }

    private static final class TapAndFlingListener extends GestureDetector.SimpleOnGestureListener {
        private final ZoomableImageView view;

        TapAndFlingListener(ZoomableImageView view) {
            this.view = view;
        }

        @Override
        public boolean onDoubleTap(MotionEvent e) {
            if (view.currentZoom > 1.05f) {
                view.resetZoom();
            } else {
                view.applyZoom(ImageZoomDecodeHelper.DOUBLE_TAP_ZOOM, e.getX(), e.getY());
            }
            return true;
        }

        @Override
        public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
            if (view.swipeListener != null && view.currentZoom <= 1.03f && e1 != null && e2 != null) {
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > Math.abs(dy) * 1.3f && Math.abs(dx) > 100f && Math.abs(velocityX) > 300f) {
                    if (dx < 0) {
                        view.swipeListener.onSwipeNext();
                    } else {
                        view.swipeListener.onSwipePrev();
                    }
                    return true;
                }
            }
            return false;
        }
    }

    public ZoomableImageView(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        scaleDetector = new ScaleGestureDetector(context, new ScaleListener(this));
        gestureDetector = new GestureDetector(context, new TapAndFlingListener(this));
    }

    public void setOnHorizontalSwipeListener(OnHorizontalSwipeListener listener) {
        this.swipeListener = listener;
    }

    /**
     * Attaches the local original image file so zoomed viewports can decode razor-sharp
     * local tiles via BitmapRegionDecoder, matching system gallery clarity.
     */
    public void setOriginalImageSource(File file, int rawWidth, int rawHeight, int exifOrientation) {
        clearRegionTile();
        closeRegionDecoder();
        this.originalFile = file;
        this.originalRawWidth = Math.max(0, rawWidth);
        this.originalRawHeight = Math.max(0, rawHeight);
        this.originalExifOrientation = exifOrientation > 0 ? exifOrientation : ImageZoomDecodeHelper.EXIF_NORMAL;
        this.regionDecoderFailed = false;
        updateDynamicMaxScale();
    }

    @Override
    public void setImageBitmap(Bitmap bm) {
        clearRegionTile();
        super.setImageBitmap(bm);
        post(this::fitToScreen);
    }

    @Override
    public void setImageDrawable(Drawable drawable) {
        clearRegionTile();
        super.setImageDrawable(drawable);
        post(this::fitToScreen);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            fitToScreen();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseResources();
        super.onDetachedFromWindow();
    }

    public void releaseResources() {
        uiHandler.removeCallbacks(debouncedRegionTask);
        regionRequestGen.incrementAndGet();
        clearRegionTile();
        closeRegionDecoder();
        ExecutorService exec = regionExecutor;
        regionExecutor = null;
        if (exec != null) {
            try {
                exec.shutdownNow();
            } catch (Throwable ignored) {}
        }
    }

    public void resetZoom() {
        clearRegionTile();
        fitToScreen();
    }

    public float getCurrentZoom() {
        return currentZoom;
    }

    public float getMaxScale() {
        return maxScale;
    }

    public void zoomByStep(float targetZoom) {
        applyZoom(targetZoom, getWidth() * 0.5f, getHeight() * 0.5f);
    }

    private void updateDynamicMaxScale() {
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        int dispW;
        int dispH;
        if (originalRawWidth > 0 && originalRawHeight > 0) {
            dispW = ImageZoomDecodeHelper.displayedWidth(originalRawWidth, originalRawHeight, originalExifOrientation);
            dispH = ImageZoomDecodeHelper.displayedHeight(originalRawWidth, originalRawHeight, originalExifOrientation);
        } else {
            Drawable d = getDrawable();
            dispW = d != null ? d.getIntrinsicWidth() : 0;
            dispH = d != null ? d.getIntrinsicHeight() : 0;
        }
        maxScale = ImageZoomDecodeHelper.computeDynamicMaxScale(dispW, dispH, vw, vh);
    }

    private void fitToScreen() {
        Drawable d = getDrawable();
        int vw = getWidth();
        int vh = getHeight();
        if (d == null || vw <= 0 || vh <= 0) return;

        int dw = d.getIntrinsicWidth();
        int dh = d.getIntrinsicHeight();
        if (dw <= 0 || dh <= 0) return;

        updateDynamicMaxScale();

        float sx = (float) vw / (float) dw;
        float sy = (float) vh / (float) dh;
        baseScale = Math.min(sx, sy);
        currentZoom = 1.0f;

        float dx = (vw - dw * baseScale) * 0.5f;
        float dy = (vh - dh * baseScale) * 0.5f;

        matrix.reset();
        matrix.postScale(baseScale, baseScale);
        matrix.postTranslate(dx, dy);
        setImageMatrix(matrix);
        clearRegionTile();
    }

    private void applyZoom(float desiredZoom, float focusX, float focusY) {
        Drawable d = getDrawable();
        if (d == null || getWidth() <= 0 || getHeight() <= 0) return;

        float clamped = Math.max(MIN_SCALE, Math.min(maxScale, desiredZoom));
        float delta = clamped / currentZoom;
        currentZoom = clamped;

        matrix.postScale(delta, delta, focusX, focusY);
        fixTranslation();
        setImageMatrix(matrix);

        if (currentZoom <= 1.03f) {
            clearRegionTile();
        } else {
            scheduleRegionDecode();
        }
    }

    private void fixTranslation() {
        Drawable d = getDrawable();
        if (d == null) return;
        int dw = d.getIntrinsicWidth();
        int dh = d.getIntrinsicHeight();
        int vw = getWidth();
        int vh = getHeight();
        if (dw <= 0 || dh <= 0 || vw <= 0 || vh <= 0) return;

        matrix.getValues(matrixVals);
        float tx = matrixVals[Matrix.MTRANS_X];
        float ty = matrixVals[Matrix.MTRANS_Y];
        float scaleX = matrixVals[Matrix.MSCALE_X];
        float scaleY = matrixVals[Matrix.MSCALE_Y];

        float contentW = dw * scaleX;
        float contentH = dh * scaleY;

        float fixX = computeFixDelta(tx, vw, contentW);
        float fixY = computeFixDelta(ty, vh, contentH);
        if (fixX != 0f || fixY != 0f) {
            matrix.postTranslate(fixX, fixY);
        }
    }

    private float computeFixDelta(float trans, float viewSize, float contentSize) {
        if (contentSize <= viewSize) {
            float target = (viewSize - contentSize) * 0.5f;
            return target - trans;
        }
        float minTrans = viewSize - contentSize;
        if (trans < minTrans) return minTrans - trans;
        if (trans > 0f) return -trans;
        return 0f;
    }

    private void scheduleRegionDecode() {
        if (originalFile == null || regionDecoderFailed) return;
        uiHandler.removeCallbacks(debouncedRegionTask);
        uiHandler.postDelayed(debouncedRegionTask, REGION_DEBOUNCE_MS);
    }

    private void triggerRegionDecode() {
        if (originalFile == null || regionDecoderFailed || getWidth() <= 0 || getHeight() <= 0) return;
        Drawable d = getDrawable();
        if (d == null) return;
        int baseW = d.getIntrinsicWidth();
        int baseH = d.getIntrinsicHeight();
        if (baseW <= 0 || baseH <= 0) return;

        matrix.getValues(matrixVals);
        float scaleX = matrixVals[Matrix.MSCALE_X];
        float scaleY = matrixVals[Matrix.MSCALE_Y];
        float transX = matrixVals[Matrix.MTRANS_X];
        float transY = matrixVals[Matrix.MTRANS_Y];

        ImageZoomDecodeHelper.RegionRequest req = ImageZoomDecodeHelper.computeViewportRegionRequest(
                getWidth(),
                getHeight(),
                baseW,
                baseH,
                scaleX,
                scaleY,
                transX,
                transY,
                originalRawWidth,
                originalRawHeight,
                originalExifOrientation,
                currentZoom
        );
        if (req == null) {
            return;
        }

        final int token = regionRequestGen.incrementAndGet();
        final File targetFile = originalFile;
        final int exifOrient = originalExifOrientation;
        if (regionExecutor == null || regionExecutor.isShutdown()) {
            regionExecutor = Executors.newSingleThreadExecutor();
        }
        try {
            regionExecutor.execute(() -> decodeRegionInBackground(token, targetFile, req, exifOrient));
        } catch (Throwable ignored) {}
    }

    private void decodeRegionInBackground(
            int token,
            File file,
            ImageZoomDecodeHelper.RegionRequest req,
            int exifOrient
    ) {
        if (token != regionRequestGen.get()) return;
        Bitmap decoded = null;
        try {
            BitmapRegionDecoder decoder = ensureRegionDecoder(file);
            if (decoder == null || decoder.isRecycled()) return;
            if (token != regionRequestGen.get()) return;

            ImageZoomDecodeHelper.PixelRect src = req.getRawSourceRect();
            Rect crop = new Rect(src.getLeft(), src.getTop(), src.getRight(), src.getBottom());
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = Math.max(1, req.getSampleSize());
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try {
                synchronized (decoderLock) {
                    if (regionDecoder != null && !regionDecoder.isRecycled()) {
                        decoded = regionDecoder.decodeRegion(crop, opts);
                    }
                }
            } catch (OutOfMemoryError oom) {
                opts.inSampleSize = Math.max(2, opts.inSampleSize * 2);
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                synchronized (decoderLock) {
                    if (regionDecoder != null && !regionDecoder.isRecycled()) {
                        decoded = regionDecoder.decodeRegion(crop, opts);
                    }
                }
            }

            if (decoded != null && exifOrient != ImageZoomDecodeHelper.EXIF_NORMAL) {
                Bitmap oriented = applyExifTransform(decoded, exifOrient);
                if (oriented != null && oriented != decoded) {
                    decoded.recycle();
                    decoded = oriented;
                }
            }
        } catch (Throwable ignored) {
            // Gracefully fall back to 4096px HD base bitmap on unsupported format
            regionDecoderFailed = true;
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
            return;
        }

        if (decoded == null) return;
        final Bitmap finalTile = decoded;
        final RectF baseDst = new RectF(
                req.getBaseBitmapLeft(),
                req.getBaseBitmapTop(),
                req.getBaseBitmapRight(),
                req.getBaseBitmapBottom()
        );
        uiHandler.post(() -> {
            if (token != regionRequestGen.get() || !isAttachedToWindow()) {
                if (!finalTile.isRecycled()) {
                    finalTile.recycle();
                }
                return;
            }
            Bitmap old = regionBitmap;
            regionBitmap = finalTile;
            regionBaseRect = baseDst;
            invalidate();
            if (old != null && old != finalTile && !old.isRecycled()) {
                old.recycle();
            }
        });
    }

    @SuppressWarnings("deprecation")
    private BitmapRegionDecoder ensureRegionDecoder(File file) {
        synchronized (decoderLock) {
            if (regionDecoder != null && !regionDecoder.isRecycled()) {
                return regionDecoder;
            }
            if (file == null || !file.isFile()) return null;
            try {
                regionDecoder = BitmapRegionDecoder.newInstance(file.getAbsolutePath(), false);
                return regionDecoder;
            } catch (Throwable ignored) {
                regionDecoderFailed = true;
                return null;
            }
        }
    }

    private void closeRegionDecoder() {
        synchronized (decoderLock) {
            if (regionDecoder != null) {
                try {
                    if (!regionDecoder.isRecycled()) {
                        regionDecoder.recycle();
                    }
                } catch (Throwable ignored) {}
                regionDecoder = null;
            }
        }
    }

    private void clearRegionTile() {
        uiHandler.removeCallbacks(debouncedRegionTask);
        regionRequestGen.incrementAndGet();
        Bitmap old = regionBitmap;
        regionBitmap = null;
        regionBaseRect = null;
        if (old != null && !old.isRecycled()) {
            old.recycle();
        }
    }

    private static Bitmap applyExifTransform(Bitmap bmp, int orient) {
        Matrix m = new Matrix();
        switch (orient) {
            case ImageZoomDecodeHelper.EXIF_FLIP_HORIZONTAL:
                m.postScale(-1f, 1f);
                break;
            case ImageZoomDecodeHelper.EXIF_ROTATE_180:
                m.postRotate(180f);
                break;
            case ImageZoomDecodeHelper.EXIF_FLIP_VERTICAL:
                m.postScale(1f, -1f);
                break;
            case ImageZoomDecodeHelper.EXIF_TRANSPOSE:
                m.postRotate(90f);
                m.postScale(-1f, 1f);
                break;
            case ImageZoomDecodeHelper.EXIF_ROTATE_90:
                m.postRotate(90f);
                break;
            case ImageZoomDecodeHelper.EXIF_TRANSVERSE:
                m.postRotate(270f);
                m.postScale(-1f, 1f);
                break;
            case ImageZoomDecodeHelper.EXIF_ROTATE_270:
                m.postRotate(270f);
                break;
            default:
                return bmp;
        }
        try {
            return Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        } catch (Throwable ignored) {
            return bmp;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Bitmap tile = regionBitmap;
        RectF baseRect = regionBaseRect;
        if (tile != null && !tile.isRecycled() && baseRect != null) {
            matrix.mapRect(regionDrawDstRect, baseRect);
            canvas.drawBitmap(tile, null, regionDrawDstRect, regionPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);

        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                lastTouch.set(event.getX(), event.getY());
                dragging = true;
                updateParentIntercept();
                break;
            case MotionEvent.ACTION_MOVE:
                if (dragging && !scaleDetector.isInProgress() && currentZoom > 1.01f && event.getPointerCount() == 1) {
                    float dx = event.getX() - lastTouch.x;
                    float dy = event.getY() - lastTouch.y;
                    matrix.postTranslate(dx, dy);
                    fixTranslation();
                    setImageMatrix(matrix);
                    lastTouch.set(event.getX(), event.getY());
                } else {
                    lastTouch.set(event.getX(), event.getY());
                }
                updateParentIntercept();
                break;
            case MotionEvent.ACTION_POINTER_UP:
                int remainingIdx = event.getActionIndex() == 0 ? 1 : 0;
                if (remainingIdx < event.getPointerCount()) {
                    lastTouch.set(event.getX(remainingIdx), event.getY(remainingIdx));
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (currentZoom > 1.03f) {
                    scheduleRegionDecode();
                }
                break;
            default:
                break;
        }
        return true;
    }

    private void updateParentIntercept() {
        ViewParent parent = getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(currentZoom > 1.01f || scaleDetector.isInProgress());
        }
    }
}
