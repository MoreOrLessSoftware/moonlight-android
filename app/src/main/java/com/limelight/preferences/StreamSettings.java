package com.limelight.preferences;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.app.Activity;
import android.os.Vibrator;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceGroup;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.TextView;

import com.limelight.LimeLog;
import com.limelight.PcView;
import com.limelight.R;
import com.limelight.utils.UiHelper;

import java.util.LinkedHashMap;
import java.util.Map;

public class StreamSettings extends Activity {
    // The settings pages and their tabs, in tab order
    private static final int[] PAGE_XML_IDS = {
            R.xml.preferences_video,
            R.xml.preferences_audio,
            R.xml.preferences_input,
            R.xml.preferences_other,
    };
    private static final int[] PAGE_TAB_IDS = {
            R.id.settings_tab_video,
            R.id.settings_tab_audio,
            R.id.settings_tab_input,
            R.id.settings_tab_other,
    };
    private static final String CURRENT_PAGE_STATE = "CurrentPage";

    private PreferenceConfiguration previousPrefs;
    private int previousDisplayPixelCount;
    private int currentPage;

    public static void setDefaultValues(Context context) {
        for (int xmlId : PAGE_XML_IDS) {
            // Read every page, since the flag that says defaults were set is shared by all of them
            PreferenceManager.setDefaultValues(context, xmlId, true);
        }
        PreferenceConfiguration.setDefaultExactSlicesPerFrame(context);
    }

    // HACK for Android 9
    static DisplayCutout displayCutoutP;

