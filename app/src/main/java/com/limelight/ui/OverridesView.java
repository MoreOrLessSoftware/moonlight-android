package com.limelight.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.FragmentManager;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.preferences.OverridePreferencesFragment;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.utils.UiHelper;

// The overrides section of the main screen. Tapping resolution, frame rate, codec, jitter buffer
// or stats moves to its next option and holding it opens its dialog; tapping bitrate opens its
// dialog. Resolution, frame rate and bitrate open the same dialogs as their settings. The jitter
// buffer only shows while the frame pacing setting is Host-synced.
public class OverridesView {
    public static final String PREF_PERF_OVERLAY_OVERRIDE = "perf_overlay_override";
    // One of jitter_buffer_values
    public static final String PREF_JITTER_BUFFER_OVERRIDE = "jitter_buffer_override_preset";
    // An int from an earlier jitter buffer override, since removed
    private static final String PREF_LEGACY_JITTER_BUFFER_OVERRIDE = "jitter_buffer_override";
    public static final String PREF_OVERRIDES_ENABLED = "overrides_enabled";
    // With the overrides on, whether only codec, bitrate and stats apply, leaving the
    // resolution and frame rate to the settings
    public static final String PREF_OVERRIDES_PARTIAL = "overrides_partial";
    // Bitrate remembered for each codec, suffixed with the codec override
    private static final String PREF_BITRATE_OVERRIDE_PREFIX = "bitrate_override_codec_";
    // Indexed by the codec override: 1 = HEVC, 2 = AV1, 3 = PyroWave
    private static final String[] CODEC_LABELS = {null, "HEVC", "AV1", "PyroWave"};

    private final Activity activity;
    private final LinearLayout overridesSection;
    private final View perfOverlayButton;
    private final TextView perfOverlayLabel;
    private final View codecButton;
    private final TextView codecLabel;
    private final View resolutionButton;
    private final TextView resolutionLabel;
    private final View fpsButton;
    private final TextView fpsLabel;
    // Shown when the frame rate doesn't fit the display's refresh rate
    private final View fpsWarning;
    private final View bitrateButton;
    private final TextView bitrateLabel;
    private final View jitterBufferButton;
    private final TextView jitterBufferLabel;
    private ImageView overridesToggleButton;
    private Runnable shownOverridesListener;
    private final SharedPreferences preferences;
    private final OverridePreferencesFragment overridePreferences;

    public OverridesView(Activity activity) {
        this.activity = activity;
        this.preferences = PreferenceManager.getDefaultSharedPreferences(activity);

        this.overridesSection = activity.findViewById(R.id.overridesSection);
        this.perfOverlayButton = activity.findViewById(R.id.perfOverlayButton);
        this.perfOverlayLabel = activity.findViewById(R.id.perfOverlayLabel);
        this.codecButton = activity.findViewById(R.id.codecButton);
        this.codecLabel = activity.findViewById(R.id.codecLabel);
        this.resolutionButton = activity.findViewById(R.id.resolutionButton);
        this.resolutionLabel = activity.findViewById(R.id.resolutionLabel);
        this.fpsButton = activity.findViewById(R.id.fpsButton);
        this.fpsLabel = activity.findViewById(R.id.fpsLabel);
        this.fpsWarning = activity.findViewById(R.id.fpsWarning);
        this.bitrateButton = activity.findViewById(R.id.bitrateButton);
        this.bitrateLabel = activity.findViewById(R.id.bitrateLabel);
        this.jitterBufferButton = activity.findViewById(R.id.jitterBufferButton);
        this.jitterBufferLabel = activity.findViewById(R.id.jitterBufferLabel);

        // The overrides have no default, so they start from the settings
        OverridePreferencesFragment.setInitialValues(activity);
        setInitialPerfOverlayOverride();
        setInitialJitterBufferOverride();
        this.overridePreferences = attachOverridePreferences();

        initializeButtons();
        updateLabels();

        // Set initial visibility based on preference (default to disabled/hidden)
        updateOverridesSectionVisibility();
    }

    // The hidden fragment holding the overrides that open their settings' dialogs. The
    // views are rebuilt on rotation, but the fragment stays, and is restored with the activity.
    private OverridePreferencesFragment attachOverridePreferences() {
        FragmentManager fragmentManager = activity.getFragmentManager();
        OverridePreferencesFragment fragment =
                (OverridePreferencesFragment) fragmentManager.findFragmentByTag(OverridePreferencesFragment.TAG);
        if (fragment == null) {
            fragment = new OverridePreferencesFragment();
            fragmentManager.beginTransaction()
                    .add(android.R.id.content, fragment, OverridePreferencesFragment.TAG)
                    .commitAllowingStateLoss();
            fragmentManager.executePendingTransactions();
        }

        fragment.setListener(new OverridePreferencesFragment.Listener() {
            @Override
            public void onOverrideChanged() {
                updateLabels();
            }
        });
        return fragment;
    }

