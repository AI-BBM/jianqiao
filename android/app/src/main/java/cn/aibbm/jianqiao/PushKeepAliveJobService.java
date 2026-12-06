package cn.aibbm.jianqiao;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

public final class PushKeepAliveJobService extends JobService {

    public static void schedule(Context ctx) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        try {
            JobScheduler scheduler = (JobScheduler) appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return;
            JobInfo existing = scheduler.getPendingJob(KeepAliveHelper.KEEP_ALIVE_JOB_ID);
            if (existing != null) {
                return;
            }
            ComponentName component = new ComponentName(appCtx, PushKeepAliveJobService.class);
            JobInfo job = new JobInfo.Builder(KeepAliveHelper.KEEP_ALIVE_JOB_ID, component)
                    .setPeriodic(KeepAliveHelper.KEEP_ALIVE_INTERVAL_MS)
                    .setPersisted(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build();
            scheduler.schedule(job);
        } catch (Throwable ignored) {}
    }

    public static void cancel(Context ctx) {
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext();
        try {
            JobScheduler scheduler = (JobScheduler) appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) {
                scheduler.cancel(KeepAliveHelper.KEEP_ALIVE_JOB_ID);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        try {
            if (ApiClient.hasAnySession(this)) {
                ChatPushService.startOrReconnect(this, false);
            } else {
                cancel(this);
            }
        } catch (Throwable ignored) {
            // Gracefully absorb Android 12+ ForegroundServiceStartNotAllowedException
            // or any background launch restriction without crashing the process.
        }
        jobFinished(params, false);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
