package cn.aibbm.webchat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.webkit.CookieManager;

public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        try {
            String cookies = CookieManager.getInstance().getCookie(AppState.BASE_URL);
            if (cookies != null && (cookies.contains("webchat_admin_session=") || cookies.contains("webchat_user_session="))) {
                ChatPushService.startOrReconnect(context, false);
            }
        } catch (Exception ignored) {}
    }
}
