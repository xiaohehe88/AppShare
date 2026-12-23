package com.doubao.appshare;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 空闲到点：确认没有界面在前台，就把本进程结束掉。进程若已被回收，这里不会被执行。
 */
public class KillReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Life.isForeground()) {
            Life.cancel(context);
            return;
        }
        Life.killSelf();
    }
}
