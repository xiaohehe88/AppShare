package com.doubao.appshare;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

/**
 * 自己管自己的后台：所有界面退到后台后，延时一分钟半左右给系统挂一个闹钟，
 * 闹钟到点由 KillReceiver 把本进程结束掉；期间只要有任何界面回到前台，闹钟立刻撤销。
 *
 * 说明：闹钟由系统持有，不依赖进程存活，所以进程被系统提前回收也不影响逻辑——
 * 进程都已经没了，也就没有「再杀一次」的必要，KillReceiver 里会再确认一次。
 */
final class Life {

    /** 退到后台后多久自动结束进程。 */
    static final long DELAY_MS = 90_000L;

    private static final int REQ = 1001;
    private static final String ACTION = "com.doubao.appshare.KILL_IDLE";

    private static int foreground;

    private Life() {
    }

    static synchronized void enter(Context c) {
        foreground++;
        cancel(c);
    }

    static synchronized void leave(Context c) {
        if (foreground > 0) foreground--;
        if (foreground == 0) schedule(c);
    }

    static synchronized boolean isForeground() {
        return foreground > 0;
    }

    static synchronized void cancel(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pending(c));
        } catch (Throwable ignored) {
        }
    }

    private static synchronized void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            long at = SystemClock.elapsedRealtime() + DELAY_MS;
            PendingIntent pi = pending(c);
            // 用非精确闹钟：不需要 SCHEDULE_EXACT_ALARM 权限，系统省电模式下可能晚几分钟，但一定会执行
            am.set(AlarmManager.ELAPSED_REALTIME, at, pi);
        } catch (Throwable ignored) {
        }
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, KillReceiver.class).setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, REQ, i, flags);
    }

    static void killSelf() {
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
