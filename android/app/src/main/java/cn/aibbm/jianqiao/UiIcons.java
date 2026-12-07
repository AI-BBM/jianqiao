package cn.aibbm.jianqiao;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

public final class UiIcons {
    public static final int ICON_SEARCH = 1;
    public static final int ICON_PLUS_CIRCLE = 2;
    public static final int ICON_BACK = 3;
    public static final int ICON_MORE = 4;
    public static final int ICON_NAV_MSG = 5;
    public static final int ICON_NAV_CONFIG = 6;
    public static final int ICON_GALLERY = 7;
    public static final int ICON_VIDEO = 8;
    public static final int ICON_FOLDER = 9;
    public static final int ICON_CHEVRON_RIGHT = 10;
    public static final int ICON_CLOSE = 11;
    public static final int ICON_CAMERA = 12;

    private UiIcons() {}

    public static IconView create(Context ctx, int iconType, int color, float strokeDp) {
        return new IconView(ctx, iconType, color, strokeDp);
    }

    public static final class IconView extends View {
        private final int iconType;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final float strokeDp;

        public IconView(Context ctx, int iconType, int color, float strokeDp) {
            super(ctx);
            this.iconType = iconType;
            this.strokeDp = strokeDp;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(color);
            strokePaint.setStrokeWidth(UiTheme.dpf(ctx, strokeDp));

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(color);
        }

        public void setIconColor(int color) {
            strokePaint.setColor(color);
            fillPaint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth() - getPaddingLeft() - getPaddingRight();
            float h = getHeight() - getPaddingTop() - getPaddingBottom();
            if (w <= 0f || h <= 0f) return;
            float size = Math.min(w, h);
            float cx = getPaddingLeft() + w * 0.5f;
            float cy = getPaddingTop() + h * 0.5f;
            float left = cx - size * 0.5f;
            float top = cy - size * 0.5f;

            switch (iconType) {
                case ICON_SEARCH:
                    drawSearch(canvas, left, top, size);
                    break;
                case ICON_PLUS_CIRCLE:
                    drawPlusCircle(canvas, cx, cy, size);
                    break;
                case ICON_BACK:
                    drawBack(canvas, cx, cy, size);
                    break;
                case ICON_MORE:
                    drawMore(canvas, cx, cy, size);
                    break;
                case ICON_NAV_MSG:
                    drawNavMsg(canvas, cx, cy, size);
                    break;
                case ICON_NAV_CONFIG:
                    drawNavConfig(canvas, cx, cy, size);
                    break;
                case ICON_GALLERY:
                    drawGallery(canvas, left, top, size);
                    break;
                case ICON_VIDEO:
                    drawVideo(canvas, left, top, size);
                    break;
                case ICON_FOLDER:
                    drawFolder(canvas, left, top, size);
                    break;
                case ICON_CHEVRON_RIGHT:
                    drawChevronRight(canvas, cx, cy, size);
                    break;
                case ICON_CLOSE:
                    drawClose(canvas, cx, cy, size);
                    break;
                case ICON_CAMERA:
                    drawCamera(canvas, left, top, size);
                    break;
                default:
                    break;
            }
        }

        private void drawSearch(Canvas c, float l, float t, float s) {
            float r = s * 0.30f;
            float ccx = l + s * 0.43f;
            float ccy = t + s * 0.43f;
            c.drawCircle(ccx, ccy, r, strokePaint);
            float offset = r * 0.72f;
            c.drawLine(ccx + offset, ccy + offset, l + s * 0.86f, t + s * 0.86f, strokePaint);
        }

        private void drawPlusCircle(Canvas c, float cx, float cy, float s) {
            float r = s * 0.41f;
            c.drawCircle(cx, cy, r, strokePaint);
            float arm = r * 0.48f;
            c.drawLine(cx - arm, cy, cx + arm, cy, strokePaint);
            c.drawLine(cx, cy - arm, cx, cy + arm, strokePaint);
        }

        private void drawBack(Canvas c, float cx, float cy, float s) {
            float dx = s * 0.16f;
            float dy = s * 0.30f;
            path.reset();
            path.moveTo(cx + dx, cy - dy);
            path.lineTo(cx - dx, cy);
            path.lineTo(cx + dx, cy + dy);
            c.drawPath(path, strokePaint);
        }

        private void drawChevronRight(Canvas c, float cx, float cy, float s) {
            float dx = s * 0.15f;
            float dy = s * 0.27f;
            path.reset();
            path.moveTo(cx - dx, cy - dy);
            path.lineTo(cx + dx, cy);
            path.lineTo(cx - dx, cy + dy);
            c.drawPath(path, strokePaint);
        }

        private void drawClose(Canvas c, float cx, float cy, float s) {
            float d = s * 0.24f;
            c.drawLine(cx - d, cy - d, cx + d, cy + d, strokePaint);
            c.drawLine(cx + d, cy - d, cx - d, cy + d, strokePaint);
        }

        private void drawMore(Canvas c, float cx, float cy, float s) {
            float r = Math.max(2f, s * 0.085f);
            float step = s * 0.28f;
            c.drawCircle(cx - step, cy, r, fillPaint);
            c.drawCircle(cx, cy, r, fillPaint);
            c.drawCircle(cx + step, cy, r, fillPaint);
        }

