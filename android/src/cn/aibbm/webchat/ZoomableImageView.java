package cn.aibbm.webchat;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewParent;
import android.widget.ImageView;

public final class ZoomableImageView extends ImageView {
    public interface OnHorizontalSwipeListener {
        void onSwipeNext();
        void onSwipePrev();
    }

    private static final float MIN_SCALE = 1.0f;
    private static final float MAX_SCALE = 5.0f;

    private final Matrix matrix = new Matrix();
    private final float[] matrixVals = new float[9];
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;

    private float baseScale = 1.0f;
    private float currentZoom = 1.0f;
    private final PointF lastTouch = new PointF();
    private boolean dragging = false;
    private OnHorizontalSwipeListener swipeListener;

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
                view.applyZoom(2.5f, e.getX(), e.getY());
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

    @Override
    public void setImageBitmap(Bitmap bm) {
        super.setImageBitmap(bm);
        post(this::fitToScreen);
    }

    @Override
    public void setImageDrawable(Drawable drawable) {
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

    public void resetZoom() {
        fitToScreen();
    }

    public float getCurrentZoom() {
        return currentZoom;
    }

    public void zoomByStep(float targetZoom) {
        applyZoom(targetZoom, getWidth() * 0.5f, getHeight() * 0.5f);
    }

    private void fitToScreen() {
        Drawable d = getDrawable();
        int vw = getWidth();
        int vh = getHeight();
        if (d == null || vw <= 0 || vh <= 0) return;

        int dw = d.getIntrinsicWidth();
        int dh = d.getIntrinsicHeight();
        if (dw <= 0 || dh <= 0) return;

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
    }

    private void applyZoom(float desiredZoom, float focusX, float focusY) {
        Drawable d = getDrawable();
        if (d == null || getWidth() <= 0 || getHeight() <= 0) return;

        float clamped = Math.max(MIN_SCALE, Math.min(MAX_SCALE, desiredZoom));
        float delta = clamped / currentZoom;
        currentZoom = clamped;

        matrix.postScale(delta, delta, focusX, focusY);
        fixTranslation();
        setImageMatrix(matrix);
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
