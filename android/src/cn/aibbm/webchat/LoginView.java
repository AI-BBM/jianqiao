package cn.aibbm.webchat;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

public final class LoginView extends ScrollView {
    public interface Callback {
        void onSubmitUser(String phone, String nickname);
        void onSubmitAdmin(String staffName, String password);
    }

    private final UiTheme theme;
    private final Callback callback;

    private boolean adminMode = false;
    private final Button tabUserBtn;
    private final Button tabAdminBtn;
    private final EditText primaryInput;
    private final EditText secondaryInput;
    private final TextView primaryLabel;
    private final TextView secondaryLabel;
    private final TextView errorView;
    private final Button submitBtn;
    private final ProgressBar loadingBar;

    public LoginView(Context ctx, UiTheme theme, Callback callback) {
        super(ctx);
        this.theme = theme;
        this.callback = callback;

        setFillViewport(true);
        setBackgroundColor(theme.bgPrimary);

        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.CENTER);
        int outerPad = UiTheme.dp(ctx, 24);
        outer.setPadding(outerPad, outerPad, outerPad, outerPad);
        addView(outer, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        int cardPad = UiTheme.dp(ctx, 22);
        card.setPadding(cardPad, cardPad, cardPad, cardPad);
        card.setBackground(UiTheme.roundedBordered(theme.bgCard, theme.divider, UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 16)));
        outer.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(ctx);
        title.setText("舰桥 Jianqiao");
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(theme.textPrimary);
        title.setGravity(Gravity.CENTER);
        card.addView(title);

