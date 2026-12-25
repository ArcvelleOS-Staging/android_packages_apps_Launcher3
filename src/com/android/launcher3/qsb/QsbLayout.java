/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.launcher3.qsb;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.util.AttributeSet;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherConstants;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.Reorderable;
import com.android.launcher3.Utilities;
import com.android.launcher3.allapps.AllAppsStore;
import com.android.launcher3.graphics.ThemeManager;
import com.android.launcher3.util.HorizontalInsettableView;
import com.android.launcher3.util.MultiTranslateDelegate;
import com.android.launcher3.views.ActivityContext;

/**
 * Bottom hotseat QSB styled close to Pixel Launcher.
 */
public class QsbLayout extends FrameLayout implements Reorderable, HorizontalInsettableView,
        SharedPreferences.OnSharedPreferenceChangeListener, AllAppsStore.OnUpdateListener {

    private static final String LENS_EXPORTED_ACTIVITY =
            "com.google.android.apps.search.lens.LensExportedActivity";
    private static final String LENS_STANDALONE_PACKAGE = "com.google.ar.lens";

    private final MultiTranslateDelegate mTranslateDelegate = new MultiTranslateDelegate(this);
    private final ThemeManager.ThemeChangeListener mThemeChangeListener = () -> {
        updateIcons();
        refreshOuterBackground();
    };
    private float mScaleForReorderBounce = 1f;
    private float mHorizontalInsets = 0f;
    private ThemeManager mThemeManager;
    private AllAppsStore mAppsStore;
    private boolean mGoogleEnabled;

    private ImageView mGIcon;
    private ImageView mMicIcon;
    private ImageButton mLensIcon;
    private ImageView mAiModeButton;

    public QsbLayout(Context context) {
        this(context, null);
    }

    public QsbLayout(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public QsbLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();

        mThemeManager = ThemeManager.INSTANCE.get(getContext());
        mGIcon = findViewById(R.id.g_icon);
        mMicIcon = findViewById(R.id.mic_icon);
        mLensIcon = findViewById(R.id.lens_icon);
        mAiModeButton = findViewById(R.id.ai_mode_button);

        setOnClickListener(v -> launchSearch());

        setBackground(new QsbOuterDrawable(getContext()));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mThemeManager != null) {
            mThemeManager.addChangeListener(mThemeChangeListener);
        }
        LauncherPrefs.getPrefs(getContext()).registerOnSharedPreferenceChangeListener(this);
        if (ActivityContext.lookupContextNoThrow(getContext()) instanceof Launcher launcher) {
            mAppsStore = launcher.getActivityComponent().getAppsStore();
            mAppsStore.addUpdateListener(this);
        }
        onAppsUpdated();
        refreshOuterBackground();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mThemeManager != null) {
            mThemeManager.removeChangeListener(mThemeChangeListener);
        }
        LauncherPrefs.getPrefs(getContext()).unregisterOnSharedPreferenceChangeListener(this);
        if (mAppsStore != null) {
            mAppsStore.removeUpdateListener(this);
            mAppsStore = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateIcons();
        refreshOuterBackground();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (LauncherPrefs.DOCK_AI_MUSIC_SEARCH.getSharedPrefKey().equals(key)) {
            onAppsUpdated();
        } else if (LauncherPrefs.QSB_OUTER_OPACITY.getSharedPrefKey().equals(key)) {
            refreshOuterBackground();
        }
    }

    /** Draws the search box as frosted glass at the given opacity, without the outer ring. */
    public void setFrosted(boolean frosted, int opacity) {
        if (getBackground() instanceof QsbOuterDrawable outer) {
            outer.setFrosted(frosted, opacity);
        }
        updateAiButtonBackground();
    }

    private void refreshOuterBackground() {
        if (getBackground() instanceof QsbOuterDrawable outer) {
            outer.updateTheme();
        }
        updateAiButtonBackground();
    }

    private void updateAiButtonBackground() {
        if (mAiModeButton == null
                || !(mAiModeButton.getBackground() instanceof RippleDrawable ripple)) {
            return;
        }
        ripple.mutate();
        if (!(ripple.findDrawableByLayerId(android.R.id.background)
                instanceof GradientDrawable bg)) {
            return;
        }
        bg.setStroke(0, Color.TRANSPARENT);
        bg.setColor(QsbOuterDrawable.getSearchBarFillColor(getContext()));
    }

    private void updateIcons() {
        boolean themedIconsEnabled = mThemeManager != null && mThemeManager.isIconThemeEnabled();
        boolean useNothingTint = themedIconsEnabled
                && LauncherPrefs.get(getContext()).get(LauncherPrefs.NOTHING_STYLE_ICONS);
        Integer monoForeground = null;
        if (useNothingTint) {
            boolean night = (getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            monoForeground = getContext().getColor(night
                    ? android.R.color.system_neutral1_50
                    : android.R.color.system_neutral1_900);
        }
        if (mGIcon != null) {
            mGIcon.setImageResource(!mGoogleEnabled ? R.drawable.ic_allapps_search
                    : themedIconsEnabled ? R.drawable.ic_super_g_themed
                            : R.drawable.ic_super_g_color);
            applyMonoTint(mGIcon, monoForeground);
        }
        if (mMicIcon != null) {
            mMicIcon.setImageResource(themedIconsEnabled
                    ? R.drawable.ic_mic_themed
                    : R.drawable.ic_mic_color);
            applyMonoTint(mMicIcon, monoForeground);
        }
        if (mLensIcon != null) {
            mLensIcon.setImageResource(themedIconsEnabled
                    ? R.drawable.ic_lens_themed
                    : R.drawable.ic_lens_color);
            applyMonoTint(mLensIcon, monoForeground);
        }
        if (mAiModeButton != null) {
            boolean isMusicSearch = Utilities.isAiMusicSearchEnabled(getContext());
            mAiModeButton.setContentDescription(getContext().getString(isMusicSearch
                    ? R.string.dock_ai_music_search_title : R.string.label_ai_mode));
            if (themedIconsEnabled) {
                mAiModeButton.setImageResource(isMusicSearch
                        ? R.drawable.ic_music_themed
                        : R.drawable.ic_ai_mode_themed);
            } else {
                mAiModeButton.setImageResource(isMusicSearch
                        ? R.drawable.ic_music_color
                        : R.drawable.ic_ai_mode_color);
            }
            applyMonoTint(mAiModeButton, monoForeground);
        }
    }

    private static void applyMonoTint(ImageView icon, @Nullable Integer monoForeground) {
        if (monoForeground != null) {
            icon.setColorFilter(monoForeground, PorterDuff.Mode.SRC_IN);
        } else {
            icon.clearColorFilter();
        }
    }

    @Override
    public void onAppsUpdated() {
        Context context = getContext();
        mGoogleEnabled = Utilities.isGSAEnabled(context)
                && firstAvailable(context, new Intent(Intent.ACTION_WEB_SEARCH)
                        .setPackage(Utilities.GSA_PACKAGE)) != null;
        bindAction(mMicIcon, mGoogleEnabled ? AssistantIconView.getVoiceSearchIntent(context) : null);
        bindAction(mLensIcon, mGoogleEnabled ? getLensIntent(context) : null);
        bindAction(mAiModeButton, mGoogleEnabled ? AiModeButtonView.getSearchIntent(context) : null);
        if (getBackground() instanceof QsbOuterDrawable outer) {
            outer.setHasEndButton(mAiModeButton != null && mAiModeButton.getVisibility() == VISIBLE);
        }
        updateIcons();
    }

    @Nullable
    private static Intent getLensIntent(Context context) {
        Intent standalone = context.getPackageManager().getLaunchIntentForPackage(
                LENS_STANDALONE_PACKAGE);
        if (standalone != null && firstAvailable(context, standalone) != null) {
            return standalone;
        }
        // Use the exported home screen shortcut. Older Google app builds use a URI handler.
        Intent shortcut = new Intent(Intent.ACTION_VIEW, Uri.parse(Utilities.LENS_URI))
                .putExtra("LensHomescreenShortcut", true);
        // Some Google app versions resolve the legacy alias but reject the request
        // after launch. Prefer the exported shortcut in its own task when available.
        return firstAvailable(context,
                new Intent(shortcut).setClassName(Utilities.GSA_PACKAGE, LENS_EXPORTED_ACTIVITY)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                new Intent(shortcut).setClassName(Utilities.GSA_PACKAGE, Utilities.LENS_ACTIVITY),
                shortcut.setPackage(Utilities.GSA_PACKAGE),
                new Intent(Intent.ACTION_VIEW, Uri.parse("googleapp://lens"))
                        .addCategory(Intent.CATEGORY_BROWSABLE)
                        .setPackage(Utilities.GSA_PACKAGE));
    }

    private void bindAction(ImageView button, @Nullable Intent intent) {
        if (button == null) {
            return;
        }
        button.setVisibility(intent == null ? GONE : VISIBLE);
        button.setOnClickListener(intent == null ? null : v -> {
            if (!launch(intent)) {
                // The provider may have been removed since the last app list update.
                onAppsUpdated();
            }
        });
    }

    @Nullable
    static Intent firstAvailable(Context context, Intent... candidates) {
        PackageManager pm = context.getPackageManager();
        for (Intent intent : candidates) {
            ResolveInfo result = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (result == null || result.activityInfo == null || !result.activityInfo.exported) {
                continue;
            }
            String permission = result.activityInfo.permission;
            if (permission == null
                    || context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                return intent;
            }
        }
        return null;
    }

    private boolean launch(Intent intent) {
        Context context = getContext();
        try {
            if ((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) == 0
                    && Utilities.LENS_URI.equals(intent.getDataString())
                    && ActivityContext.lookupContextNoThrow(context) instanceof Activity activity) {
                // Older Lens integrations require the launcher result token.
                activity.startActivityForResult(new Intent(intent),
                        LauncherConstants.ActivityCodes.REQUEST_LENS);
            } else {
                context.startActivity(new Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            return true;
        } catch (ActivityNotFoundException | SecurityException ignored) {
            return false;
        }
    }

    private void launchSearch() {
        Context context = getContext();
        if (mGoogleEnabled) {
            SearchManager manager = context.getSystemService(SearchManager.class);
            ComponentName provider = manager == null ? null : manager.getGlobalSearchActivity();
            if (provider != null && Utilities.GSA_PACKAGE.equals(provider.getPackageName())
                    && launch(new Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH)
                            .setComponent(provider))) {
                return;
            }
            if (launch(new Intent(Intent.ACTION_WEB_SEARCH).setPackage(Utilities.GSA_PACKAGE))) {
                return;
            }
            onAppsUpdated();
        }
        showBrowserSearch();
    }

    private void showBrowserSearch() {
        if (!(ActivityContext.lookupContextNoThrow(getContext()) instanceof Activity activity)) {
            return;
        }
        EditText input = new EditText(activity);
        input.setSingleLine();
        input.setHint(R.string.label_search);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        int inset = getResources().getDimensionPixelSize(R.dimen.qsb_g_icon_marginStart);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(input, inset, inset, inset, 0)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.label_search, null)
                .create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        input.requestFocus();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String query = input.getText().toString().trim();
            if (!query.isEmpty() && searchInBrowser(query)) {
                dialog.dismiss();
            }
        });
        input.setOnEditorActionListener((v, action, event) ->
                (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_NULL)
                        && dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
    }

    private boolean searchInBrowser(String query) {
        // Resolve a neutral web URL so an app link cannot take over the search.
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/"))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        ResolveInfo result = getContext().getPackageManager().resolveActivity(
                web, PackageManager.MATCH_DEFAULT_ONLY);
        String browser = result != null && result.activityInfo != null && result.handleAllWebDataURI
                ? result.activityInfo.packageName : null;
        // Let the browser use its configured search engine when it supports web search.
        if (browser != null && launch(new Intent(Intent.ACTION_WEB_SEARCH)
                .setPackage(browser).putExtra(SearchManager.QUERY, query))) {
            return true;
        }
        Uri url = Uri.parse("https://duckduckgo.com/").buildUpon()
                .appendQueryParameter("q", query).build();
        Intent fallback = new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE);
        if (browser == null) {
            fallback.setSelector(web);
        } else {
            fallback.setPackage(browser);
        }
        if (launch(fallback)) {
            return true;
        }
        Toast.makeText(getContext(), R.string.activity_not_found, Toast.LENGTH_SHORT).show();
        return false;
    }

    @Override
    public MultiTranslateDelegate getTranslateDelegate() {
        return mTranslateDelegate;
    }

    @Override
    public void setReorderBounceScale(float scale) {
        mScaleForReorderBounce = scale;
        super.setScaleX(scale);
        super.setScaleY(scale);
    }

    @Override
    public float getReorderBounceScale() {
        return mScaleForReorderBounce;
    }

    @Override
    public void setHorizontalInsets(float insetPercentage) {
        mHorizontalInsets = insetPercentage;
        int insetPx = (int) (getWidth() * insetPercentage);
        setPadding(insetPx, getPaddingTop(), insetPx, getPaddingBottom());
    }

    @Override
    public float getHorizontalInsets() {
        return mHorizontalInsets;
    }
}
