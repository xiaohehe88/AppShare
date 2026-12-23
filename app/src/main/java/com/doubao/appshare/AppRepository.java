package com.doubao.appshare;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Build;

import java.io.File;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** 读取设备上已安装的应用。 */
public final class AppRepository {

    private AppRepository() {
    }

    @SuppressWarnings("deprecation")
    public static List<AppEntry> load(Context ctx, boolean includeSystem) {
        PackageManager pm = ctx.getPackageManager();
        List<PackageInfo> packages;
        if (Build.VERSION.SDK_INT >= 33) {
            packages = pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0));
        } else {
            packages = pm.getInstalledPackages(0);
        }

        String selfPkg = ctx.getPackageName();
        List<AppEntry> out = new ArrayList<>(packages.size());

        for (PackageInfo pi : packages) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null) continue;

            boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            if (system && !includeSystem) continue;

            // 系统应用的 publicSourceDir 可能为空或指向 /system、/product 分区，
            // 依次回退，尽量拿到真实 apk 路径；读不到也先列出来，分享时再给明确提示。
            String base = ai.publicSourceDir != null && !ai.publicSourceDir.isEmpty()
                    ? ai.publicSourceDir : ai.sourceDir;
            if (base == null || base.isEmpty()) base = ai.sourceDir;
            if (base == null || base.isEmpty()) continue;

            ArrayList<File> files = new ArrayList<>(2);
            File baseFile = new File(base);
            if (baseFile.exists() || baseFile.canRead()) files.add(baseFile);
            String[] splits = ai.splitPublicSourceDirs != null
                    ? ai.splitPublicSourceDirs : ai.splitSourceDirs;
            if (splits != null) {
                for (String s : splits) {
                    if (s == null) continue;
                    File f = new File(s);
                    if (f.exists() || f.canRead()) files.add(f);
                }
            }
            if (files.isEmpty()) continue;

            long size = 0L;
            for (File f : files) size += f.length();

            String label;
            try {
                label = String.valueOf(ai.loadLabel(pm));
            } catch (Throwable t) {
                label = pi.packageName;
            }
            Drawable icon;
            try {
                icon = ai.loadIcon(pm);
            } catch (Throwable t) {
                icon = null;
            }

            int targetSdk = ai.targetSdkVersion;

            out.add(new AppEntry(
                    pi.packageName,
                    label,
                    pi.versionName,
                    Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode,
                    size,
                    pi.lastUpdateTime,
                    system,
                    pi.packageName.equals(selfPkg),
                    targetSdk,
                    files,
                    icon));
        }

        final Collator collator = Collator.getInstance(Locale.CHINA);
        Collections.sort(out, (a, b) -> collator.compare(a.label, b.label));
        return out;
    }
}