        TextView subtitle = new TextView(ctx);
        subtitle.setText("实时沟通协作客户端");
        subtitle.setTextSize(13);
        subtitle.setTextColor(theme.textSecondary);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 18));
        card.addView(subtitle);

        // Mode switcher
        LinearLayout tabs = new LinearLayout(ctx);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(UiTheme.rounded(theme.bgInput, UiTheme.dp(ctx, 10)));
        int tabPad = UiTheme.dp(ctx, 4);
        tabs.setPadding(tabPad, tabPad, tabPad, tabPad);
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabsLp.bottomMargin = UiTheme.dp(ctx, 18);
        card.addView(tabs, tabsLp);

        tabUserBtn = new Button(ctx);
        tabUserBtn.setText("客户登录");
        tabUserBtn.setTextSize(14);
        tabUserBtn.setAllCaps(false);
        tabUserBtn.setOnClickListener(v -> setMode(false));

        tabAdminBtn = new Button(ctx);
        tabAdminBtn.setText("客服/管理员");
        tabAdminBtn.setTextSize(14);
        tabAdminBtn.setAllCaps(false);
        tabAdminBtn.setOnClickListener(v -> setMode(true));

        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(0, UiTheme.dp(ctx, 40), 1f);
        tabs.addView(tabUserBtn, tabLp);
        tabs.addView(tabAdminBtn, tabLp);

        primaryLabel = new TextView(ctx);
        primaryLabel.setTextSize(13);
        primaryLabel.setTextColor(theme.textSecondary);
        primaryLabel.setPadding(0, 0, 0, UiTheme.dp(ctx, 6));
        card.addView(primaryLabel);

        primaryInput = createInput(ctx);
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.bottomMargin = UiTheme.dp(ctx, 14);
        card.addView(primaryInput, inLp);

        secondaryLabel = new TextView(ctx);
        secondaryLabel.setTextSize(13);
        secondaryLabel.setTextColor(theme.textSecondary);
        secondaryLabel.setPadding(0, 0, 0, UiTheme.dp(ctx, 6));
        card.addView(secondaryLabel);

        secondaryInput = createInput(ctx);
        card.addView(secondaryInput, inLp);

        errorView = new TextView(ctx);
        errorView.setTextSize(13);
        errorView.setTextColor(theme.badgeRed);
        errorView.setVisibility(View.GONE);
        errorView.setPadding(0, 0, 0, UiTheme.dp(ctx, 10));
        card.addView(errorView);

        submitBtn = new Button(ctx);
        submitBtn.setText("登录");
        submitBtn.setTextColor(Color.WHITE);
        submitBtn.setTextSize(15);
        submitBtn.setTypeface(Typeface.DEFAULT_BOLD);
        submitBtn.setAllCaps(false);
        submitBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 10)));
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 46));
        btnLp.topMargin = UiTheme.dp(ctx, 4);
        card.addView(submitBtn, btnLp);

        loadingBar = new ProgressBar(ctx);
        loadingBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(UiTheme.dp(ctx, 28), UiTheme.dp(ctx, 28));
        pbLp.gravity = Gravity.CENTER_HORIZONTAL;
        pbLp.topMargin = UiTheme.dp(ctx, 12);
        card.addView(loadingBar, pbLp);

        submitBtn.setOnClickListener(v -> submit());
        setMode(false);
    }

    private EditText createInput(Context ctx) {
        EditText et = new EditText(ctx);
        et.setTextSize(15);
        et.setTextColor(theme.textPrimary);
        et.setHintTextColor(theme.textMuted);
        et.setSingleLine(true);
        int h = UiTheme.dp(ctx, 12);
        int v = UiTheme.dp(ctx, 11);
        et.setPadding(h, v, h, v);
        et.setBackground(UiTheme.roundedBordered(theme.bgInput, theme.divider, UiTheme.dp(ctx, 1), UiTheme.dp(ctx, 8)));
        return et;
    }

    private void setMode(boolean admin) {
        this.adminMode = admin;
        errorView.setVisibility(View.GONE);
        if (admin) {
            tabAdminBtn.setBackground(UiTheme.rounded(theme.bgCard, UiTheme.dp(getContext(), 8)));
            tabAdminBtn.setTextColor(theme.textPrimary);
            tabUserBtn.setBackgroundColor(Color.TRANSPARENT);
            tabUserBtn.setTextColor(theme.textSecondary);

            primaryLabel.setText("客服姓名");
            primaryInput.setHint("请输入客服名称（如 小旭）");
            primaryInput.setInputType(InputType.TYPE_CLASS_TEXT);
            primaryInput.setText("");

            secondaryLabel.setText("管理员密码");
            secondaryInput.setHint("请输入管理员密码");
            secondaryInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            secondaryInput.setText("");
            submitBtn.setText("管理员登录");
        } else {
            tabUserBtn.setBackground(UiTheme.rounded(theme.bgCard, UiTheme.dp(getContext(), 8)));
            tabUserBtn.setTextColor(theme.textPrimary);
            tabAdminBtn.setBackgroundColor(Color.TRANSPARENT);
            tabAdminBtn.setTextColor(theme.textSecondary);

            primaryLabel.setText("手机号");
            primaryInput.setHint("请输入手机号");
            primaryInput.setInputType(InputType.TYPE_CLASS_PHONE);
            primaryInput.setText("");

            secondaryLabel.setText("昵称（选填）");
            secondaryInput.setHint("请输入您的称呼");
            secondaryInput.setInputType(InputType.TYPE_CLASS_TEXT);
            secondaryInput.setText("");
            submitBtn.setText("进入会话");
        }
    }

    private void submit() {
        errorView.setVisibility(View.GONE);
        String p = primaryInput.getText().toString().trim();
        String s = secondaryInput.getText().toString().trim();
        if (adminMode) {
            if (p.isEmpty() || s.isEmpty()) {
                showError("请输入客服姓名和密码");
                return;
            }
            callback.onSubmitAdmin(p, s);
        } else {
            if (p.isEmpty()) {
                showError("请输入手机号");
                return;
            }
            callback.onSubmitUser(p, s);
        }
    }

    public void setLoading(boolean loading) {
        submitBtn.setEnabled(!loading);
        submitBtn.setAlpha(loading ? 0.6f : 1.0f);
        loadingBar.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    public void showError(String msg) {
        errorView.setText(msg != null ? msg : "登录失败");
        errorView.setVisibility(View.VISIBLE);
    }
}
