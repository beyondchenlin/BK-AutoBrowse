package com.example.videobrowseassistant;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.List;

/**
 * Builds a home-screen-style launch for a platform.
 *
 * <p>{@link PackageManager#getLaunchIntentForPackage(String)} prefers a CATEGORY_INFO
 * activity and leaves the package name on the intent. That is not how the launcher opens
 * an app, and it can fail to bring a specific app (Xiaohongshu) to the front even when
 * the same call opens Douyin or Kuaishou.</p>
 */
final class PlatformLaunchIntent {
    static final String XHS_PACKAGE = "com.xingin.xhs";
    static final String XHS_HOME_SCHEME = "xhsdiscover://home";

    private PlatformLaunchIntent() {
    }

    /** Explicit CATEGORY_LAUNCHER component, or the system launch intent if none is listed. */
    static Intent forPackage(PackageManager packageManager, String packageName) {
        if (packageManager == null || packageName == null || packageName.isEmpty()) {
            return null;
        }
        if (XHS_PACKAGE.equals(packageName)) {
            Intent launcher = explicitLauncher(packageManager, packageName);
            if (launcher != null) {
                return launcher;
            }
        }
        Intent fallback = packageManager.getLaunchIntentForPackage(packageName);
        if (fallback == null) {
            return null;
        }
        if (XHS_PACKAGE.equals(packageName) && fallback.getComponent() != null) {
            fallback.setPackage(null);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        }
        return fallback;
    }

    static Intent forForegroundRetry(PackageManager packageManager, String packageName) {
        if (packageManager == null || packageName == null || packageName.isEmpty()
                || XHS_PACKAGE.equals(packageName)) {
            return forPackage(packageManager, packageName);
        }
        Intent launcher = explicitLauncher(packageManager, packageName);
        return launcher != null ? launcher : forPackage(packageManager, packageName);
    }

    /**
     * Second try for Xiaohongshu only, after a launcher-style open did not reach the foreground.
     * Restricted to the Xiaohongshu package so another app cannot claim the scheme.
     */
    static Intent xhsHomeFallback(String packageName) {
        if (!XHS_PACKAGE.equals(packageName)) {
            return null;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(XHS_HOME_SCHEME));
        intent.setPackage(XHS_PACKAGE);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    private static Intent explicitLauncher(PackageManager packageManager, String packageName) {
        Intent probe = new Intent(Intent.ACTION_MAIN);
        probe.addCategory(Intent.CATEGORY_LAUNCHER);
        probe.setPackage(packageName);
        List<ResolveInfo> matches;
        try {
            matches = packageManager.queryIntentActivities(probe, 0);
        } catch (RuntimeException unavailable) {
            return null;
        }
        if (matches == null || matches.isEmpty()) {
            return null;
        }
        ResolveInfo chosen = null;
        for (ResolveInfo info : matches) {
            if (info == null || info.activityInfo == null || info.activityInfo.name == null) {
                continue;
            }
            if (!info.activityInfo.exported) {
                continue;
            }
            chosen = info;
            break;
        }
        if (chosen == null) {
            return null;
        }
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        intent.setComponent(new ComponentName(
                chosen.activityInfo.packageName, chosen.activityInfo.name));
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return intent;
    }
}
