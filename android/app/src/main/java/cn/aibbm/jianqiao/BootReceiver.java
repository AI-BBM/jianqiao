package cn.aibbm.jianqiao;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        try {
            if (ApiClient.hasAnySession(context)) {
                PushKeepAliveJobService.schedule(context);
                ChatPushService.startOrReconnect(context, false);
            }
        } catch (Throwable ignored) {}
    }
}
