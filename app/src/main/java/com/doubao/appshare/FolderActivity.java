package com.doubao.appshare;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 保存完成后从通知点进来的「文件位置」页面：直接列出 下载/存文件 里的文件，
 * 刚保存的那一条高亮，点某一条才真正打开它——不替用户做决定。
 */
public class FolderActivity extends Activity {

    public static final String EXTRA_HIGHLIGHT = "highlight";

    private final List<Item> items = new ArrayList<>();
    private ListView list;
    private TextView subtitle;
    private String highlight;

    private static final class Item {
        String name;
        long size;
        long date;
        Uri uri;
        String mime;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        highlight = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_HIGHLIGHT);
        buildUi();
        load();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0x00000000);
        root.setPadding(dp(18), dp(26), dp(18), 0);

        TextView title = new TextView(this);
        title.setText("文件位置");
        title.setTextSize(22);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(Ui.color(this, R.color.text_primary));
        root.addView(title);

        subtitle = new TextView(this);
        subtitle.setText("下载 / " + FileSaver.SUBDIR);
        subtitle.setTextSize(12);
        subtitle.setTextColor(Ui.color(this, R.color.text_secondary));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(4);
        root.addView(subtitle, slp);

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setClipToPadding(false);
        list.setPadding(0, dp(12), 0, dp(12));
        list.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        llp.topMargin = dp(6);
        root.addView(list, llp);
        list.setAdapter(new Adapter());

        TextView sys = new TextView(this);
        sys.setText("用系统文件管理器打开");
        sys.setTextSize(15);
        sys.setTypeface(null, android.graphics.Typeface.BOLD);
        sys.setTextColor(Ui.color(this, R.color.on_accent));
        sys.setGravity(Gravity.CENTER);
        sys.setBackground(Ui.primaryButton(this));
        sys.setOnClickListener(v -> openSystemFolder());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        blp.topMargin = dp(10);
        blp.bottomMargin = dp(24);
        root.addView(sys, blp);

        setContentView(root);
    }

    private void load() {
        new Thread(() -> {
            List<Item> loaded = new ArrayList<>();
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    loaded.addAll(queryMediaStore());
                } else {
                    loaded.addAll(listLegacy());
                }
            } catch (Throwable ignored) {
            }
            runOnUiThread(() -> {
                items.clear();
                items.addAll(loaded);
                ((Adapter) list.getAdapter()).notifyDataSetChanged();
                subtitle.setText("下载 / " + FileSaver.SUBDIR + " · " + items.size() + " 个文件");
            });
        }, "folder-load").start();
    }

    private List<Item> queryMediaStore() {
        List<Item> out = new ArrayList<>();
        Uri base = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String[] proj = {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.MIME_TYPE
        };
        String sel = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
        String[] args = {Environment.DIRECTORY_DOWNLOADS + "/" + FileSaver.SUBDIR + "%"};
        try (Cursor c = getContentResolver().query(base, proj, sel, args,
                MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            if (c == null) return out;
            int iId = c.getColumnIndex(MediaStore.MediaColumns._ID);
            int iName = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            int iSize = c.getColumnIndex(MediaStore.MediaColumns.SIZE);
            int iDate = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
            int iMime = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE);
            while (c.moveToNext()) {
                Item it = new Item();
                it.name = iName >= 0 ? c.getString(iName) : "未命名";
                it.size = iSize >= 0 ? c.getLong(iSize) : 0L;
                it.date = iDate >= 0 ? c.getLong(iDate) * 1000L : 0L;
                it.mime = iMime >= 0 ? c.getString(iMime) : "application/octet-stream";
                if (it.mime == null) it.mime = "application/octet-stream";
                it.uri = ContentUris.withAppendedId(base, c.getLong(iId));
                out.add(it);
            }
        }
        return out;
    }

    private List<Item> listLegacy() {
        List<Item> out = new ArrayList<>();
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), FileSaver.SUBDIR);
        File[] files = dir.listFiles();
        if (files == null) return out;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : files) {
            if (!f.isFile()) continue;
            Item it = new Item();
            it.name = f.getName();
            it.size = f.length();
            it.date = f.lastModified();
            it.uri = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            it.mime = guessMime(f.getName());
            out.add(it);
        }
        return out;
    }

    private static String guessMime(String name) {
        String ext = FileSaver.extOfName(name).toLowerCase(Locale.US);
        String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mime == null ? "application/octet-stream" : mime;
    }

    private void open(Item it) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(it.uri, it.mime);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "没有能打开这类文件的应用", Toast.LENGTH_SHORT).show();
        }
    }

    private void openSystemFolder() {
        Uri dir = null;
        try {
            dir = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Download/" + FileSaver.SUBDIR);
        } catch (Throwable ignored) {
        }

        // 1) 先用目录 uri + 目录 MIME，尽量让文件管理器一步落到 下载/存文件
        if (dir != null) {
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(dir, DocumentsContract.Document.MIME_TYPE_DIR);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (Build.VERSION.SDK_INT >= 26) {
                i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, dir);
            }
            if (tryStart(i)) return;

            // 2) 有些文件管理器不认 vnd.android.document/directory，只认 */*
            Intent alt = new Intent(Intent.ACTION_VIEW).setDataAndType(dir, "*/*");
            alt.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (Build.VERSION.SDK_INT >= 26) {
                alt.putExtra(DocumentsContract.EXTRA_INITIAL_URI, dir);
            }
            if (tryStart(alt)) return;
        }

        // 3) 退回打开「下载」根目录
        try {
            Uri downloads = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Download");
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(downloads, DocumentsContract.Document.MIME_TYPE_DIR);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (tryStart(i)) return;
        } catch (Throwable ignored) {
        }

        Toast.makeText(this, "这台机器的文件管理器不认目录跳转，已存在 下载/"
                + FileSaver.SUBDIR, Toast.LENGTH_LONG).show();
    }

    private boolean tryStart(Intent i) {
        try {
            if (i.resolveActivity(getPackageManager()) == null) return false;
            startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Item getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Item it = getItem(position);
            boolean hot = highlight != null && highlight.equals(it.name);

            LinearLayout row = new LinearLayout(FolderActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackground(Ui.card(FolderActivity.this, row, hot));
            row.setLayoutParams(new AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView name = new TextView(FolderActivity.this);
            name.setText(it.name);
            name.setTextSize(15);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setTextColor(Ui.color(FolderActivity.this, R.color.text_primary));
            row.addView(name);

            TextView meta = new TextView(FolderActivity.this);
            StringBuilder sb = new StringBuilder();
            sb.append(ApkSharer.humanSize(it.size));
            if (it.date > 0) {
                sb.append(" · ").append(new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                        .format(new Date(it.date)));
            }
            if (hot) sb.append(" · 刚保存");
            meta.setText(sb.toString());
            meta.setTextSize(11);
            meta.setMaxLines(1);
            meta.setTextColor(Ui.color(FolderActivity.this, R.color.text_secondary));
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = dp(3);
            row.addView(meta, mlp);

            row.setOnClickListener(v -> open(it));
            return row;
        }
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
