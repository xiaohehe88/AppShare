package com.doubao.appshare;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 把已安装应用的安装包复制/打包到可分享的位置。 */
public final class ApkSharer {

    public static final String MIME_APK = "application/vnd.android.package-archive";
    public static final String MIME_ZIP = "application/zip";

    private ApkSharer() {
    }

    public static File shareDir(Context ctx) {
        File dir = new File(ctx.getCacheDir(), "share");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** 准备分享文件：单 APK 直接复制，拆分安装打成 .apks(zip)。 */
    public static File prepare(Context ctx, AppEntry e) throws IOException {
        File dir = shareDir(ctx);
        String base = safe(e.label) + "_v" + safe(e.versionName) + "_" + safe(e.pkg);
        if (e.apkFiles.isEmpty()) throw new IOException("找不到安装包路径");
        for (File f : e.apkFiles) {
            if (!f.canRead()) {
                throw new IOException("读不到这个系统预置包的安装文件：\n" + f.getAbsolutePath()
                        + "\n该 apk 在系统分区里且被 SELinux 限制，普通应用无法直接拷贝。");
            }
        }
        if (e.apkFiles.size() == 1) {
            File dst = new File(dir, base + ".apk");
            copy(e.apkFiles.get(0), dst);
            return dst;
        }
        File dst = new File(dir, base + ".apks");
        zip(e.apkFiles, dst);
        return dst;
    }

    public static String mimeOf(File f) {
        return f.getName().endsWith(".apk") ? MIME_APK : MIME_ZIP;
    }

    /** 清掉上次分享留下的临时包，避免缓存无限增长。 */
    public static void clearCache(Context ctx) {
        File dir = shareDir(ctx);
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** 保存到系统「下载」目录，返回可读 uri。 */
    public static Uri saveToDownloads(Context ctx, File src, String displayName) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(src));
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/" + FileSaver.SUBDIR);
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("无法在下载目录创建文件");
            try (InputStream in = new BufferedInputStream(new FileInputStream(src));
                 OutputStream os = cr.openOutputStream(uri)) {
                if (os == null) throw new IOException("无法写入下载目录");
                copy(in, os);
            } catch (IOException ex) {
                cr.delete(uri, null, null);
                throw ex;
            }
            return uri;
        }

        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), FileSaver.SUBDIR);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建下载目录");
        File dst = new File(dir, displayName);
        copy(src, dst);
        return Uri.fromFile(dst);
    }

    public static String humanSize(long bytes) {
        if (bytes <= 0) return "0 B";
        String[] units = {"B", "KB", "MB", "GB"};
        double v = bytes;
        int i = 0;
        while (v >= 1024 && i < units.length - 1) {
            v /= 1024;
            i++;
        }
        if (i == 0) return bytes + " B";
        return (v >= 100 ? String.format(java.util.Locale.US, "%.0f", v)
                : String.format(java.util.Locale.US, "%.1f", v)) + " " + units[i];
    }

    private static String safe(String s) {
        if (s == null || s.trim().isEmpty()) return "app";
        String r = s.replaceAll("[\\\\/:*?\"<>|\\s]+", "_").trim();
        if (r.length() > 40) r = r.substring(0, 40);
        return r.isEmpty() ? "app" : r;
    }

    private static void copy(File src, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (InputStream in = new BufferedInputStream(new FileInputStream(src));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dst))) {
            copy(in, out);
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[128 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
    }

    private static void zip(List<File> files, File dst) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(dst)))) {
            zos.setLevel(0); // 安装包已是压缩格式，直接存储更快
            for (File f : files) {
                zos.putNextEntry(new ZipEntry(f.getName()));
                try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
                    copy(in, zos);
                }
                zos.closeEntry();
            }
        }
    }
}