    private boolean isPartial() {
        return preferences.getBoolean(PREF_OVERRIDES_PARTIAL, false);
    }

    // Moves from off to all the overrides, then to just codec, bitrate and stats, then off
    public void toggleOverridesEnabled() {
        boolean enabled = isOverridesEnabled();
        boolean partial = isPartial();

        SharedPreferences.Editor editor = preferences.edit();
        if (!enabled) {
            editor.putBoolean(PREF_OVERRIDES_ENABLED, true).putBoolean(PREF_OVERRIDES_PARTIAL, false);
        }
        else if (!partial) {
            editor.putBoolean(PREF_OVERRIDES_PARTIAL, true);
        }
        else {
            editor.putBoolean(PREF_OVERRIDES_ENABLED, false).putBoolean(PREF_OVERRIDES_PARTIAL, false);
        }
        editor.apply();

        updateOverridesSectionVisibility();
    }

    private void updateOverridesSectionVisibility() {
        if (overridesSection == null) {
            return;
        }

        overridesSection.setVisibility(isOverridesEnabled() ? View.VISIBLE : View.GONE);

        // Without the resolution and frame rate overrides, their buttons are hidden
        int resolutionVisibility = isPartial() ? View.GONE : View.VISIBLE;
        if (resolutionButton != null) {
            resolutionButton.setVisibility(resolutionVisibility);
        }
        if (fpsButton != null) {
            fpsButton.setVisibility(resolutionVisibility);
        }

        // The jitter buffer only applies to Host-synced frame timing
        if (jitterBufferButton != null) {
            jitterBufferButton.setVisibility(PreferenceConfiguration.isHostTimedFramePacingSet(activity) ?
                    View.VISIBLE : View.GONE);
        }

        if (shownOverridesListener != null) {
            shownOverridesListener.run();
        }
    }

    // Run whenever the overrides shown or their values may have changed, so the app cards can
    // strike through the settings they replace
    public void setShownOverridesListener(Runnable listener) {
        this.shownOverridesListener = listener;
    }

    public boolean isOverridesEnabled() {
        return preferences.getBoolean(PREF_OVERRIDES_ENABLED, false);
    }

