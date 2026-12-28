package com.android.launcher3.customization;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Process;
import android.text.TextUtils;
import android.text.format.DateUtils;

import com.android.launcher3.R;
import com.android.launcher3.util.ComponentKey;

class MetadataExtractor {
    private CharSequence mSource;
    private String mVersion;
    private String mLastUpdate;
    private Intent mMarketIntent;

    MetadataExtractor(Context context, ComponentKey key) {
        String unknown = context.getString(R.string.app_info_unknown);
        mSource = unknown;
        mVersion = unknown;
        mLastUpdate = unknown;

        String pkg = key.componentName.getPackageName();
        try {
            if (!Process.myUserHandle().equals(key.user)) {
                // Launcher may not be installed in this profile. LauncherApps exposes the
                // version code and system flag, but not the installer or last update time.
                LauncherApps apps = context.getSystemService(LauncherApps.class);
                if (apps == null) return;
                ApplicationInfo app = apps.getApplicationInfo(pkg, 0, key.user);
                if (app.longVersionCode > 0) {
                    mVersion = Long.toString(app.longVersionCode);
                }
                setSystemSource(context, app);
                return;
            }

            PackageManager pm = context.getPackageManager();
            PackageInfo info = pm.getPackageInfo(pkg, 0);
            mVersion = context.getString(R.string.app_info_version_value,
                    TextUtils.isEmpty(info.versionName) ? unknown : info.versionName,
                    info.getLongVersionCode());
            if (info.lastUpdateTime > 0) {
                mLastUpdate = DateUtils.formatDateTime(context, info.lastUpdateTime,
                        DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_SHOW_DATE);
            }
            setSystemSource(context, info.applicationInfo);

            String installer = pm.getInstallSourceInfo(pkg).getInstallingPackageName();
            if (TextUtils.isEmpty(installer)) return;
            mSource = installer;
            CharSequence label = pm.getApplicationInfo(installer, 0).loadLabel(pm);
            if (!TextUtils.isEmpty(label)) mSource = label;
            mMarketIntent = new Intent(Intent.ACTION_VIEW)
                    .setData(Uri.parse("market://details?id=" + pkg))
                    .setPackage(installer)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        } catch (PackageManager.NameNotFoundException | SecurityException | IllegalStateException
                | IllegalArgumentException | Resources.NotFoundException ignored) {
            // The app, installer or profile can disappear. Keep only details already resolved.
        }
    }

    private void setSystemSource(Context context, ApplicationInfo app) {
        if (app != null && (app.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
            mSource = context.getString(R.string.app_info_source_system);
        }
    }

    CharSequence getSource() {
        return mSource;
    }

    String getLastUpdate() {
        return mLastUpdate;
    }

    String getVersion() {
        return mVersion;
    }

    Intent getMarketIntent() {
        return mMarketIntent;
    }
}
