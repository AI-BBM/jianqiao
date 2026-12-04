package cn.aibbm.webchat;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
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
        void onRequestSmsCode(String phone);
        void onSubmitUserSms(String phone, String code, String nickname);
        void onSubmitAdmin(String staffName, String password);
    }

    private static final class CooldownTicker implements Runnable {
        private final LoginView view;

        CooldownTicker(LoginView view) {
            this.view = view;
        }

        @Override
        public void run() {
            view.onCooldownTick();
        }
    }

    private final UiTheme theme;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable cooldownTicker = new CooldownTicker(this);

    private boolean adminMode = false;
    private boolean smsSending = false;
    private int cooldownRemainingSec = 0;

    private final Button tabUserBtn;
    private final Button tabAdminBtn;

    // User SMS login fields
    private final LinearLayout userPanel;
    private final EditText phoneInput;
    private final EditText smsCodeInput;
    private final Button sendCodeBtn;
    private final EditText nicknameInput;

    // Admin password login fields
    private final LinearLayout adminPanel;
    private final EditText staffNameInput;
    private final EditText adminPasswordInput;

    private final TextView infoView;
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

        // ===== User SMS Login Panel =====
        userPanel = new LinearLayout(ctx);
        userPanel.setOrientation(LinearLayout.VERTICAL);
        card.addView(userPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        userPanel.addView(createLabel(ctx, "手机号"));
        phoneInput = createInput(ctx);
        phoneInput.setHint("请输入 11 位中国大陆手机号");
        phoneInput.setInputType(InputType.TYPE_CLASS_PHONE);
        phoneInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(11)});
        userPanel.addView(phoneInput, inputMarginLp(ctx));

        userPanel.addView(createLabel(ctx, "短信验证码"));
        LinearLayout smsRow = new LinearLayout(ctx);
        smsRow.setOrientation(LinearLayout.HORIZONTAL);
        smsRow.setGravity(Gravity.CENTER_VERTICAL);
        userPanel.addView(smsRow, inputMarginLp(ctx));

        smsCodeInput = createInput(ctx);
        smsCodeInput.setHint("6 位验证码");
        smsCodeInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        smsCodeInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        LinearLayout.LayoutParams codeLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        codeLp.rightMargin = UiTheme.dp(ctx, 8);
        smsRow.addView(smsCodeInput, codeLp);

        sendCodeBtn = new Button(ctx);
        sendCodeBtn.setText("获取验证码");
        sendCodeBtn.setTextSize(13);
        sendCodeBtn.setAllCaps(false);
        sendCodeBtn.setTextColor(Color.WHITE);
        sendCodeBtn.setBackground(UiTheme.rounded(theme.accentGreen, UiTheme.dp(ctx, 8)));
        sendCodeBtn.setPadding(UiTheme.dp(ctx, 12), 0, UiTheme.dp(ctx, 12), 0);
        sendCodeBtn.setMinWidth(UiTheme.dp(ctx, 108));
        sendCodeBtn.setMinimumWidth(UiTheme.dp(ctx, 108));
        sendCodeBtn.setOnClickListener(v -> requestSmsCode());
        smsRow.addView(sendCodeBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(ctx, 44)));

        userPanel.addView(createLabel(ctx, "昵称（选填）"));
        nicknameInput = createInput(ctx);
        nicknameInput.setHint("请输入您的称呼");
        nicknameInput.setInputType(InputType.TYPE_CLASS_TEXT);
        userPanel.addView(nicknameInput, inputMarginLp(ctx));

        // ===== Admin Password Login Panel =====
        adminPanel = new LinearLayout(ctx);
        adminPanel.setOrientation(LinearLayout.VERTICAL);
        card.addView(adminPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        adminPanel.addView(createLabel(ctx, "客服姓名"));
        staffNameInput = createInput(ctx);
        staffNameInput.setHint("请输入客服名称（如 小旭）");
        staffNameInput.setInputType(InputType.TYPE_CLASS_TEXT);
        adminPanel.addView(staffNameInput, inputMarginLp(ctx));

        adminPanel.addView(createLabel(ctx, "管理员密码"));
        adminPasswordInput = createInput(ctx);
        adminPasswordInput.setHint("请输入管理员密码");
        adminPasswordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        adminPanel.addView(adminPasswordInput, inputMarginLp(ctx));

        // Info & Error banners
        infoView = new TextView(ctx);
        infoView.setTextSize(12);
        infoView.setTextColor(theme.accentGreen);
        infoView.setVisibility(View.GONE);
        infoView.setPadding(0, 0, 0, UiTheme.dp(ctx, 8));
        card.addView(infoView);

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

    private TextView createLabel(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(theme.textSecondary);
        tv.setPadding(0, 0, 0, UiTheme.dp(ctx, 6));
        return tv;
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

    private LinearLayout.LayoutParams inputMarginLp(Context ctx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiTheme.dp(ctx, 14);
        return lp;
    }

    private void setMode(boolean admin) {
        this.adminMode = admin;
        errorView.setVisibility(View.GONE);
        infoView.setVisibility(View.GONE);
        if (admin) {
            tabAdminBtn.setBackground(UiTheme.rounded(theme.bgCard, UiTheme.dp(getContext(), 8)));
            tabAdminBtn.setTextColor(theme.textPrimary);
            tabUserBtn.setBackgroundColor(Color.TRANSPARENT);
            tabUserBtn.setTextColor(theme.textSecondary);
            userPanel.setVisibility(View.GONE);
            adminPanel.setVisibility(View.VISIBLE);
            submitBtn.setText("管理员登录");
        } else {
            tabUserBtn.setBackground(UiTheme.rounded(theme.bgCard, UiTheme.dp(getContext(), 8)));
            tabUserBtn.setTextColor(theme.textPrimary);
            tabAdminBtn.setBackgroundColor(Color.TRANSPARENT);
            tabAdminBtn.setTextColor(theme.textSecondary);
            adminPanel.setVisibility(View.GONE);
            userPanel.setVisibility(View.VISIBLE);
            submitBtn.setText("登录");
        }
    }

    private void requestSmsCode() {
        if (smsSending || cooldownRemainingSec > 0) return;
        errorView.setVisibility(View.GONE);
        infoView.setVisibility(View.GONE);
        String phone = phoneInput.getText().toString().trim();
        if (!Models.isValidChinaMobile(phone)) {
            showError("请输入有效的 11 位中国大陆手机号");
            return;
        }
        callback.onRequestSmsCode(phone);
    }

    private void submit() {
        errorView.setVisibility(View.GONE);
        if (adminMode) {
            String staff = staffNameInput.getText().toString().trim();
            String pwd = adminPasswordInput.getText().toString().trim();
            if (staff.isEmpty() || pwd.isEmpty()) {
                showError("请输入客服姓名和密码");
                return;
            }
            callback.onSubmitAdmin(staff, pwd);
        } else {
            String phone = phoneInput.getText().toString().trim();
            String code = smsCodeInput.getText().toString().trim();
            String nick = nicknameInput.getText().toString().trim();
            if (!Models.isValidChinaMobile(phone)) {
                showError("请输入有效的 11 位中国大陆手机号");
                return;
            }
            if (code.isEmpty()) {
                showError("请输入短信验证码");
                return;
            }
            callback.onSubmitUserSms(phone, code, nick);
        }
    }

    public void setSmsSending(boolean sending) {
        this.smsSending = sending;
        refreshSendCodeButton();
    }

    public void startSmsCooldown(int seconds) {
        if (seconds <= 0) return;
        handler.removeCallbacks(cooldownTicker);
        cooldownRemainingSec = seconds;
        refreshSendCodeButton();
        handler.postDelayed(cooldownTicker, 1000L);
    }

    private void onCooldownTick() {
        if (cooldownRemainingSec > 1) {
            cooldownRemainingSec -= 1;
            refreshSendCodeButton();
            handler.postDelayed(cooldownTicker, 1000L);
        } else {
            cooldownRemainingSec = 0;
            refreshSendCodeButton();
        }
    }

    private void refreshSendCodeButton() {
        if (smsSending) {
            sendCodeBtn.setEnabled(false);
            sendCodeBtn.setAlpha(0.6f);
            sendCodeBtn.setText("发送中...");
        } else if (cooldownRemainingSec > 0) {
            sendCodeBtn.setEnabled(false);
            sendCodeBtn.setAlpha(0.55f);
            sendCodeBtn.setText(cooldownRemainingSec + "s 后重试");
        } else {
            sendCodeBtn.setEnabled(true);
            sendCodeBtn.setAlpha(1.0f);
            sendCodeBtn.setText("获取验证码");
        }
    }

    public void setLoading(boolean loading) {
        submitBtn.setEnabled(!loading);
        submitBtn.setAlpha(loading ? 0.6f : 1.0f);
        loadingBar.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    public void showInfo(String msg) {
        if (msg == null || msg.trim().isEmpty()) {
            infoView.setVisibility(View.GONE);
            return;
        }
        infoView.setText(msg);
        infoView.setVisibility(View.VISIBLE);
    }

    public void showError(String msg) {
        errorView.setText(msg != null ? msg : "登录失败");
        errorView.setVisibility(View.VISIBLE);
    }

    public void destroy() {
        handler.removeCallbacks(cooldownTicker);
    }
}
