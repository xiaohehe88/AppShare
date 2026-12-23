package com.doubao.appshare;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import androidx.core.content.FileProvider;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 把「分享」过来的内容落盘到 下载/存文件。 */
public final class FileSaver {

    public static final String SUBDIR = "存文件";

    private FileSaver() {
    }

    /** 一次落盘的结果：文件名 + 可直接打开它的 uri + mime。 */
    public static final class Saved {
        public final String name;
        public final Uri uri;
        public final String mime;

        Saved(String name, Uri uri, String mime) {
            this.name = name;
            this.uri = uri;
            this.mime = mime;
        }
    }

    /** 保存一个 content uri。 */
    public static Saved saveUri(Context ctx, Uri uri, String fallbackMime) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        String mime = cr.getType(uri);
        if (mime == null || mime.isEmpty()) mime = fallbackMime;
        if (mime == null || mime.isEmpty() || "*/*".equals(mime)) mime = guessMimeByName(displayName(cr, uri));

        String name = displayName(cr, uri);
        if (name == null || name.trim().isEmpty()) {
            name = "分享_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date())
                    + "." + extOf(mime);
        }
        name = sanitize(name);
        if (extOfName(name).isEmpty()) name = name + "." + extOf(mime);

        if (Build.VERSION.SDK_INT >= 29) {
            return saveToMediaStore(ctx, uri, name, mime);
        }
        return saveToPublicDir(ctx, uri, name, mime);
    }

    /** 分享过来只有文字（常见于浏览器分享网页）时，落成一个 txt。 */
    public static Saved saveText(Context ctx, String subject, String text) throws IOException {
        String base = subject == null ? "" : sanitize(subject.trim());
        if (base.isEmpty()) base = "分享内容_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        if (base.length() > 60) base = base.substring(0, 60);
        String name = base + ".txt";
        byte[] bytes = (text == null ? "" : text).getBytes("UTF-8");

        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/" + SUBDIR);
            Uri out = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (out == null) throw new IOException("无法在下载目录创建文件");
            try (OutputStream os = cr.openOutputStream(out)) {
                if (os == null) throw new IOException("无法写入下载目录");
                os.write(bytes);
            } catch (IOException ex) {
                cr.delete(out, null, null);
                throw ex;
            }
            String real = displayName(cr, out);
            return new Saved(real == null ? name : real, out, "text/plain");
        }

        File f = unique(dirForLegacy(), name);
        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(f))) {
            os.write(bytes);
        }
        scan(ctx, f);
        return new Saved(f.getName(), providerUri(ctx, f), "text/plain");
    }

    private static Saved saveToMediaStore(Context ctx, Uri src, String name, String mime) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + SUBDIR);
        Uri out = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (out == null) throw new IOException("无法在下载目录创建文件");
        try (InputStream in = new BufferedInputStream(cr.openInputStream(src));
             OutputStream os = cr.openOutputStream(out)) {
            if (os == null) throw new IOException("无法写入下载目录");
            copy(in, os);
        } catch (IOException ex) {
            cr.delete(out, null, null);
            throw ex;
        }
        // 部分机型 insert 后会把重名改成 "name (1).ext"，读回来给用户看真实文件名
        String real = displayName(cr, out);
        return new Saved(real == null ? name : real, out, mime);
    }

    private static Saved saveToPublicDir(Context ctx, Uri src, String name, String mime) throws IOException {
        File dst = unique(dirForLegacy(), name);
        try (InputStream in = new BufferedInputStream(ctx.getContentResolver().openInputStream(src));
             OutputStream os = new BufferedOutputStream(new FileOutputStream(dst))) {
            if (in == null) throw new IOException("无法读取来源文件");
            copy(in, os);
        }
        scan(ctx, dst);
        return new Saved(dst.getName(), providerUri(ctx, dst), mime);
    }

    private static Uri providerUri(Context ctx, File f) {
        return FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".files", f);
    }

    private static File dirForLegacy() throws IOException {
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), SUBDIR);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建 下载/" + SUBDIR + " 目录");
        return dir;
    }

    private static void scan(Context ctx, File f) {
        try {
            MediaScannerConnection.scanFile(ctx, new String[]{f.getAbsolutePath()}, null, null);
        } catch (Throwable ignored) {
        }
    }

    static String displayName(ContentResolver cr, Uri uri) {
        if (uri == null) return null;
        try (Cursor c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static String sanitize(String name) {
        if (name == null) return "";
        String s = name.replace('/', '_').replace('\\', '_').replace('\n', ' ').replace('\r', ' ');
        s = s.replaceAll("[\\\\:*?\"<>|]", "_").trim();
        while (s.startsWith(".")) s = s.substring(1);
        return s;
    }

    static String extOfName(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 && i < name.length() - 1 ? name.substring(i + 1) : "";
    }

    static String extOf(String mime) {
        if (mime == null) return "bin";
        String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        if (ext != null && !ext.isEmpty()) return ext;
        if ("text/plain".equals(mime)) return "txt";
        if (mime.startsWith("image/")) return "jpg";
        if (mime.startsWith("video/")) return "mp4";
        if (mime.startsWith("audio/")) return "m4a";
        return "bin";
    }

    private static String guessMimeByName(String name) {
        String ext = name == null ? "" : extOfName(name);
        String mime = ext.isEmpty() ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US));
        return mime == null ? "application/octet-stream" : mime;
    }

    private static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int i = 1; i < 1000; i++) {
            File cand = new File(dir, base + " (" + i + ")" + ext);
            if (!cand.exists()) return cand;
        }
        return new File(dir, base + "_" + System.currentTimeMillis() + ext);
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
    }
}
