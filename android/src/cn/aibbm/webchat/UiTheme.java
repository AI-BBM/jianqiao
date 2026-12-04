package cn.aibbm.webchat;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

public final class UiTheme {
    public final boolean night;
    public final int bgPrimary;
    public final int bgSecondary;
    public final int bgCard;
    public final int bgInput;
    public final int bgHeader;
    public final int bgSection;
    public final int textPrimary;
    public final int textSecondary;
    public final int textMuted;
    public final int divider;
    public final int accentGreen;
    public final int badgeRed;
    public final int bubbleMine;
    public final int bubbleOther;
    public final int bubbleSystem;

    public UiTheme(boolean night) {
        this.night = night;
        if (night) {
            this.bgPrimary = Color.parseColor("#111111");
            this.bgSecondary = Color.parseColor("#191919");
            this.bgCard = Color.parseColor("#1F1F1F");
            this.bgInput = Color.parseColor("#2A2A2A");
            this.bgHeader = Color.parseColor("#181818");
            this.bgSection = Color.parseColor("#161616");
            this.textPrimary = Color.parseColor("#F1F5F9");
            this.textSecondary = Color.parseColor("#94A3B8");
            this.textMuted = Color.parseColor("#64748B");
            this.divider = Color.parseColor("#2C2C2C");
            this.accentGreen = Color.parseColor("#07C160");
            this.badgeRed = Color.parseColor("#FA5151");
            this.bubbleMine = Color.parseColor("#2A6F46");
            this.bubbleOther = Color.parseColor("#242424");
            this.bubbleSystem = Color.parseColor("#2A2A2A");
        } else {
            this.bgPrimary = Color.parseColor("#EDEDED");
            this.bgSecondary = Color.parseColor("#F7F8FA");
            this.bgCard = Color.parseColor("#FFFFFF");
            this.bgInput = Color.parseColor("#F3F4F6");
            this.bgHeader = Color.parseColor("#FFFFFF");
            this.bgSection = Color.parseColor("#F1F5F9");
            this.textPrimary = Color.parseColor("#0F172A");
            this.textSecondary = Color.parseColor("#475569");
            this.textMuted = Color.parseColor("#94A3B8");
            this.divider = Color.parseColor("#E2E8F0");
            this.accentGreen = Color.parseColor("#07C160");
            this.badgeRed = Color.parseColor("#FA5151");
            this.bubbleMine = Color.parseColor("#95EC69");
            this.bubbleOther = Color.parseColor("#FFFFFF");
            this.bubbleSystem = Color.parseColor("#E2E8F0");
        }
    }

    public static int dp(Context ctx, int dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable rounded(int fillColor, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable roundedBordered(int fillColor, int strokeColor, int strokePx, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setStroke(strokePx, strokeColor);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable circle(int fillColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        return d;
    }
}
