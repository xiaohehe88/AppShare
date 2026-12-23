package com.doubao.appshare;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements AppListAdapter.Listener {

    private static final int REQ_WRITE = 1001;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private ListView list;
    private AppListAdapter adapter;
    private TextView subtitle;
    private TextView multiBtn;
    private TextView segAll;
    private TextView segUser;
    private TextView segSystem;
    private TextView sortChip;
    private TextView selCount;
    private TextView shareSelBtn;
    private LinearLayout bottomBar;
    private LinearLayout emptyBox;
    private TextView emptyText;
    private View progress;

    private final List<AppEntry> cache = new ArrayList<>();
    /** 0 全部 / 1 安装应用（用户装的） / 2 系统应用 */
    private int scope = 0;
    private int sortMode = 0; // 0 名称 1 大小 2 最近更新
    private AppEntry pendingSave;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        bindViews();
        style();
        adapter = new AppListAdapter(this, this);
        list.setAdapter(adapter);
        adapter.setMultiSelect(false);
        loadApps(true);
    }

    private void bindViews() {
        list = findViewById(R.id.list);
        subtitle = findViewById(R.id.subtitle);
        multiBtn = findViewById(R.id.multiBtn);
        segAll = findViewById(R.id.segAll);
        segUser = findViewById(R.id.segUser);
        segSystem = findViewById(R.id.segSystem);
        sortChip = findViewById(R.id.sortChip);
        selCount = findViewById(R.id.selCount);
        shareSelBtn = findViewById(R.id.shareSelBtn);
        bottomBar = findViewById(R.id.bottomBar);
        emptyBox = findViewById(R.id.emptyBox);
        emptyText = findViewById(R.id.emptyText);
        progress = findViewById(R.id.progress);
    }

    private void style() {
        findViewById(R.id.searchBox).setBackground(Ui.searchField(this, findViewById(R.id.searchBox)));
        multiBtn.setBackground(Ui.pill(this, multiBtn, false));
        styleSegments();
        sortChip.setBackground(Ui.pill(this, sortChip, false));
        bottomBar.setBackground(Ui.panel(this, bottomBar));
        shareSelBtn.setBackground(Ui.primaryButton(this));
        shareSelBtn.setTextColor(Ui.color(this, R.color.on_accent));

        multiBtn.setOnClickListener(v -> toggleMultiSelect());
        segAll.setOnClickListener(v -> setScope(0));
        segUser.setOnClickListener(v -> setScope(1));
        segSystem.setOnClickListener(v -> setScope(2));
        sortChip.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % 3;
            sortChip.setText(sortMode == 0 ? "按名称" : sortMode == 1 ? "按大小" : "按最近");
            applySortAndShow();
        });
        findViewById(R.id.refreshBtn).setOnClickListener(v -> loadApps(true));
        shareSelBtn.setOnClickListener(v -> {
            List<AppEntry> picked = adapter.selectedEntries();
            if (picked.isEmpty()) {
                toast("先选择要分享的应用");
                return;
            }
            share(picked);
        });

        EditText search = findViewById(R.id.search);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                adapter.setQuery(s.toString());
                updateState();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void setScope(int s) {
        if (scope == s) return;
        scope = s;
        styleSegments();
        adapter.setScope(s);
        updateState();
    }

    private void styleSegments() {
        TextView[] segs = {segAll, segUser, segSystem};
        for (int i = 0; i < segs.length; i++) {
            boolean active = i == scope;
            segs[i].setBackground(Ui.pill(this, segs[i], active));
            segs[i].setTextColor(active
                    ? Ui.color(this, R.color.accent)
                    : Ui.color(this, R.color.text_primary));
        }
    }

    // ---------------- 数据 ----------------

    private void loadApps(boolean showProgress) {
        if (showProgress) {
            progress.setVisibility(View.VISIBLE);
            emptyBox.setVisibility(View.GONE);
        }
        io.execute(() -> {
            final List<AppEntry> data;
            try {
                data = AppRepository.load(getApplicationContext(), true);
            } catch (Throwable t) {
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    toast("读取应用列表失败：" + t);
                });
                return;
            }
            ui.post(() -> {
                cache.clear();
                cache.addAll(data);
                applySortAndShow();
                progress.setVisibility(View.GONE);
            });
        });
    }

    private void applySortAndShow() {
        List<AppEntry> data = new ArrayList<>(cache);
        if (sortMode == 0) {
            Collator c = Collator.getInstance(Locale.CHINA);
            Collections.sort(data, (a, b) -> c.compare(a.label, b.label));
        } else if (sortMode == 1) {
            Collections.sort(data, (a, b) -> Long.compare(b.size, a.size));
        } else {
            Collections.sort(data, (a, b) -> Long.compare(b.updated, a.updated));
        }
        adapter.submit(data);
        updateState();
    }

    private void updateState() {
        int shown = adapter.getCount();
        int total = adapter.totalCount();
        if (adapter.isMultiSelect()) {
            subtitle.setText("已选 " + adapter.selectedCount() + " 个 · 共 " + total + " 个应用");
            selCount.setText("已选 " + adapter.selectedCount() + " 个");
        } else {
            String label = scope == 1 ? "安装应用" : scope == 2 ? "系统应用" : "应用";
            subtitle.setText(adapter.totalCount() == 0
                    ? "正在读取已安装应用…"
                    : "共 " + shown + " 个" + label + "（总计 " + total + " 个）");
        }
        boolean empty = shown == 0 && progress.getVisibility() != View.VISIBLE;
        if (empty) {
            emptyText.setText(total == 0 ? "没有读取到应用"
                    : scope == 2 ? "没有找到系统应用" : "没有匹配的应用");
        }
        emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(adapter.isMultiSelect() ? View.VISIBLE : View.GONE);
        multiBtn.setText(adapter.isMultiSelect() ? "取消" : "多选");
        multiBtn.setBackground(Ui.pill(this, multiBtn, adapter.isMultiSelect()));
        multiBtn.setTextColor(adapter.isMultiSelect()
                ? Ui.color(this, R.color.accent) : Ui.color(this, R.color.text_primary));
    }

    private void toggleMultiSelect() {
        adapter.setMultiSelect(!adapter.isMultiSelect());
        updateState();
    }

    // ---------------- 适配器回调 ----------------

    @Override
    public void onRowClick(AppEntry entry) {
        if (adapter.isMultiSelect()) {
            adapter.toggle(entry);
            updateState();
        } else {
            showDetail(entry);
        }
    }

    @Override
    public void onShareClick(AppEntry entry) {
        List<AppEntry> one = new ArrayList<>();
        one.add(entry);
        share(one);
    }

    @Override
    public void onSelectionChanged() {
        updateState();
    }

    // ---------------- 详情 ----------------

    private void showDetail(AppEntry e) {
        StringBuilder sb = new StringBuilder();
        sb.append("包名  ").append(e.pkg).append('\n');
        sb.append("版本  ").append(e.versionName.isEmpty() ? "—" : e.versionName)
                .append("（").append(e.versionCode).append("）\n");
        sb.append("大小  ").append(ApkSharer.humanSize(e.size)).append('\n');
        sb.append("更新  ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                .format(new Date(e.updated))).append('\n');
        sb.append("targetSdk  ").append(e.targetSdk > 0 ? e.targetSdk : "—").append('\n');
        sb.append("安装包  ").append(e.isSplit()
                ? e.apkFiles.size() + " 个（拆分安装，分享时打包为 .apks）"
                : "单个 APK").append('\n');
        sb.append('\n').append(e.apkFiles.get(0).getAbsolutePath());

        final String[] actions = {"分享安装包", "保存到下载目录", "打开应用", "应用信息", "复制包名"};

        new AlertDialog.Builder(this)
                .setTitle(e.label)
                .setMessage(sb.toString())
                .setItems(actions, (d, which) -> {
                    switch (which) {
                        case 0: {
                            List<AppEntry> one = new ArrayList<>();
                            one.add(e);
                            share(one);
                            break;
                        }
                        case 1:
                            saveToDownloads(e);
                            break;
                        case 2:
                            openApp(e);
                            break;
                        case 3:
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + e.pkg)));
                            break;
                        default:
                            copyText(e.pkg);
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void openApp(AppEntry e) {
        Intent i = getPackageManager().getLaunchIntentForPackage(e.pkg);
        if (i == null) {
            toast("该应用没有可启动的界面");
            return;
        }
        try {
            startActivity(i);
        } catch (Throwable t) {
            toast("无法启动：" + t.getMessage());
        }
    }

    private void copyText(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("package", text));
            toast("已复制包名");
        }
    }

    // ---------------- 分享 ----------------

    private void share(final List<AppEntry> apps) {
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setMessage(apps.size() == 1
                        ? "正在准备 " + apps.get(0).label + " 的安装包…"
                        : "正在准备 " + apps.size() + " 个安装包…")
                .setCancelable(false)
                .create();
        dlg.show();

        io.execute(() -> {
            try {
                ApkSharer.clearCache(getApplicationContext());
                final ArrayList<Uri> uris = new ArrayList<>();
                boolean anyZip = false;
                for (AppEntry e : apps) {
                    File f = ApkSharer.prepare(getApplicationContext(), e);
                    if (!f.getName().endsWith(".apk")) anyZip = true;
                    uris.add(FileProvider.getUriForFile(this, getPackageName() + ".files", f));
                }
                final boolean zip = anyZip;
                ui.post(() -> {
                    dlg.dismiss();
                    launchChooser(apps, uris, zip);
                });
            } catch (final IOException | RuntimeException ex) {
                ui.post(() -> {
                    dlg.dismiss();
                    toast("准备安装包失败：" + ex.getMessage());
                });
            }
        });
    }

    private void launchChooser(List<AppEntry> apps, ArrayList<Uri> uris, boolean anyZip) {
        StringBuilder text = new StringBuilder();
        for (AppEntry e : apps) {
            if (text.length() > 0) text.append('\n');
            text.append(e.label);
            if (!e.versionName.isEmpty()) text.append(' ').append(e.versionName);
            text.append("（").append(e.pkg).append("）");
        }

        Intent send;
        if (uris.size() == 1) {
            send = new Intent(Intent.ACTION_SEND);
            send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            send.setType(anyZip ? ApkSharer.MIME_ZIP : ApkSharer.MIME_APK);
        } else {
            send = new Intent(Intent.ACTION_SEND_MULTIPLE);
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            send.setType(anyZip ? "*/*" : ApkSharer.MIME_APK);
        }
        send.putExtra(Intent.EXTRA_SUBJECT, apps.size() == 1 ? apps.get(0).label : "应用安装包");
        send.putExtra(Intent.EXTRA_TEXT, text.toString());
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        // 部分接收方只从 ClipData 取 uri 授权，两个都塞上更稳
        ClipData clip = null;
        for (Uri u : uris) {
            if (clip == null) {
                clip = ClipData.newRawUri("apk", u);
            } else {
                clip.addItem(new ClipData.Item(u));
            }
        }
        if (clip != null) send.setClipData(clip);

        Intent chooser = Intent.createChooser(send, uris.size() == 1 ? "分享安装包" : "分享 " + uris.size() + " 个安装包");
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        List<ResolveInfo> targets = getPackageManager()
                .queryIntentActivities(chooser, PackageManager.MATCH_DEFAULT_ONLY);
        if (targets.isEmpty()) {
            toast("没有可用的分享目标");
            return;
        }
        try {
            startActivity(chooser);
        } catch (Throwable t) {
            toast("无法打开分享面板：" + t.getMessage());
        }
    }

    // ---------------- 保存到下载 ----------------

    private void saveToDownloads(final AppEntry e) {
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingSave = e;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_WRITE);
            return;
        }
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setMessage("正在保存 " + e.label + " 的安装包…")
                .setCancelable(false)
                .create();
        dlg.show();
        io.execute(() -> {
            try {
                File f = ApkSharer.prepare(getApplicationContext(), e);
                String name = f.getName();
                ApkSharer.saveToDownloads(getApplicationContext(), f, name);
                ui.post(() -> {
                    dlg.dismiss();
                    new AlertDialog.Builder(this)
                            .setTitle("已保存")
                            .setMessage("安装包已保存到「下载 / " + FileSaver.SUBDIR + " / " + name + "」")
                            .setPositiveButton("知道了", null)
                            .show();
                });
            } catch (final Exception ex) {
                ui.post(() -> {
                    dlg.dismiss();
                    toast("保存失败：" + ex.getMessage());
                });
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_WRITE) {
            AppEntry e = pendingSave;
            pendingSave = null;
            if (e == null) return;
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                saveToDownloads(e);
            } else {
                toast("没有存储权限，无法保存到下载目录");
            }
        }
    }

    // ---------------- 其它 ----------------

    @Override
    public void onBackPressed() {
        if (adapter != null && adapter.isMultiSelect()) {
            adapter.setMultiSelect(false);
            updateState();
            return;
        }
        super.onBackPressed();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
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

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
