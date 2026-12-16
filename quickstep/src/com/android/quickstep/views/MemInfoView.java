/*
 * Copyright (C) 2022 Project Kaleidoscope
 *               2024-2025 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.quickstep.views;

import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.THREAD_POOL_EXECUTOR;

import android.app.ActivityManager;
import android.app.ActivityManager.RunningAppProcessInfo;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.RemoteException;
import android.provider.Settings;
import android.text.format.Formatter;
import android.util.AttributeSet;
import android.util.FloatProperty;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout.LayoutParams;
import android.widget.TextView;

import com.android.internal.util.MemInfoReader;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.Insettable;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.util.MultiValueAlpha;
import com.android.launcher3.util.NavigationMode;
import com.android.settingslib.development.DevelopmentSettingsEnabler;

import java.util.Arrays;
import java.util.List;

public class MemInfoView extends TextView implements Insettable {

    private static final int ALPHA_STATE_CTRL = 0;
    public static final int ALPHA_FS_PROGRESS = 1;

    private static final String TAG = "MemInfoView";

    public static final FloatProperty<MemInfoView> STATE_CTRL_ALPHA =
            new FloatProperty<MemInfoView>("state control alpha") {
                @Override
                public Float get(MemInfoView view) {
                    return view.getAlpha(ALPHA_STATE_CTRL);
                }

                @Override
                public void setValue(MemInfoView view, float v) {
                    view.setAlpha(ALPHA_STATE_CTRL, v);
                }
            };

    private final Rect mInsets = new Rect();

    private DeviceProfile mDp;
    private MultiValueAlpha mAlpha;
    private final ActivityManager mActivityManager;
    private volatile int mGeneration;
    private boolean mMonitoring;
    private final Runnable mRefresh = this::refreshMemory;

    public MemInfoView(Context context, AttributeSet attrs) {
        super(context, attrs);

        mAlpha = new MultiValueAlpha(this, 2);
        mAlpha.setUpdateVisibility(true);
        mActivityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        setListener(context);
    }

    @Override
    public void setVisibility(int visibility) {
        if (visibility == VISIBLE) {
            boolean showMeminfo = LauncherPrefs.RECENTS_MEMINFO.get(getContext());
            if (!showMeminfo) visibility = GONE;
        }

        super.setVisibility(visibility);

        if (visibility != VISIBLE) stopMemoryMonitoring();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (isVisible && LauncherPrefs.RECENTS_MEMINFO.get(getContext())) {
            if (!mMonitoring) {
                mMonitoring = true;
                refreshMemory();
            }
        } else {
            stopMemoryMonitoring();
        }
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateVerticalMargin(DisplayController.getNavigationMode(getContext()));
    }

    @Override
    public void setInsets(Rect insets) {
        mInsets.set(insets);
        updateVerticalMargin(DisplayController.getNavigationMode(getContext()));
        updatePadding();
    }

    private void updatePadding() {
        setPadding(mInsets.left, 0, mInsets.right, 0);
    }

    public void setDp(DeviceProfile dp) {
        mDp = dp;
        updateVerticalMargin(DisplayController.getNavigationMode(getContext()));
    }

    public void setAlpha(int alphaType, float alpha) {
        mAlpha.get(alphaType).setValue(alpha);
    }

    public float getAlpha(int alphaType) {
        return mAlpha.get(alphaType).getValue();
    }

    public void updateVerticalMargin(NavigationMode mode) {
        if (mDp == null) {
            return;
        }

        LayoutParams lp = (LayoutParams) getLayoutParams();
        int bottomMargin = mDp.getMemInfoBottomMargin();

        lp.setMargins(lp.leftMargin, lp.topMargin, lp.rightMargin, bottomMargin);
        lp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
        setLayoutParams(lp);
    }

    public void setListener(Context context) {
        setOnClickListener(view -> {
            if (DevelopmentSettingsEnabler.isDevelopmentSettingsEnabled(context)
                    && openSettings(context, new Intent(Intent.ACTION_MAIN)
                            .setClassName("com.android.settings",
                                    "com.android.settings.Settings$RunningServicesActivity"))) {
                return;
            }
            if (!openSettings(context, new Intent("android.settings.APP_MEMORY_USAGE")
                    .setPackage("com.android.settings"))) {
                openSettings(context, new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
            }
        });
    }

    private static boolean openSettings(Context context, Intent intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Unable to open " + intent, e);
            return false;
        }
    }

    // Running services counts cached processes as free in its default view.
    private long getBackgroundPssBytes() {
        try {
            List<RunningAppProcessInfo> processes = mActivityManager.getRunningAppProcesses();
            if (processes == null) return 0;

            int[] pids = new int[processes.size()];
            int count = 0;
            for (RunningAppProcessInfo process : processes) {
                if (process.pid > 0
                        && process.importance >= RunningAppProcessInfo.IMPORTANCE_CACHED) {
                    pids[count++] = process.pid;
                }
            }
            if (count == 0) return 0;

            long totalKb = 0;
            for (long pss : ActivityManager.getService().getProcessPss(Arrays.copyOf(pids, count))) {
                totalKb += pss;
            }
            return totalKb * 1024L;
        } catch (RemoteException | RuntimeException e) {
            // Process information may disappear or be restricted. Keep the kernel figures.
            return 0;
        }
    }

    private void refreshMemory() {
        if (!mMonitoring) return;
        int generation = mGeneration;
        THREAD_POOL_EXECUTOR.execute(() -> {
            if (generation != mGeneration) return;
            MemInfoReader info = new MemInfoReader();
            info.readMemInfo();
            long total = info.getTotalSize();
            long free = Math.min(total,
                    info.getFreeSize() + info.getCachedSize() + getBackgroundPssBytes());
            MAIN_EXECUTOR.execute(() -> {
                if (!mMonitoring || generation != mGeneration || !isAttachedToWindow()) return;
                Context context = getContext();
                setText(context.getString(R.string.meminfo_text,
                        Formatter.formatShortFileSize(context, free),
                        Formatter.formatShortFileSize(context, total)));
                postDelayed(mRefresh, 3000);
            });
        });
    }

    private void stopMemoryMonitoring() {
        if (!mMonitoring) return;
        mMonitoring = false;
        mGeneration++;
        removeCallbacks(mRefresh);
        // A new visit must not show the last session's sample while the worker is busy.
        setText(null);
    }

    @Override
    protected void onDetachedFromWindow() {
        stopMemoryMonitoring();
        super.onDetachedFromWindow();
    }
}
