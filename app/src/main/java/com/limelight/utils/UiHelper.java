package com.limelight.utils;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.GameManager;
import android.app.GameState;
import android.app.LocaleManager;
import android.app.UiModeManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.os.Build;
import android.os.LocaleList;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceGroup;
import android.preference.PreferenceManager;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.preferences.PreferenceConfiguration;

import java.util.Locale;

public class UiHelper {

    private static final int TV_VERTICAL_PADDING_DP = 15;
    private static final int TV_HORIZONTAL_PADDING_DP = 15;
    private static final int SETTINGS_MAX_WIDTH_DP = 960;

    private static void setGameModeStatus(Context context, boolean streaming, boolean interruptible) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                GameManager gameManager = context.getSystemService(GameManager.class);
                if (gameManager == null) {
                    return; // Not supported on this device (e.g., Meta Quest)
                }

                if (streaming) {
                    gameManager.setGameState(new GameState(false, interruptible ? GameState.MODE_GAMEPLAY_INTERRUPTIBLE : GameState.MODE_GAMEPLAY_UNINTERRUPTIBLE));
                } else {
                    gameManager.setGameState(new GameState(false, GameState.MODE_NONE));
                }
            } catch (Throwable t) {
                // Swallow any failure. Some OEM builds ship partial/incompatible GameManager impls.
            }
        }
    }

    public static void notifyStreamConnecting(Context context) {
        setGameModeStatus(context, true, true);
    }

    public static void notifyStreamConnected(Context context) {
        setGameModeStatus(context, true, false);
    }

    public static void notifyStreamEnteringPiP(Context context) {
        setGameModeStatus(context, true, true);
    }

    public static void notifyStreamExitingPiP(Context context) {
        setGameModeStatus(context, true, false);
    }

    public static void notifyStreamEnded(Context context) {
        setGameModeStatus(context, false, false);
    }

    public static void setLocale(Activity activity)
    {
        String locale = PreferenceConfiguration.readPreferences(activity).language;
        if (!locale.equals(PreferenceConfiguration.DEFAULT_LANGUAGE)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // On Android 13, migrate this non-default language setting into the OS native API
                LocaleManager localeManager = activity.getSystemService(LocaleManager.class);
                localeManager.setApplicationLocales(LocaleList.forLanguageTags(locale));
                PreferenceConfiguration.completeLanguagePreferenceMigration(activity);
            }
            else {
                Configuration config = new Configuration(activity.getResources().getConfiguration());

                // Some locales include both language and country which must be separated
                // before calling the Locale constructor.
                if (locale.contains("-"))
                {
                    config.locale = new Locale(locale.substring(0, locale.indexOf('-')),
                            locale.substring(locale.indexOf('-') + 1));
                }
                else
                {
                    config.locale = new Locale(locale);
                }

                activity.getResources().updateConfiguration(config, activity.getResources().getDisplayMetrics());
            }
        }
    }

    private static int getNavigationBarBottomInset(WindowInsets windowInsets) {
        // Use the whole navigation bar, not just its tappable part. With gesture
        // navigation nothing there is tappable, but the transparent gesture bar
        // still covers the bottom of the list.
        int navBarBottom;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            navBarBottom = windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom;
        }
        else {
            navBarBottom = windowInsets.getSystemWindowInsetBottom();
        }

        return Math.max(navBarBottom, windowInsets.getTappableElementInsets().bottom);
    }

    private static void requestApplyInsetsWhenAttached(View view) {
        // Requesting insets does nothing until the view is attached, and views
        // created in a fragment's onCreateView() aren't attached yet
        if (view.isAttachedToWindow()) {
            view.requestApplyInsets();
        }
        else {
            view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    v.removeOnAttachStateChangeListener(this);
                    v.requestApplyInsets();
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                }
            });
        }
    }

    public static void applyStatusBarPadding(View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            final int baseBottomPadding = view.getPaddingBottom();

            // This applies the padding that we omitted in notifyNewRootView() on Q
            view.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View view, WindowInsets windowInsets) {
                    view.setPadding(view.getPaddingLeft(),
                            view.getPaddingTop(),
                            view.getPaddingRight(),
                            baseBottomPadding + getNavigationBarBottomInset(windowInsets));
                    return windowInsets;
                }
            });

            requestApplyInsetsWhenAttached(view);
        }
    }

    public static void applyStatusBarMargin(View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            final int baseBottomMargin = ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).bottomMargin;

            view.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View view, WindowInsets windowInsets) {
                    ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
                    int bottomMargin = baseBottomMargin + getNavigationBarBottomInset(windowInsets);
                    if (params.bottomMargin != bottomMargin) {
                        params.bottomMargin = bottomMargin;
                        view.setLayoutParams(params);
                    }
                    return windowInsets;
                }
            });

            requestApplyInsetsWhenAttached(view);
        }
    }

    // The setting for less space around the controls, for small screens
    public static final String COMPACT_UI_PREF_STRING = "checkbox_compact_ui";

    public static boolean isCompactUi(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(COMPACT_UI_PREF_STRING,
                context.getResources().getBoolean(R.bool.compact_ui_default));
    }

    // Applies the compact layout's sizes over the activity's theme when the setting is on.
    // Call this before setContentView(). Returns whether it was applied, so the activity
    // can recreate itself if the setting changes.
    public static boolean applyCompactTheme(Activity activity) {
        boolean compact = isCompactUi(activity);
        if (compact) {
            activity.getTheme().applyStyle(R.style.CompactUi, true);
        }
        return compact;
    }

    // Gives settings the compact layout's rows and headings when the setting is on.
    // Call this after adding the settings and before their list is shown.
    public static void applyCompactPreferences(Context context, PreferenceGroup group) {
        if (!isCompactUi(context)) {
            return;
        }

        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference pref = group.getPreference(i);
            if (pref instanceof PreferenceCategory) {
                pref.setLayoutResource(R.layout.preference_category_compact);
            }
            else {
                pref.setLayoutResource(R.layout.preference_compact);
            }

            if (pref instanceof PreferenceGroup) {
                applyCompactPreferences(context, (PreferenceGroup) pref);
            }
        }
    }

    // Pads a settings fragment's list so it scrolls behind the navigation bar
    // but its last setting can still scroll clear of it, and narrows the items
    // in landscape so they don't stretch across the whole screen
    public static void applyPreferenceListPadding(View fragmentView) {
        View list = fragmentView.findViewById(android.R.id.list);
        if (list instanceof ViewGroup) {
            ((ViewGroup) list).setClipToPadding(false);
            list.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
            list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                           int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    int width = right - left;
                    int maxWidthPx = (int) (SETTINGS_MAX_WIDTH_DP * v.getResources().getDisplayMetrics().density);
                    int side = Math.max(0, (width - maxWidthPx) / 2);
                    if (v.getPaddingLeft() != side || v.getPaddingRight() != side) {
                        v.setPadding(side, v.getPaddingTop(), side, v.getPaddingBottom());
                    }
                }
            });
            applyStatusBarPadding(list);
        }
        else {
            applyStatusBarPadding(fragmentView);
        }
    }

    public static void notifyNewRootView(final Activity activity)
    {
        View rootView = activity.findViewById(android.R.id.content);
        UiModeManager modeMgr = (UiModeManager) activity.getSystemService(Context.UI_MODE_SERVICE);

        // Set GameState.MODE_NONE initially for all activities
        setGameModeStatus(activity, false, false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Allow this non-streaming activity to layout under notches.
            //
            // We should NOT do this for the Game activity unless
            // the user specifically opts in, because it can obscure
            // parts of the streaming surface.
            activity.getWindow().getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        if (modeMgr.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION) {
            // Increase view padding on TVs
            float scale = activity.getResources().getDisplayMetrics().density;
            int verticalPaddingPixels = (int) (TV_VERTICAL_PADDING_DP*scale + 0.5f);
            int horizontalPaddingPixels = (int) (TV_HORIZONTAL_PADDING_DP*scale + 0.5f);

            rootView.setPadding(horizontalPaddingPixels, verticalPaddingPixels,
                    horizontalPaddingPixels, verticalPaddingPixels);
        }
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Draw under the status bar on Android Q devices

            // Using getDecorView() here breaks the translucent status/navigation bar when gestures are disabled
            activity.findViewById(android.R.id.content).setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View view, WindowInsets windowInsets) {
                    // Use the tappable insets so we can draw under the status bar in gesture mode,
                    // but keep clear of a camera cutout, which is beside the content in landscape
                    // where no bar covers it. The layout's own padding already keeps it that far
                    // from the edge, so it only needs the rest.
                    Insets tappableInsets = windowInsets.getTappableElementInsets();
                    int left = tappableInsets.left;
                    int top = tappableInsets.top;
                    int right = tappableInsets.right;
                    DisplayCutout cutout = windowInsets.getDisplayCutout();
                    if (cutout != null) {
                        View layout = ((ViewGroup) view).getChildCount() > 0 ? ((ViewGroup) view).getChildAt(0) : null;
                        int layoutLeft = layout != null ? layout.getPaddingLeft() : 0;
                        int layoutTop = layout != null ? layout.getPaddingTop() : 0;
                        int layoutRight = layout != null ? layout.getPaddingRight() : 0;
                        left = Math.max(left, cutout.getSafeInsetLeft() - layoutLeft);
                        top = Math.max(top, cutout.getSafeInsetTop() - layoutTop);
                        right = Math.max(right, cutout.getSafeInsetRight() - layoutRight);
                    }
                    view.setPadding(left, top, right, 0);

                    // Show a translucent navigation bar if we can't tap there
                    if (tappableInsets.bottom != 0) {
                        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
                    }
                    else {
                        activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
                    }

                    return windowInsets;
                }
            });

            activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    public static void showDecoderCrashDialog(Activity activity) {
        final SharedPreferences prefs = activity.getSharedPreferences("DecoderTombstone", 0);
        final int crashCount = prefs.getInt("CrashCount", 0);
        int lastNotifiedCrashCount = prefs.getInt("LastNotifiedCrashCount", 0);

        // Remember the last crash count we notified at, so we don't
        // display the crash dialog every time the app is started until
        // they stream again
        if (crashCount != 0 && crashCount != lastNotifiedCrashCount) {
            if (crashCount % 3 == 0) {
                // At 3 consecutive crashes, we'll forcefully reset their settings
                PreferenceConfiguration.resetStreamingSettings(activity);
                Dialog.displayDialog(activity,
                        activity.getResources().getString(R.string.title_decoding_reset),
                        activity.getResources().getString(R.string.message_decoding_reset),
                        new Runnable() {
                            @Override
                            public void run() {
                                // Mark notification as acknowledged on dismissal
                                prefs.edit().putInt("LastNotifiedCrashCount", crashCount).apply();
                            }
                        });
            }
            else {
                Dialog.displayDialog(activity,
                        activity.getResources().getString(R.string.title_decoding_error),
                        activity.getResources().getString(R.string.message_decoding_error),
                        new Runnable() {
                            @Override
                            public void run() {
                                // Mark notification as acknowledged on dismissal
                                prefs.edit().putInt("LastNotifiedCrashCount", crashCount).apply();
                            }
                        });
            }
        }
    }

    public static void displayQuitConfirmationDialog(Activity parent, final Runnable onYes, final Runnable onNo) {
        DialogInterface.OnClickListener dialogClickListener = new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                switch (which){
                    case DialogInterface.BUTTON_POSITIVE:
                        if (onYes != null) {
                            onYes.run();
                        }
                        break;

                    case DialogInterface.BUTTON_NEGATIVE:
                        if (onNo != null) {
                            onNo.run();
                        }
                        break;
                }
            }
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(parent);
        builder.setMessage(parent.getResources().getString(R.string.applist_quit_confirmation))
                .setPositiveButton(parent.getResources().getString(R.string.yes), dialogClickListener)
                .setNegativeButton(parent.getResources().getString(R.string.no), dialogClickListener)
                .show();
    }

    public static void displayDeletePcConfirmationDialog(Activity parent, ComputerDetails computer, final Runnable onYes, final Runnable onNo) {
        DialogInterface.OnClickListener dialogClickListener = new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                switch (which){
                    case DialogInterface.BUTTON_POSITIVE:
                        if (onYes != null) {
                            onYes.run();
                        }
                        break;

                    case DialogInterface.BUTTON_NEGATIVE:
                        if (onNo != null) {
                            onNo.run();
                        }
                        break;
                }
            }
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(parent);
        builder.setMessage(parent.getResources().getString(R.string.delete_pc_msg))
                .setTitle(computer.name)
                .setPositiveButton(parent.getResources().getString(R.string.yes), dialogClickListener)
                .setNegativeButton(parent.getResources().getString(R.string.no), dialogClickListener)
                .show();
    }

    // The display's refresh rate in its current mode
    public static float getDisplayRefreshRate(Context context) {
        WindowManager windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        return windowManager != null ? windowManager.getDefaultDisplay().getRefreshRate() : 0;
    }

    // Whether a frame rate fits a refresh rate: one is a whole multiple of the other, within
    // 1% so that rates like 59.94Hz count. Unknown rates count as fitting.
    public static boolean isFrameRateMatched(int fps, double refreshHz) {
        if (fps <= 0 || refreshHz <= 0) {
            return true;
        }
        double ratio = refreshHz >= fps ? refreshHz / fps : fps / refreshHz;
        long multiple = Math.round(ratio);
        return Math.abs(ratio - multiple) <= multiple * 0.01;
    }

    public static String formatRefreshRate(double rate) {
        return formatRate(rate, "Hz");
    }

    public static String formatRate(double rate, String unit) {
        // Round to 3 decimal places maximum
        double rounded = Math.round(rate * 1000.0) / 1000.0;

        // Check if the rate has a fractional component
        if (rounded == Math.floor(rounded)) {
            // No fractional part - show as integer
            return String.format("%d%s", (int)rounded, unit);
        } else {
            // Has fractional part - format with up to 3 decimals and remove trailing zeros
            String formatted = String.format("%.3f", rounded);
            formatted = formatted.replaceAll("0+$", "");
            formatted = formatted.replaceAll("\\.$", "");
            return formatted + unit;
        }
    }
}
