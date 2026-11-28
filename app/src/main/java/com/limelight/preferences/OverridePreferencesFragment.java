package com.limelight.preferences;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import com.limelight.R;

// Holds the overrides that open the same dialogs as their settings: resolution, frame rate
// and bitrate. Its list is never shown; the main screen's override buttons open the dialogs.
public class OverridePreferencesFragment extends PreferenceFragment {
    public static final String TAG = "OverridePreferences";

    public static final String PREF_RESOLUTION_OVERRIDE = "resolution_override";
    public static final String PREF_FPS_OVERRIDE = "fps_override";
    public static final String PREF_BITRATE_OVERRIDE = "bitrate_override";
    // 1 = HEVC, 2 = AV1, 3 = PyroWave
    public static final String PREF_CODEC_OVERRIDE = "codec_override";
    public static final int CODEC_PYROWAVE = 3;

    // Told after an override has been changed and saved
    public interface Listener {
        void onOverrideChanged();
    }

    private Listener listener;

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.override_preferences);

        Preference.OnPreferenceChangeListener notifyOnChange = new Preference.OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                // Once the new value is saved
                new Handler().post(new Runnable() {
                    @Override
                    public void run() {
                        if (listener != null) {
                            listener.onOverrideChanged();
                        }
                    }
                });
                return true;
            }
        };
        findPreference(PREF_RESOLUTION_OVERRIDE).setOnPreferenceChangeListener(notifyOnChange);
        findPreference(PREF_FPS_OVERRIDE).setOnPreferenceChangeListener(notifyOnChange);
        findPreference(PREF_BITRATE_OVERRIDE).setOnPreferenceChangeListener(notifyOnChange);

        ((SeekBarPreference) findPreference(PREF_BITRATE_OVERRIDE)).setRecommendedBitrateProvider(
                new SeekBarPreference.RecommendedBitrateProvider() {
                    @Override
                    public int getRecommendedBitrate() {
                        return getRecommendedBitrateFor(getActivity(), getActivity() != null ?
                                PreferenceManager.getDefaultSharedPreferences(getActivity()).getInt(PREF_CODEC_OVERRIDE, 1) : 1);
                    }
                });

        refresh();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = super.onCreateView(inflater, container, savedInstanceState);
        view.setVisibility(View.GONE);
        return view;
    }

    // Offers the same resolutions and frame rates as their settings, which may have changed.
    // An override that isn't in its list moves to the nearest entry.
    public void refresh() {
        if (getActivity() == null) {
            return;
        }

        ResolutionListPreference resolutionPref = (ResolutionListPreference) findPreference(PREF_RESOLUTION_OVERRIDE);
        resolutionPref.setListKey(PreferenceConfiguration.RESOLUTION_PREF_STRING);
        resolutionPref.setDeviceEntries(DeviceDisplayOptions.getResolutions(getActivity()));
        resolutionPref.setScaledEntries(DeviceDisplayOptions.getScaledResolutions(getActivity()));

        FpsListPreference fpsPref = (FpsListPreference) findPreference(PREF_FPS_OVERRIDE);
        fpsPref.setListKey(PreferenceConfiguration.FPS_PREF_STRING);
        fpsPref.setDeviceEntries(DeviceDisplayOptions.getFrameRates(getActivity()));
    }

    public void showResolutionSelector() {
        ((CustomValueListPreference) findPreference(PREF_RESOLUTION_OVERRIDE)).showSelector();
    }

    public void showFpsSelector() {
        ((CustomValueListPreference) findPreference(PREF_FPS_OVERRIDE)).showSelector();
    }

    // Moves the resolution override to the next entry in its list, after the last going
    // back to the first
    public void cycleResolution() {
        ((CustomValueListPreference) findPreference(PREF_RESOLUTION_OVERRIDE)).selectNextValue();
    }

    public void cycleFps() {
        ((CustomValueListPreference) findPreference(PREF_FPS_OVERRIDE)).selectNextValue();
    }

    public void showBitrateSelector() {
        ((SeekBarPreference) findPreference(PREF_BITRATE_OVERRIDE)).showSelector();
    }

    // Gives each override a value from the settings if it doesn't have one yet, since the
    // overrides have no default. Call this before the fragment is created.
    public static void setInitialValues(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        PreferenceConfiguration config = PreferenceConfiguration.readPreferences(context);
        SharedPreferences.Editor editor = prefs.edit();

        if (!prefs.contains(PREF_RESOLUTION_OVERRIDE)) {
            editor.putString(PREF_RESOLUTION_OVERRIDE, config.width + "x" + config.height);
        }
        if (!prefs.contains(PREF_FPS_OVERRIDE)) {
            editor.putString(PREF_FPS_OVERRIDE, String.valueOf(config.fps));
        }

        int codec = prefs.getInt(PREF_CODEC_OVERRIDE, 0);
        if (codec <= 0 || codec > CODEC_PYROWAVE) {
            // There's no H.264 or automatic choice, so those start at HEVC
            switch (config.videoFormat) {
                case FORCE_AV1:
                    codec = 2;
                    break;
                case FORCE_PYROWAVE:
                    codec = CODEC_PYROWAVE;
                    break;
                default:
                    codec = 1;
                    break;
            }
            editor.putInt(PREF_CODEC_OVERRIDE, codec);
        }
        editor.apply();

        if (prefs.getInt(PREF_BITRATE_OVERRIDE, 0) <= 0) {
            // The settings' bitrate, unless it's for a different kind of codec
            boolean settingsPyrowave = config.videoFormat == PreferenceConfiguration.FormatOption.FORCE_PYROWAVE;
            int bitrate = settingsPyrowave == (codec == CODEC_PYROWAVE) ?
                    config.bitrate : getRecommendedBitrateFor(context, codec);
            prefs.edit().putInt(PREF_BITRATE_OVERRIDE, bitrate).apply();
        }
    }

    // The bitrate recommended for the resolution and frame rate overrides with a codec override
    public static int getRecommendedBitrateFor(Context context, int codec) {
        if (context == null) {
            return 0;
        }

        // When only codec, bitrate and stats are overridden, the settings' resolution and
        // frame rate apply
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        boolean partial = prefs.getBoolean("overrides_partial", false);
        String resolution = prefs.getString(partial ? PreferenceConfiguration.RESOLUTION_PREF_STRING : PREF_RESOLUTION_OVERRIDE,
                PreferenceConfiguration.DEFAULT_RESOLUTION);
        int fps = PreferenceHelp.parsePositiveInt(prefs.getString(partial ? PreferenceConfiguration.FPS_PREF_STRING : PREF_FPS_OVERRIDE,
                PreferenceConfiguration.DEFAULT_FPS));
        try {
            return PreferenceConfiguration.getDefaultBitrate(
                    PreferenceConfiguration.getWidthFromResolutionString(resolution),
                    PreferenceConfiguration.getHeightFromResolutionString(resolution),
                    fps > 0 ? fps : 60,
                    codec == CODEC_PYROWAVE);
        } catch (RuntimeException e) {
            return PreferenceConfiguration.getDefaultBitrate(context);
        }
    }
}