    public void setupToggleButton(ImageView button) {
        this.overridesToggleButton = button;
        if (overridesToggleButton != null) {
            overridesToggleButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toggleOverridesEnabled();
                    updateToggleButtonIcon();
                }
            });
            updateToggleButtonIcon();
        }
    }

    private void updateToggleButtonIcon() {
        if (overridesToggleButton == null) {
            return;
        }

        if (!isOverridesEnabled()) {
            overridesToggleButton.setImageResource(R.drawable.ic_overrides);
        }
        else if (isPartial()) {
            overridesToggleButton.setImageResource(R.drawable.ic_overrides_partial);
        }
        else {
            overridesToggleButton.setImageResource(R.drawable.ic_overrides_enabled);
        }
    }

    // Tapping runs the first action and holding the second
    private static void setActions(View button, final Runnable onTap, final Runnable onHold) {
        if (button == null) {
            return;
        }

        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTap.run();
            }
        });
        if (onHold != null) {
            button.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    onHold.run();
                    return true;
                }
            });
        }
    }

    private void initializeButtons() {
        setActions(perfOverlayButton, new Runnable() {
            @Override
            public void run() {
                int[] overrides = getPerfOverlayOverrides();
                int current = indexOf(overrides, preferences.getInt(PREF_PERF_OVERLAY_OVERRIDE, 0));
                setPerfOverlayOverride(overrides[(current + 1) % overrides.length]);
            }
        }, new Runnable() {
            @Override
            public void run() {
                showPerfOverlayDialog();
            }
        });

        setActions(codecButton, new Runnable() {
            @Override
            public void run() {
                setCodec(getCodec() % (CODEC_LABELS.length - 1) + 1);
            }
        }, new Runnable() {
            @Override
            public void run() {
                showCodecDialog();
            }
        });

        setActions(resolutionButton, new Runnable() {
            @Override
            public void run() {
                overridePreferences.cycleResolution();
            }
        }, new Runnable() {
            @Override
            public void run() {
                overridePreferences.showResolutionSelector();
            }
        });

        setActions(fpsButton, new Runnable() {
            @Override
            public void run() {
                overridePreferences.cycleFps();
            }
        }, new Runnable() {
            @Override
            public void run() {
                overridePreferences.showFpsSelector();
            }
        });

        setActions(bitrateButton, new Runnable() {
            @Override
            public void run() {
                overridePreferences.showBitrateSelector();
            }
        }, null);

        setActions(jitterBufferButton, new Runnable() {
            @Override
            public void run() {
                String[] values = getJitterBufferValues();
                int current = indexOf(values, getJitterBufferOverride());
                setJitterBufferOverride(values[(current + 1) % values.length]);
            }
        }, new Runnable() {
            @Override
            public void run() {
                showJitterBufferDialog();
            }
        });
    }

    private static int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value)) {
                return i;
            }
        }
        return 0;
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) {
                return i;
            }
        }
        return 0;
    }

    // The stats override has no default either, so it starts from the settings' stats mode,
    // as does one still on 0, which used the settings' mode when there was a Default
    private void setInitialPerfOverlayOverride() {
        int override = preferences.getInt(PREF_PERF_OVERLAY_OVERRIDE, 0);
        int[] overrides = getPerfOverlayOverrides();
        if (override == 0 || overrides[indexOf(overrides, override)] != override) {
            String mode = PreferenceConfiguration.readPreferences(activity).getPerfOverlayMode();
            preferences.edit().putInt(PREF_PERF_OVERLAY_OVERRIDE, perfOverlayOverrideFor(mode)).apply();
        }
    }

    // The performance overlay override for each of perf_overlay_mode_values, with 0 for none.
    // Detailed keeps 1, which was force on when there were only detailed stats.
    private static int perfOverlayOverrideFor(String mode) {
        switch (mode) {
            case "off":
                return 2;
            case "minimal":
                return 4;
            case "minimal-latency":
                return 6;
            case "compact":
                return 3;
            case "compact-latency":
                return 7;
            case "basic":
                return 5;
            case "detailed":
                return 1;
            default:
                return 0;
        }
    }

    // The overrides in the order they're offered, the same as the stats modes in the settings
    private int[] getPerfOverlayOverrides() {
        String[] modeValues = activity.getResources().getStringArray(R.array.perf_overlay_mode_values);
        int[] overrides = new int[modeValues.length];
        for (int i = 0; i < modeValues.length; i++) {
            overrides[i] = perfOverlayOverrideFor(modeValues[i]);
        }
        return overrides;
    }

    private String[] getPerfOverlayNames() {
        return activity.getResources().getStringArray(R.array.perf_overlay_mode_names);
    }

    private void setPerfOverlayOverride(int override) {
        preferences.edit()
                .putInt(PREF_PERF_OVERLAY_OVERRIDE, override)
                .apply();
        updateLabels();
    }

    // Picks the performance overlay override from the stats modes
    private void showPerfOverlayDialog() {
        final int[] overrides = getPerfOverlayOverrides();
        int checked = indexOf(overrides, preferences.getInt(PREF_PERF_OVERLAY_OVERRIDE, 0));

        new AlertDialog.Builder(activity)
                .setTitle("Stats overlay")
                .setSingleChoiceItems(getPerfOverlayNames(), checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        setPerfOverlayOverride(overrides[which]);
                        dialog.dismiss();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // The jitter buffer override has no default either, so it starts from the settings
    private void setInitialJitterBufferOverride() {
        if (preferences.contains(PREF_LEGACY_JITTER_BUFFER_OVERRIDE)) {
            preferences.edit().remove(PREF_LEGACY_JITTER_BUFFER_OVERRIDE).apply();
        }

        String override = preferences.getString(PREF_JITTER_BUFFER_OVERRIDE, null);
        String normalized = PreferenceConfiguration.normalizeJitterBuffer(override);
        if (normalized == null) {
            normalized = PreferenceConfiguration.getJitterBufferSetting(activity);
        }
        if (!normalized.equals(override)) {
            preferences.edit().putString(PREF_JITTER_BUFFER_OVERRIDE, normalized).apply();
        }
    }

    private String getJitterBufferOverride() {
        return preferences.getString(PREF_JITTER_BUFFER_OVERRIDE, "");
    }

    private String[] getJitterBufferValues() {
        return activity.getResources().getStringArray(R.array.jitter_buffer_values);
    }

    private String[] getJitterBufferNames() {
        return activity.getResources().getStringArray(R.array.jitter_buffer_names);
    }

    private void setJitterBufferOverride(String value) {
        preferences.edit()
                .putString(PREF_JITTER_BUFFER_OVERRIDE, value)
                .apply();
        updateLabels();
    }

    private void showJitterBufferDialog() {
        final String[] values = getJitterBufferValues();

        new AlertDialog.Builder(activity)
                .setTitle(R.string.title_jitter_buffer)
                .setSingleChoiceItems(getJitterBufferNames(), indexOf(values, getJitterBufferOverride()),
                        new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        setJitterBufferOverride(values[which]);
                        dialog.dismiss();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private int getCodec() {
        int codec = preferences.getInt(OverridePreferencesFragment.PREF_CODEC_OVERRIDE, 1);
        return codec >= 1 && codec < CODEC_LABELS.length ? codec : 1;
    }

    // Each codec keeps its own bitrate, since PyroWave needs far more than the others.
    // A codec without one yet starts at the recommendation.
    private void setCodec(int next) {
        int current = getCodec();
        if (next == current) {
            return;
        }

        int activeBitrate = preferences.getInt(OverridePreferencesFragment.PREF_BITRATE_OVERRIDE, 0);
        int nextBitrate = preferences.getInt(PREF_BITRATE_OVERRIDE_PREFIX + next, 0);
        if (nextBitrate <= 0) {
            nextBitrate = OverridePreferencesFragment.getRecommendedBitrateFor(activity, next);
        }
        preferences.edit()
            .putInt(PREF_BITRATE_OVERRIDE_PREFIX + current, activeBitrate)
            .putInt(OverridePreferencesFragment.PREF_CODEC_OVERRIDE, next)
            .putInt(OverridePreferencesFragment.PREF_BITRATE_OVERRIDE, nextBitrate)
            .apply();

        updateLabels();
    }

    private void showCodecDialog() {
        String[] names = new String[CODEC_LABELS.length - 1];
        System.arraycopy(CODEC_LABELS, 1, names, 0, names.length);

        new AlertDialog.Builder(activity)
                .setTitle("Codec")
                .setSingleChoiceItems(names, getCodec() - 1, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        setCodec(which + 1);
                        dialog.dismiss();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void updateLabels() {
        if (perfOverlayLabel != null) {
            int override = preferences.getInt(PREF_PERF_OVERLAY_OVERRIDE, 0);
            perfOverlayLabel.setText("Stats: " + getPerfOverlayNames()[indexOf(getPerfOverlayOverrides(), override)]);
        }

        if (codecLabel != null) {
            codecLabel.setText(CODEC_LABELS[getCodec()]);
        }
        if (resolutionLabel != null) {
            resolutionLabel.setText(preferences.getString(OverridePreferencesFragment.PREF_RESOLUTION_OVERRIDE, ""));
        }
        if (fpsLabel != null) {
            fpsLabel.setText(preferences.getString(OverridePreferencesFragment.PREF_FPS_OVERRIDE, "") + " FPS");
        }
        if (fpsWarning != null) {
            int fps;
            try {
                fps = Integer.parseInt(preferences.getString(OverridePreferencesFragment.PREF_FPS_OVERRIDE, ""));
            } catch (NumberFormatException e) {
                fps = 0;
            }
            boolean matched = UiHelper.isFrameRateMatched(fps, UiHelper.getDisplayRefreshRate(activity));
            fpsWarning.setVisibility(matched ? View.GONE : View.VISIBLE);
        }
        if (bitrateLabel != null) {
            int bitrateKbps = preferences.getInt(OverridePreferencesFragment.PREF_BITRATE_OVERRIDE, 0);
            bitrateLabel.setText(String.format("%d Mbps", bitrateKbps / 1000));
        }
        if (jitterBufferLabel != null) {
            String name = getJitterBufferNames()[indexOf(getJitterBufferValues(), getJitterBufferOverride())];
            jitterBufferLabel.setText("Jitter: " + name);
        }

        if (shownOverridesListener != null) {
            shownOverridesListener.run();
        }
    }

    public void onResume() {
        // The resolution and frame rate lists may have been edited in the settings
        overridePreferences.refresh();

        // Reload the values in case they were changed elsewhere
        updateLabels();

        // Update overrides section visibility and toggle button icon
        updateOverridesSectionVisibility();
        updateToggleButtonIcon();
    }

    public void onPause() {
        // Nothing to do on pause
    }

    public void onDestroy() {
        // Nothing to clean up
    }
}
