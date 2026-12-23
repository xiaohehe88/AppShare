package com.doubao.appshare;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * 分享面板里的「存文件」入口：接住别的 App 分享过来的内容，直接落盘，不显示界面。
 * 应用分享 与 存文件 合并后共用这一个包。
 */
public class ReceiveActivity extends Activity {

    private static final int REQ_PERM = 71;
    private static final String CHANNEL_ID = "saved";
    private static final int NOTIFY_ID = 1001;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private final List<Uri> uris = new ArrayList<>();
    private String text;
    private String subject;
    private String intentMime;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        collect(getIntent());

        if (uris.isEmpty() && (text == null || text.trim().isEmpty())) {
            toast("没有可保存的内容");
            finish();
            return;
        }
        if (needPermission()) {
            requestPermissions(permissions().toArray(new String[0]), REQ_PERM);
            return;
        }
        start();
    }

    @SuppressWarnings("deprecation")
    private void collect(Intent it) {
        if (it == null) return;
        intentMime = it.getType();
        subject = it.getStringExtra(Intent.EXTRA_SUBJECT);
        text = it.getStringExtra(Intent.EXTRA_TEXT);

        Object extra = it.getParcelableExtra(Intent.EXTRA_STREAM);
        if (extra instanceof Uri) {
            uris.add((Uri) extra);
        } else if (extra instanceof List) {
            for (Object o : (List<?>) extra) {
                if (o instanceof Uri) uris.add((Uri) o);
            }
        }
        // 有些 App 只往 ClipData 里放
        if (uris.isEmpty() && it.getClipData() != null) {
            for (int i = 0; i < it.getClipData().getItemCount(); i++) {
                Uri u = it.getClipData().getItemAt(i).getUri();
                if (u != null) uris.add(u);
            }
        }
    }

    /** Android 9 及以下写公共目录要存储权限；13 及以上发通知要通知权限。 */
    private boolean needPermission() {
        return needStorage() || needNotify();
    }

    private List<String> permissions() {
        List<String> p = new ArrayList<>(2);
        if (needStorage()) p.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (needNotify()) p.add(Manifest.permission.POST_NOTIFICATIONS);
        return p;
    }

    private boolean needStorage() {
        return Build.VERSION.SDK_INT <= 28
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED;
    }

    private boolean needNotify() {
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERM) return;
        // 存储权限被拒就存不了；通知权限被拒不影响保存，只是不弹提示
        if (Build.VERSION.SDK_INT <= 28
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            toast("没有存储权限，存不了文件");
            finish();
            return;
        }
        start();
    }

    private void start() {
        final List<Uri> list = new ArrayList<>(uris);
        final String txt = text;
        final String subj = subject;
        final String mime = intentMime;
        new Thread(() -> {
            List<FileSaver.Saved> saved = new ArrayList<>();
            String firstError = null;
            for (Uri u : list) {
                try {
                    saved.add(FileSaver.saveUri(getApplicationContext(), u, mime));
                } catch (Throwable t) {
                    if (firstError == null) firstError = msg(t);
                }
            }
            if (saved.isEmpty() && txt != null && !txt.trim().isEmpty()) {
                try {
                    saved.add(FileSaver.saveText(getApplicationContext(), subj, txt));
                } catch (Throwable t) {
                    if (firstError == null) firstError = msg(t);
                }
            }

            final List<FileSaver.Saved> done = saved;
            final String err = firstError;
            ui.post(() -> {
                if (done.isEmpty()) {
                    toast("保存失败：" + (err == null ? "未知原因" : err));
                } else {
                    toast(done.size() == 1
                            ? "已存入 下载/" + FileSaver.SUBDIR + "：" + done.get(0).name
                            : "已存入 下载/" + FileSaver.SUBDIR + "：" + done.size() + " 个文件");
                    notifySaved(done);
                }
                finish();
            });
        }, "share-save").start();
    }

    /** 存完发一条通知，点一下直接打开存下来的文件。 */
    private void notifySaved(List<FileSaver.Saved> files) {
        if (files.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null || !nm.areNotificationsEnabled()) return;

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "保存完成", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("分享内容存进「下载/存文件」后的提示");
            nm.createNotificationChannel(ch);
        }

        FileSaver.Saved first = files.get(0);
        // 点通知进「文件位置」页：列出目录并把刚存的那条高亮，由用户自己点开
        Intent click = new Intent(this, FolderActivity.class);
        click.putExtra(FolderActivity.EXTRA_HIGHLIGHT, first.name);
        click.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, 200, click,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        StringBuilder names = new StringBuilder();
        for (int i = 0; i < files.size(); i++) {
            if (i > 0) names.append('\n');
            names.append(files.get(i).name);
        }

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat_save)
                .setContentTitle(files.size() == 1 ? "已存入 下载/" + FileSaver.SUBDIR
                        : "已存入 " + files.size() + " 个文件到 下载/" + FileSaver.SUBDIR)
                .setContentText(files.size() == 1 ? first.name + " · 点按查看所在文件夹"
                        : first.name + " 等 " + files.size() + " 个 · 点按查看所在文件夹")
                .setStyle(new Notification.BigTextStyle().bigText(names.toString()))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setShowWhen(true);
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_DEFAULT);
        try {
            nm.notify(NOTIFY_ID, b.build());
        } catch (Throwable ignored) {
        }
    }

    private static String msg(Throwable t) {
        String s = t.getMessage();
        if (s == null || s.isEmpty()) s = t.getClass().getSimpleName();
        return s;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        collect(intent);
        if (!needPermission()) start();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Life.enter(this);
    }

    @Override
    protected void onStop() {
        super.onStop();
        Life.leave(this);
    }
}