    void reloadSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display.Mode mode = getWindowManager().getDefaultDisplay().getMode();
            previousDisplayPixelCount = mode.getPhysicalWidth() * mode.getPhysicalHeight();
        }
        getFragmentManager().beginTransaction().replace(
                R.id.stream_settings, SettingsFragment.newInstance(PAGE_XML_IDS[currentPage])
        ).commitAllowingStateLoss();

        for (int i = 0; i < PAGE_TAB_IDS.length; i++) {
            findViewById(PAGE_TAB_IDS[i]).setSelected(i == currentPage);
        }
    }

    private void showPage(int page) {
        if (page != currentPage) {
            currentPage = page;
            reloadSettings();
        }
    }

    // Puts each tab's icon over its name, or to the left of it in landscape where the bar is
    // shorter. The activity handles rotation itself, so this runs again on each one.
    private void updateTabLayout(Configuration config) {
        boolean landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE;
        float density = getResources().getDisplayMetrics().density;

        View bar = findViewById(R.id.settings_tabs);
        ViewGroup.LayoutParams params = bar.getLayoutParams();
        params.height = getResources().getDimensionPixelSize(R.dimen.settings_tab_bar_height);
        bar.setLayoutParams(params);

        for (int id : PAGE_TAB_IDS) {
            TextView tab = findViewById(id);
            Drawable[] drawables = tab.getCompoundDrawablesRelative();
            Drawable icon = drawables[0] != null ? drawables[0] : drawables[1];
            if (landscape) {
                tab.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
                tab.setCompoundDrawablePadding((int) (8 * density));
                tab.setPadding(tab.getPaddingLeft(), 0, tab.getPaddingRight(), 0);
            }
            else {
                tab.setCompoundDrawablesRelativeWithIntrinsicBounds(null, icon, null, null);
                tab.setCompoundDrawablePadding((int) (2 * density));
                tab.setPadding(0, (int) (8 * density), 0, 0);
            }

            // Again, for the selected tab's underline at the bar's new height
            tab.setBackground(getDrawable(R.drawable.settings_tab_background));
            tab.requestLayout();
        }
    }

    // A TextView draws a left icon at its edge rather than next to its centered name,
    // so the tab is padded on both sides to bring the two together in its middle
    private static void centerTabContent(TextView tab) {
        Drawable icon = tab.getCompoundDrawablesRelative()[0];
        int side = 0;
        if (icon != null) {
            int content = icon.getIntrinsicWidth() + tab.getCompoundDrawablePadding() +
                    (int) Math.ceil(tab.getPaint().measureText(tab.getText().toString()));
            side = Math.max(0, (tab.getWidth() - content) / 2);
        }
        if (tab.getPaddingLeft() != side || tab.getPaddingRight() != side) {
            tab.setPadding(side, tab.getPaddingTop(), side, tab.getPaddingBottom());
        }
    }

    // A controller's shoulder buttons move between the tabs, wrapping around at the ends
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_BUTTON_L1 || keyCode == KeyEvent.KEYCODE_BUTTON_R1) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                int step = keyCode == KeyEvent.KEYCODE_BUTTON_R1 ? 1 : -1;
                int page = (currentPage + step + PAGE_TAB_IDS.length) % PAGE_TAB_IDS.length;
                showPage(page);

                // On the new tab, so down goes into its settings
                findViewById(PAGE_TAB_IDS[page]).requestFocus();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        previousPrefs = PreferenceConfiguration.readPreferences(this);

        UiHelper.setLocale(this);
        UiHelper.applyCompactTheme(this);

        setContentView(R.layout.activity_stream_settings);

        if (savedInstanceState != null) {
            currentPage = savedInstanceState.getInt(CURRENT_PAGE_STATE, 0);
        }

        for (int i = 0; i < PAGE_TAB_IDS.length; i++) {
            final int page = i;
            findViewById(PAGE_TAB_IDS[i]).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showPage(page);
                }
            });
            findViewById(PAGE_TAB_IDS[i]).addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                           int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    centerTabContent((TextView) v);
                }
            });
        }
        updateTabLayout(getResources().getConfiguration());

        UiHelper.notifyNewRootView(this);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(CURRENT_PAGE_STATE, currentPage);
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();

        // We have to use this hack on Android 9 because we don't have Display.getCutout()
        // which was added in Android 10.
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.P) {
            // Insets can be null when the activity is recreated on screen rotation
            // https://stackoverflow.com/questions/61241255/windowinsets-getdisplaycutout-is-null-everywhere-except-within-onattachedtowindo
            WindowInsets insets = getWindow().getDecorView().getRootWindowInsets();
            if (insets != null) {
                displayCutoutP = insets.getDisplayCutout();
            }
        }

        reloadSettings();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        updateTabLayout(newConfig);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display.Mode mode = getWindowManager().getDefaultDisplay().getMode();

            // If the display's physical pixel count has changed, we consider that it's a new display
            // and we should reload our settings (which include display-dependent values).
            //
            // NB: We aren't using displayId here because that stays the same (DEFAULT_DISPLAY) when
            // switching between screens on a foldable device.
            if (mode.getPhysicalWidth() * mode.getPhysicalHeight() != previousDisplayPixelCount) {
                reloadSettings();
            }
        }
    }

    @Override
    // NOTE: This will NOT be called on Android 13+ with android:enableOnBackInvokedCallback="true"
    public void onBackPressed() {
        finish();

        // Language changes are handled via configuration changes in Android 13+,
        // so manual activity relaunching is no longer required.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            PreferenceConfiguration newPrefs = PreferenceConfiguration.readPreferences(this);
            if (!newPrefs.language.equals(previousPrefs.language)) {
                // Restart the PC view to apply UI changes
                Intent intent = new Intent(this, PcView.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent, null);
            }
        }
    }

    public static class SettingsFragment extends PreferenceFragment {
        private static final String ARG_PAGE_XML_ID = "PageXmlId";

        // The resolutions and frame rates this device offers, by value
        private Map<String, CharSequence> deviceResolutions;
        private Map<String, CharSequence> deviceFrameRates;

        static SettingsFragment newInstance(int pageXmlId) {
            SettingsFragment fragment = new SettingsFragment();
            Bundle args = new Bundle();
            args.putInt(ARG_PAGE_XML_ID, pageXmlId);
            fragment.setArguments(args);
            return fragment;
        }

        // Removes a preference from whichever section of this page holds it, if it's on this page
        private void removePreference(String key) {
            removePreference(getPreferenceScreen(), key);
        }

        private static boolean removePreference(PreferenceGroup group, String key) {
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference pref = group.getPreference(i);
                if (key.equals(pref.getKey())) {
                    group.removePreference(pref);
                    return true;
                }
                if (pref instanceof PreferenceGroup && removePreference((PreferenceGroup) pref, key)) {
                    return true;
                }
            }
            return false;
        }

        private void addNativeResolutionEntry(int nativeWidth, int nativeHeight, boolean insetsRemoved, boolean portrait) {
            String newName;

            if (insetsRemoved) {
                newName = getResources().getString(R.string.resolution_prefix_native_fullscreen);
            }
            else {
                newName = getResources().getString(R.string.resolution_prefix_native);
            }

            if (PreferenceConfiguration.isSquarishScreen(nativeWidth, nativeHeight)) {
                // These names come in parentheses, which would nest inside the entry's own
                String orientation = getResources().getString(portrait ?
                        R.string.resolution_prefix_native_portrait :
                        R.string.resolution_prefix_native_landscape).replaceAll("^\\s*\\(|\\)\\s*$", "");
                newName += ", " + orientation;
            }

            String newValue = nativeWidth+"x"+nativeHeight;

            if (!deviceResolutions.containsKey(newValue)) {
                deviceResolutions.put(newValue, ResolutionListPreference.getEntryName(newValue, newName));
            }
        }

        private void addNativeResolutionEntries(int nativeWidth, int nativeHeight, boolean insetsRemoved) {
            if (PreferenceConfiguration.isSquarishScreen(nativeWidth, nativeHeight)) {
                addNativeResolutionEntry(nativeHeight, nativeWidth, insetsRemoved, true);
            }
            addNativeResolutionEntry(nativeWidth, nativeHeight, insetsRemoved, false);
        }

        private void addFrameRateEntry(int frameRate) {
            if (frameRate <= 0) {
                return;
            }

            String value = Integer.toString(frameRate);
            if (!deviceFrameRates.containsKey(value)) {
                deviceFrameRates.put(value, FpsListPreference.getEntryName(getActivity(), value));
            }
        }

        // A refresh rate, and half of it above 60 Hz for streaming at every other refresh
        private void addRefreshRateEntries(float refreshRate) {
            int rounded = Math.round(refreshRate);
            addFrameRateEntry(rounded);
            if (rounded > 60) {
                addFrameRateEntry(Math.round(refreshRate / 2));
            }
        }

        @Override
        public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
            View view = super.onCreateView(inflater, container, savedInstanceState);
            UiHelper.applyPreferenceListPadding(view);
            return view;
        }

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);

            addPreferencesFromResource(getArguments().getInt(ARG_PAGE_XML_ID));
            UiHelper.applyCompactPreferences(getActivity(), getPreferenceScreen());

            // The compact layout applies to these settings too, so show them again with it
            Preference compactUiPref = findPreference(UiHelper.COMPACT_UI_PREF_STRING);
            if (compactUiPref != null) {
                compactUiPref.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
                    @Override
                    public boolean onPreferenceChange(Preference preference, Object newValue) {
                        // Once the new value is saved
                        new Handler().post(new Runnable() {
                            @Override
                            public void run() {
                                if (getActivity() != null) {
                                    getActivity().recreate();
                                }
                            }
                        });
                        return true;
                    }
                });
            }

            // Each page only has some of these preferences, so removing one that's
            // on another page does nothing.

            // hide on-screen controls category on non touch screen devices
            if (!getActivity().getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) {
                removePreference("category_onscreen_controls");
            }

            // Hide remote desktop mouse mode on pre-Oreo (which doesn't have pointer capture)
            // and NVIDIA SHIELD devices (which support raw mouse input in pointer capture mode)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                    getActivity().getPackageManager().hasSystemFeature("com.nvidia.feature.shield")) {
                removePreference("checkbox_absolute_mouse_mode");
            }

            // Hide gamepad motion sensor option when running on OSes before Android 12.
            // Support for motion, LED, battery, and other extensions were introduced in S.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                removePreference("checkbox_gamepad_motion_sensors");
            }

            // Hide gamepad motion sensor fallback option if the device has no gyro or accelerometer
            if (!getActivity().getPackageManager().hasSystemFeature(PackageManager.FEATURE_SENSOR_ACCELEROMETER) &&
                    !getActivity().getPackageManager().hasSystemFeature(PackageManager.FEATURE_SENSOR_GYROSCOPE)) {
                removePreference("checkbox_gamepad_motion_fallback");
            }

            // Hide USB driver options on devices without USB host support
            if (!getActivity().getPackageManager().hasSystemFeature(PackageManager.FEATURE_USB_HOST)) {
                removePreference("checkbox_usb_bind_all");
                removePreference("checkbox_usb_driver");
            }

            // Remove PiP mode on devices pre-Oreo, where the feature is not available (some low RAM devices),
            // and on Fire OS where it violates the Amazon App Store guidelines for some reason.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                    !getActivity().getPackageManager().hasSystemFeature("android.software.picture_in_picture") ||
                    getActivity().getPackageManager().hasSystemFeature("com.amazon.software.fireos")) {
                removePreference("checkbox_enable_pip");
            }

            // Remove the vibration options if the device can't vibrate
            if (!((Vibrator)getActivity().getSystemService(Context.VIBRATOR_SERVICE)).hasVibrator()) {
                removePreference("checkbox_vibrate_fallback");
                removePreference("seekbar_vibrate_fallback_strength");
                removePreference("checkbox_vibrate_osc");
            }

            // The display and decoder dependent options are all on the video page
            if (findPreference(PreferenceConfiguration.RESOLUTION_PREF_STRING) != null) {
                setUpVideoPreferences();
            }

            // Setup custom commands preference click listener
            Preference customCommandsPref = findPreference("overlay_custom_commands");
            if (customCommandsPref != null) {
                customCommandsPref.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                    @Override
                    public boolean onPreferenceClick(Preference preference) {
                        Intent intent = new Intent(getActivity(), CustomCommandsActivity.class);
                        startActivity(intent);
                        return true;
                    }
                });
            }
        }

        // Offers the refresh rates the display supports, and half of each one above 60 Hz.
        // Others can be added to the list or entered as a custom rate, which is kept even
        // if the display doesn't support it.
        @SuppressWarnings("deprecation")
        private void setUpFpsEntries(Display display) {
            deviceFrameRates = new LinkedHashMap<>();

            addRefreshRateEntries(display.getRefreshRate());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                for (Display.Mode mode : display.getSupportedModes()) {
                    addRefreshRateEntries(mode.getRefreshRate());
                }
            }
            else {
                for (float refreshRate : display.getSupportedRefreshRates()) {
                    addRefreshRateEntries(refreshRate);
                }
            }

            // In case the display reports no usable rate at all
            if (deviceFrameRates.isEmpty()) {
                addFrameRateEntry(60);
            }

            FpsListPreference fpsPref = (FpsListPreference) findPreference(PreferenceConfiguration.FPS_PREF_STRING);
            fpsPref.setDeviceEntries(deviceFrameRates);
        }

        private void setUpVideoPreferences() {
            // The resolutions the display supports, plus each one with any cutout's insets removed
            deviceResolutions = new LinkedHashMap<>();

            Display display = getActivity().getWindowManager().getDefaultDisplay();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // Add a native resolution with any insets included for users that don't want content
                // behind the notch of their display
                boolean hasInsets = false;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    DisplayCutout cutout;

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        // Use the much nicer Display.getCutout() API on Android 10+
                        cutout = display.getCutout();
                    }
                    else {
                        // Android 9 only
                        cutout = displayCutoutP;
                    }

                    if (cutout != null) {
                        int widthInsets = cutout.getSafeInsetLeft() + cutout.getSafeInsetRight();
                        int heightInsets = cutout.getSafeInsetBottom() + cutout.getSafeInsetTop();

                        if (widthInsets != 0 || heightInsets != 0) {
                            DisplayMetrics metrics = new DisplayMetrics();
                            display.getRealMetrics(metrics);

                            int width = Math.max(metrics.widthPixels - widthInsets, metrics.heightPixels - heightInsets);
                            int height = Math.min(metrics.widthPixels - widthInsets, metrics.heightPixels - heightInsets);

                            addNativeResolutionEntries(width, height, false);
                            hasInsets = true;
                        }
                    }
                }

                for (Display.Mode candidate : display.getSupportedModes()) {
                    // Some devices report their dimensions in the portrait orientation
                    // where height > width. Normalize these to the conventional width > height
                    // arrangement before we process them.
                    int width = Math.max(candidate.getPhysicalWidth(), candidate.getPhysicalHeight());
                    int height = Math.min(candidate.getPhysicalWidth(), candidate.getPhysicalHeight());
                    addNativeResolutionEntries(width, height, hasInsets);
                }
            }

            // Before Android 6, or if the display reports no modes, use its current size.
            // We can get the true metrics via the getRealMetrics() function (unlike the lies
            // that getWidth() and getHeight() tell to us).
            if (deviceResolutions.isEmpty()) {
                DisplayMetrics metrics = new DisplayMetrics();
                display.getRealMetrics(metrics);
                int width = Math.max(metrics.widthPixels, metrics.heightPixels);
                int height = Math.min(metrics.widthPixels, metrics.heightPixels);
                addNativeResolutionEntries(width, height, false);
            }

            // A saved resolution that isn't offered, like one the display doesn't list
            // or one entered as a custom size, is kept and shown as a custom entry
            ResolutionListPreference resolutionPref =
                    (ResolutionListPreference) findPreference(PreferenceConfiguration.RESOLUTION_PREF_STRING);
            resolutionPref.setDeviceEntries(deviceResolutions);

            setUpFpsEntries(display);

            // The jitter buffer only applies to host frame timing pacing
            final Preference jitterBufferPref = findPreference("jitter_buffer");
            final ListPreference framePacingPref = (ListPreference) findPreference("frame_pacing");
            if (jitterBufferPref != null && framePacingPref != null) {
                jitterBufferPref.setEnabled("host-timed".equals(framePacingPref.getValue()));
                framePacingPref.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
                    @Override
                    public boolean onPreferenceChange(Preference preference, Object newValue) {
                        jitterBufferPref.setEnabled("host-timed".equals(newValue));
                        return true;
                    }
                });
            }

            // Remove HDR preference for devices below Nougat
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                LimeLog.info("Excluding HDR toggle based on OS");
                removePreference("checkbox_enable_hdr");
            }
            else {
                Display.HdrCapabilities hdrCaps = display.getHdrCapabilities();

                // We must now ensure our display is compatible with HDR10
                boolean foundHdr10 = false;
                if (hdrCaps != null) {
                    // getHdrCapabilities() returns null on Lenovo Lenovo Mirage Solo (vega), Android 8.0
                    for (int hdrType : hdrCaps.getSupportedHdrTypes()) {
                        if (hdrType == Display.HdrCapabilities.HDR_TYPE_HDR10) {
                            foundHdr10 = true;
                            break;
                        }
                    }
                }

                if (!foundHdr10) {
                    LimeLog.info("Excluding HDR toggle based on display capabilities");
                    removePreference("checkbox_enable_hdr");
                }
                else if (PreferenceConfiguration.isShieldAtvFirmwareWithBrokenHdr()) {
                    LimeLog.info("Disabling HDR toggle on old broken SHIELD TV firmware");
                    CheckBoxPreference hdrPref = (CheckBoxPreference) findPreference("checkbox_enable_hdr");
                    hdrPref.setEnabled(false);
                    hdrPref.setChecked(false);
                    hdrPref.setSummary("Update the firmware on your NVIDIA SHIELD Android TV to enable HDR");
                }
            }
        }
    }
}
