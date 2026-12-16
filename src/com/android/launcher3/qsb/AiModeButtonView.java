/*
 * Copyright (C) 2026 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.qsb;

import android.content.Context;
import android.content.Intent;
import android.util.AttributeSet;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import com.android.launcher3.Utilities;

/**
 * Launches assistant-like entry points from the hotseat QSB.
 */
public class AiModeButtonView extends ImageView {

    public AiModeButtonView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AiModeButtonView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setScaleType(ScaleType.CENTER);
    }

    @Nullable
    public static Intent getMusicSearchIntent(Context context) {
        return QsbLayout.firstAvailable(context,
                new Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH")
                        .setPackage(Utilities.GSA_PACKAGE));
    }

    @Nullable
    static Intent getSearchIntent(Context context) {
        if (Utilities.isAiMusicSearchEnabled(context)) {
            return getMusicSearchIntent(context);
        }
        return QsbLayout.firstAvailable(context,
                new Intent("com.google.android.PIXEL_SEARCH").setPackage(Utilities.GSA_PACKAGE),
                new Intent(Intent.ACTION_ASSIST).setPackage(Utilities.GSA_PACKAGE));
    }
}