        private void drawNavMsg(Canvas c, float cx, float cy, float s) {
            float rx = s * 0.39f;
            float ry = s * 0.33f;
            float bcy = cy - s * 0.04f;
            rect.set(cx - rx, bcy - ry, cx + rx, bcy + ry);
            path.reset();
            path.addArc(rect, 130f, 325f);
            path.lineTo(cx - rx * 0.72f, bcy + ry + s * 0.13f);
            path.close();
            c.drawPath(path, strokePaint);
        }

        private void drawNavConfig(Canvas c, float cx, float cy, float s) {
            float innerR = s * 0.15f;
            float bodyR = s * 0.29f;
            float toothOuter = s * 0.41f;
            c.drawCircle(cx, cy, innerR, strokePaint);
            c.drawCircle(cx, cy, bodyR, strokePaint);
            for (int i = 0; i < 8; i++) {
                double rad = Math.toRadians(i * 45.0);
                float cos = (float) Math.cos(rad);
                float sin = (float) Math.sin(rad);
                c.drawLine(
                        cx + cos * bodyR,
                        cy + sin * bodyR,
                        cx + cos * toothOuter,
                        cy + sin * toothOuter,
                        strokePaint
                );
            }
        }

        private void drawGallery(Canvas c, float l, float t, float s) {
            float m = s * 0.12f;
            float rad = s * 0.14f;
            rect.set(l + m, t + m, l + s - m, t + s - m);
            c.drawRoundRect(rect, rad, rad, strokePaint);
            c.drawCircle(l + s * 0.34f, t + s * 0.36f, s * 0.07f, fillPaint);
            path.reset();
            path.moveTo(l + m + s * 0.06f, t + s - m - s * 0.08f);
            path.lineTo(l + s * 0.42f, t + s * 0.54f);
            path.lineTo(l + s * 0.56f, t + s * 0.67f);
            path.lineTo(l + s * 0.70f, t + s * 0.47f);
            path.lineTo(l + s - m - s * 0.06f, t + s - m - s * 0.08f);
            c.drawPath(path, strokePaint);
        }

        private void drawVideo(Canvas c, float l, float t, float s) {
            float top = t + s * 0.24f;
            float bot = t + s * 0.76f;
            rect.set(l + s * 0.10f, top, l + s * 0.64f, bot);
            c.drawRoundRect(rect, s * 0.12f, s * 0.12f, strokePaint);
            path.reset();
            path.moveTo(l + s * 0.66f, t + s * 0.41f);
            path.lineTo(l + s * 0.90f, t + s * 0.28f);
            path.lineTo(l + s * 0.90f, t + s * 0.72f);
            path.lineTo(l + s * 0.66f, t + s * 0.59f);
            path.close();
            c.drawPath(path, strokePaint);
        }

        private void drawFolder(Canvas c, float l, float t, float s) {
            path.reset();
            float x1 = l + s * 0.12f;
            float x2 = l + s * 0.88f;
            float yTop = t + s * 0.22f;
            float yTab = t + s * 0.34f;
            float yBot = t + s * 0.80f;
            path.moveTo(x1, yTop + s * 0.06f);
            path.lineTo(x1, yBot - s * 0.06f);
            path.quadTo(x1, yBot, x1 + s * 0.06f, yBot);
            path.lineTo(x2 - s * 0.06f, yBot);
            path.quadTo(x2, yBot, x2, yBot - s * 0.06f);
            path.lineTo(x2, yTab + s * 0.05f);
            path.quadTo(x2, yTab, x2 - s * 0.06f, yTab);
            path.lineTo(l + s * 0.50f, yTab);
            path.lineTo(l + s * 0.42f, yTop);
            path.lineTo(x1 + s * 0.06f, yTop);
            path.quadTo(x1, yTop, x1, yTop + s * 0.06f);
            path.close();
            c.drawPath(path, strokePaint);
        }

        private void drawCamera(Canvas c, float l, float t, float s) {
            float bodyLeft = l + s * 0.10f;
            float bodyRight = l + s * 0.90f;
            float bodyTop = t + s * 0.28f;
            float bodyBot = t + s * 0.82f;
            float rad = s * 0.12f;

            // Camera body outline
            rect.set(bodyLeft, bodyTop, bodyRight, bodyBot);
            c.drawRoundRect(rect, rad, rad, strokePaint);

            // Top viewfinder trapezoid
            path.reset();
            path.moveTo(l + s * 0.30f, bodyTop);
            path.lineTo(l + s * 0.37f, t + s * 0.17f);
            path.lineTo(l + s * 0.63f, t + s * 0.17f);
            path.lineTo(l + s * 0.70f, bodyTop);
            c.drawPath(path, strokePaint);

            // Center circular lens
            c.drawCircle(l + s * 0.50f, t + s * 0.55f, s * 0.16f, strokePaint);

            // Subtle flash indicator dot
            c.drawCircle(l + s * 0.76f, t + s * 0.40f, s * 0.035f, fillPaint);
        }
    }
}
