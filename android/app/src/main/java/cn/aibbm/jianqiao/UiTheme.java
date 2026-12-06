package cn.aibbm.jianqiao;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

public final class UiTheme {
    public static final int[] AVATAR_PALETTE = new int[]{
            Color.parseColor("#2563EB"), // Royal Blue (舰桥)
            Color.parseColor("#00B551"), // Emerald Green (AG)
            Color.parseColor("#0D7A6F"), // Deep Teal (山人)
            Color.parseColor("#4B586E"), // Slate (杭州 / 期货 / 财经)
            Color.parseColor("#D97706"), // Warm Amber (外贸)
            Color.parseColor("#4F46E5")  // Indigo
    };

    public final boolean night;
    public final int bgPrimary;
    public final int bgSecondary;
    public final int bgCard;
    public final int bgPinnedRow;
    public final int bgInput;
    public final int bgHeader;
    public final int bgSection;
    public final int bgPillTrack;
    public final int bgPillActive;
    public final int bgBottomBar;
    public final int textPrimary;
    public final int textSecondary;
    public final int textMuted;
    public final int divider;
    public final int accentGreen;
    public final int badgeRed;
    public final int bubbleMine;
    public final int bubbleOther;
    public final int bubbleSystem;
    public final int officialBadgeBg;
    public final int officialBadgeText;
    public final int assistantBadgeBg;
    public final int assistantBadgeText;

    public UiTheme(boolean night) {
        this.night = night;
        if (night) {
            this.bgPrimary = Color.parseColor("#111111");
            this.bgSecondary = Color.parseColor("#191919");
            this.bgCard = Color.parseColor("#1C1C1C");
            this.bgPinnedRow = Color.parseColor("#242424");
            this.bgInput = Color.parseColor("#2A2A2A");
            this.bgHeader = Color.parseColor("#181818");
            this.bgSection = Color.parseColor("#161616");
            this.bgPillTrack = Color.parseColor("#242424");
            this.bgPillActive = Color.parseColor("#333333");
            this.bgBottomBar = Color.parseColor("#181818");
            this.textPrimary = Color.parseColor("#F1F5F9");
            this.textSecondary = Color.parseColor("#94A3B8");
            this.textMuted = Color.parseColor("#64748B");
            this.divider = Color.parseColor("#2A2A2A");
            this.accentGreen = Color.parseColor("#07C160");
            this.badgeRed = Color.parseColor("#FA5151");
            this.bubbleMine = Color.parseColor("#2B7A3B");
            this.bubbleOther = Color.parseColor("#242424");
            this.bubbleSystem = Color.parseColor("#2A2A2A");
            this.officialBadgeBg = Color.parseColor("#42280B");
            this.officialBadgeText = Color.parseColor("#FBBF24");
            this.assistantBadgeBg = Color.parseColor("#123721");
            this.assistantBadgeText = Color.parseColor("#4ADE80");
        } else {
            this.bgPrimary = Color.parseColor("#EDEDED");
            this.bgSecondary = Color.parseColor("#F5F5F5");
            this.bgCard = Color.parseColor("#FFFFFF");
            this.bgPinnedRow = Color.parseColor("#F3F3F3");
            this.bgInput = Color.parseColor("#FFFFFF");
            this.bgHeader = Color.parseColor("#EDEDED");
            this.bgSection = Color.parseColor("#F5F5F5");
            this.bgPillTrack = Color.parseColor("#EAEAEA");
            this.bgPillActive = Color.parseColor("#FFFFFF");
            this.bgBottomBar = Color.parseColor("#F7F7F7");
            this.textPrimary = Color.parseColor("#111827");
            this.textSecondary = Color.parseColor("#6B7280");
            this.textMuted = Color.parseColor("#9CA3AF");
            this.divider = Color.parseColor("#E5E7EB");
            this.accentGreen = Color.parseColor("#07C160");
            this.badgeRed = Color.parseColor("#FA5151");
            this.bubbleMine = Color.parseColor("#95EC69");
            this.bubbleOther = Color.parseColor("#FFFFFF");
            this.bubbleSystem = Color.parseColor("#E2E8F0");
            this.officialBadgeBg = Color.parseColor("#FEF3C7");
            this.officialBadgeText = Color.parseColor("#B45309");
            this.assistantBadgeBg = Color.parseColor("#DCFCE7");
            this.assistantBadgeText = Color.parseColor("#15803D");
        }
    }

    public static int dp(Context ctx, int dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    public static float dpf(Context ctx, float dp) {
        return dp * ctx.getResources().getDisplayMetrics().density;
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
