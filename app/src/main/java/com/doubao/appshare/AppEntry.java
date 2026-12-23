package com.doubao.appshare;

import android.content.pm.ApplicationInfo;
import android.graphics.drawable.Drawable;

import java.io.File;
import java.util.List;

/** 一个已安装应用的快照。 */
public class AppEntry {

    public final String pkg;
    public final String label;
    public final String versionName;
    public final long versionCode;
    public final long size;
    public final long updated;
    public final boolean system;
    public final boolean self;
    public final int targetSdk;
    public final List<File> apkFiles;
    public final Drawable icon;

    public AppEntry(String pkg, String label, String versionName, long versionCode, long size,
                    long updated, boolean system, boolean self, int targetSdk,
                    List<File> apkFiles, Drawable icon) {
        this.pkg = pkg;
        this.label = label;
        this.versionName = versionName == null ? "" : versionName;
        this.versionCode = versionCode;
        this.size = size;
        this.updated = updated;
        this.system = system;
        this.self = self;
        this.targetSdk = targetSdk;
        this.apkFiles = apkFiles;
        this.icon = icon;
    }

    public String searchKey() {
        return (label + " " + pkg).toLowerCase();
    }

    /** 是否是多 APK 的拆分安装（App Bundle / split APK）。 */
    public boolean isSplit() {
        return apkFiles.size() > 1;
    }
}
