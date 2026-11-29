package com.limelight.preferences;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import org.json.JSONException;
import org.json.JSONObject;

public class AppPreferences {
    private static final String APP_PREFERENCES_FILE = "AppPreferences";
    private static final String PREF_BITRATE_OVERRIDE = "bitrate_override"; // Global bitrate override
    private static final String PREF_PERF_OVERLAY_OVERRIDE = "perf_overlay_override"; // Global performance overlay override
    private static final String PREF_CODEC_OVERRIDE = "codec_override"; // Global codec override
    private static final String PREF_RESOLUTION_OVERRIDE = "resolution_override"; // Global resolution override, like 1920x1080
    private static final String PREF_FPS_OVERRIDE = "fps_override"; // Global frame rate override
    private static final String PREF_JITTER_BUFFER_OVERRIDE = "jitter_buffer_override_preset"; // Global jitter buffer override, one of jitter_buffer_values
    private static final String PREF_OVERRIDES_ENABLED = "overrides_enabled"; // Whether overrides section is enabled
    private static final String PREF_OVERRIDES_PARTIAL = "overrides_partial"; // Whether only codec, bitrate and stats overrides apply

    public static class AppSettings {
        public String resolution;
        public int fps;
        public String framePacing;
        public int bitrate;
        public double actualDisplayRefreshRate;
        public String enableHdr;
        public String enablePerfOverlay;
        // The saved values of the codec and jitter buffer settings, or null to use the default
        public String videoFormat;
        public String jitterBuffer;
        public boolean useGlobalSettings;

        public AppSettings() {
            this.useGlobalSettings = true;
        }

        public AppSettings(String resolution, int fps, String framePacing, int bitrate, double actualDisplayRefreshRate, String enableHdr, String enablePerfOverlay, String videoFormat, String jitterBuffer, boolean useGlobalSettings) {
            this.resolution = resolution;
            this.fps = fps;
            this.framePacing = framePacing;
            this.bitrate = bitrate;
            this.actualDisplayRefreshRate = actualDisplayRefreshRate;
            this.enableHdr = enableHdr;
            this.enablePerfOverlay = enablePerfOverlay;
            this.videoFormat = videoFormat;
            this.jitterBuffer = jitterBuffer;
            this.useGlobalSettings = useGlobalSettings;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject json = new JSONObject();
            json.put("resolution", resolution);
            json.put("fps", fps);
            json.put("framePacing", framePacing);
            json.put("bitrate", bitrate);
            json.put("actualDisplayRefreshRate", actualDisplayRefreshRate);
            json.put("enableHdr", enableHdr);
            json.put("enablePerfOverlay", enablePerfOverlay);
            json.put("videoFormat", videoFormat);
            json.put("jitterBuffer", jitterBuffer);
            json.put("useGlobalSettings", useGlobalSettings);
            return json;
        }

        public static AppSettings fromJson(JSONObject json) throws JSONException {
            return new AppSettings(
                json.optString("resolution", null),
                json.optInt("fps", 0),
                json.optString("framePacing", null),
                json.optInt("bitrate", 0),
                json.optDouble("actualDisplayRefreshRate", 0),
                json.optString("enableHdr", null),
                json.optString("enablePerfOverlay", null),
                json.optString("videoFormat", null),
                PreferenceConfiguration.normalizeJitterBuffer(json.optString("jitterBuffer", null)),
                json.optBoolean("useGlobalSettings", true)
            );
        }
    }

    public static AppSettings getAppSettings(Context context, String appKey) {
        SharedPreferences prefs = context.getSharedPreferences(APP_PREFERENCES_FILE, Context.MODE_PRIVATE);
        String jsonString = prefs.getString(appKey, null);
        
        if (jsonString == null) {
            return new AppSettings();
        }
        
        try {
            JSONObject json = new JSONObject(jsonString);
            return AppSettings.fromJson(json);
        } catch (JSONException e) {
            return new AppSettings();
        }
    }

    public static void saveAppSettings(Context context, String appKey, AppSettings settings) {
        SharedPreferences prefs = context.getSharedPreferences(APP_PREFERENCES_FILE, Context.MODE_PRIVATE);
        try {
            JSONObject json = settings.toJson();
            prefs.edit().putString(appKey, json.toString()).apply();
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private static int getFramePacingValue(String framePacingString) {
        if (framePacingString == null) {
            return PreferenceConfiguration.FRAME_PACING_MIN_LATENCY;
        }
        switch (framePacingString) {
            case "latency":
                return PreferenceConfiguration.FRAME_PACING_MIN_LATENCY;
            case "balanced":
                return PreferenceConfiguration.FRAME_PACING_BALANCED;
            case "cap-fps":
                return PreferenceConfiguration.FRAME_PACING_CAP_FPS;
            case "smoothness":
                return PreferenceConfiguration.FRAME_PACING_MAX_SMOOTHNESS;
            case "host-timed":
                return PreferenceConfiguration.FRAME_PACING_HOST_TIMED;
            default:
                return PreferenceConfiguration.FRAME_PACING_MIN_LATENCY;
        }
    }

    public static PreferenceConfiguration getEffectivePreferences(Context context, String appKey) {
        return getEffectivePreferences(context, appKey, null, true);
    }

    public static PreferenceConfiguration getEffectivePreferences(Context context, String appKey, String appKey2) {
        return getEffectivePreferences(context, appKey, appKey2, true);
    }

    public static PreferenceConfiguration getEffectivePreferences(Context context, String appKey, String appKey2, boolean applyOverrides) {
        return getEffectivePreferences(context, appKey, appKey2, applyOverrides, false);
    }

    // With appSettingsFirst, the app's own settings win over the overrides, which still apply
    // to the settings the app leaves to the global ones
    public static PreferenceConfiguration getEffectivePreferences(Context context, String appKey, String appKey2,
                                                                  boolean applyOverrides, boolean appSettingsFirst) {
        // Load quick launch settings (appKey2), app settings (appKey), and global settings
        AppSettings quickLaunchSettings = null;
        if (appKey2 != null) {
            quickLaunchSettings = getAppSettings(context, appKey2);
        }
        AppSettings appSettings = getAppSettings(context, appKey);

        // If both quick launch and app use global settings, return global config directly
        if ((quickLaunchSettings == null || quickLaunchSettings.useGlobalSettings) && appSettings.useGlobalSettings) {
            PreferenceConfiguration config = PreferenceConfiguration.readPreferences(context);
            return applyOverrides ? applyPreferenceOverrides(context, config, appSettingsFirst ? appSettings : null) : config;
        }

        // Start with global settings as the base
        PreferenceConfiguration config = PreferenceConfiguration.readPreferences(context);

        // Apply settings hierarchy: quick launch -> app -> global (already loaded)
        // For each setting, use quick launch if set, otherwise app, otherwise keep global

        // Resolution
        String resolution = null;
        if (quickLaunchSettings != null && quickLaunchSettings.resolution != null) {
            resolution = quickLaunchSettings.resolution;
        } else if (!appSettings.useGlobalSettings && appSettings.resolution != null) {
            resolution = appSettings.resolution;
        }
        if (resolution != null) {
            String[] parts = resolution.split("x");
            if (parts.length == 2) {
                try {
                    config.width = Integer.parseInt(parts[0]);
                    config.height = Integer.parseInt(parts[1]);
                } catch (NumberFormatException e) {
                    // Keep global settings
                }
            }
        }

        // FPS
        int fps = 0;
        if (quickLaunchSettings != null && quickLaunchSettings.fps > 0) {
            fps = quickLaunchSettings.fps;
        } else if (!appSettings.useGlobalSettings && appSettings.fps > 0) {
            fps = appSettings.fps;
        }
        if (fps > 0) {
            config.fps = fps;
        }

        // Frame pacing
        String framePacing = null;
        if (quickLaunchSettings != null && quickLaunchSettings.framePacing != null) {
            framePacing = quickLaunchSettings.framePacing;
        } else if (!appSettings.useGlobalSettings && appSettings.framePacing != null) {
            framePacing = appSettings.framePacing;
        }
        if (framePacing != null) {
            config.framePacing = getFramePacingValue(framePacing);
        }

        // Bitrate
        int bitrate = 0;
        if (quickLaunchSettings != null && quickLaunchSettings.bitrate > 0) {
            bitrate = quickLaunchSettings.bitrate;
        } else if (!appSettings.useGlobalSettings && appSettings.bitrate > 0) {
            bitrate = appSettings.bitrate;
        }
        if (bitrate > 0) {
            config.bitrate = bitrate;
        }

        // Display refresh rate
        double actualDisplayRefreshRate = 0;
        if (quickLaunchSettings != null && quickLaunchSettings.actualDisplayRefreshRate > 0) {
            actualDisplayRefreshRate = quickLaunchSettings.actualDisplayRefreshRate;
        } else if (!appSettings.useGlobalSettings && appSettings.actualDisplayRefreshRate > 0) {
            actualDisplayRefreshRate = appSettings.actualDisplayRefreshRate;
        }
        if (actualDisplayRefreshRate > 0) {
            config.actualDisplayRefreshRate = String.valueOf(actualDisplayRefreshRate);
        }

        // HDR
        String enableHdrValue = null;
        if (quickLaunchSettings != null && quickLaunchSettings.enableHdr != null) {
            enableHdrValue = quickLaunchSettings.enableHdr;
        } else if (!appSettings.useGlobalSettings && appSettings.enableHdr != null) {
            enableHdrValue = appSettings.enableHdr;
        }
        if (enableHdrValue != null) {
            config.enableHdr = Boolean.parseBoolean(enableHdrValue);
        }

        // Performance overlay
        String enablePerfOverlayValue = null;
        if (quickLaunchSettings != null && quickLaunchSettings.enablePerfOverlay != null) {
            enablePerfOverlayValue = quickLaunchSettings.enablePerfOverlay;
        } else if (!appSettings.useGlobalSettings && appSettings.enablePerfOverlay != null) {
            enablePerfOverlayValue = appSettings.enablePerfOverlay;
        }
        if (enablePerfOverlayValue != null) {
            config.enablePerfOverlay = Boolean.parseBoolean(enablePerfOverlayValue);
        }

        // Video codec
        String videoFormatValue = null;
        if (quickLaunchSettings != null && quickLaunchSettings.videoFormat != null) {
            videoFormatValue = quickLaunchSettings.videoFormat;
        } else if (!appSettings.useGlobalSettings && appSettings.videoFormat != null) {
            videoFormatValue = appSettings.videoFormat;
        }
        if (videoFormatValue != null) {
            config.videoFormat = PreferenceConfiguration.parseVideoFormat(videoFormatValue);
        }

        // Jitter buffer
        String jitterBufferValue = null;
        if (quickLaunchSettings != null && quickLaunchSettings.jitterBuffer != null) {
            jitterBufferValue = quickLaunchSettings.jitterBuffer;
        } else if (!appSettings.useGlobalSettings && appSettings.jitterBuffer != null) {
            jitterBufferValue = appSettings.jitterBuffer;
        }
        if (jitterBufferValue != null) {
            config.jitterBuffer = PreferenceConfiguration.parseJitterBuffer(jitterBufferValue);
        }

        return applyOverrides ? applyPreferenceOverrides(context, config, appSettingsFirst ? appSettings : null) : config;
    }

    // What the overrides section is replacing right now: the settings whose buttons show, with
    // their values. Each is 0 or null when it isn't replacing anything.
    public static class ActiveOverrides {
        public int width;
        public int height;
        public int fps;
        // One of the video format values: forceh265, forceav1 or forcepyrowave
        public String videoFormat;
        // In Kbps
        public int bitrate;
        // One of jitter_buffer_values
        public String jitterBuffer;
        // One of perf_overlay_mode_values
        public String perfOverlayMode;

        // Whether each replaces an app's setting with a different value. App settings use the
        // AppSettings forms.
        public boolean replacesResolution(String resolution) {
            if (width <= 0) {
                return false;
            }
            try {
                return PreferenceConfiguration.getWidthFromResolutionString(resolution) != width ||
                        PreferenceConfiguration.getHeightFromResolutionString(resolution) != height;
            } catch (RuntimeException e) {
                return true;
            }
        }

        public boolean replacesFps(int appFps) {
            return fps > 0 && fps != appFps;
        }

        public boolean replacesVideoFormat(String appVideoFormat) {
            return videoFormat != null && !videoFormat.equals(appVideoFormat);
        }

        public boolean replacesBitrate(int appBitrate) {
            return bitrate > 0 && bitrate != appBitrate;
        }

        public boolean replacesJitterBuffer(String appJitterBuffer) {
            return jitterBuffer != null &&
                    !jitterBuffer.equals(PreferenceConfiguration.normalizeJitterBuffer(appJitterBuffer));
        }

        // An app only turns the stats on or off, in the settings' mode, so any mode but Off
        // counts as the same as on
        public boolean replacesPerfOverlay(String appEnablePerfOverlay) {
            return perfOverlayMode != null &&
                    !"off".equals(perfOverlayMode) != Boolean.parseBoolean(appEnablePerfOverlay);
        }

        // Leaves out the overrides for the settings an app sets, so its own values win
        void yieldTo(AppSettings settings) {
            if (settings == null || settings.useGlobalSettings) {
                return;
            }
            if (settings.resolution != null) {
                width = 0;
                height = 0;
            }
            if (settings.fps > 0) {
                fps = 0;
            }
            if (settings.videoFormat != null) {
                videoFormat = null;
            }
            if (settings.bitrate > 0) {
                bitrate = 0;
            }
            if (settings.jitterBuffer != null) {
                jitterBuffer = null;
            }
            if (settings.enablePerfOverlay != null) {
                perfOverlayMode = null;
            }
        }
    }

    public static ActiveOverrides getActiveOverrides(Context context) {
        SharedPreferences defaultPrefs = PreferenceManager.getDefaultSharedPreferences(context);
        ActiveOverrides active = new ActiveOverrides();
        if (!defaultPrefs.getBoolean(PREF_OVERRIDES_ENABLED, false)) {
            return active;
        }

        // Resolution and frame rate, unless only the others are on
        if (!defaultPrefs.getBoolean(PREF_OVERRIDES_PARTIAL, false)) {
            String resolutionOverride = defaultPrefs.getString(PREF_RESOLUTION_OVERRIDE, null);
            if (resolutionOverride != null) {
                try {
                    int width = PreferenceConfiguration.getWidthFromResolutionString(resolutionOverride);
                    int height = PreferenceConfiguration.getHeightFromResolutionString(resolutionOverride);
                    if (width > 0 && height > 0) {
                        active.width = width;
                        active.height = height;
                    }
                } catch (RuntimeException ignored) {
                }
            }
            active.fps = PreferenceHelp.parsePositiveInt(defaultPrefs.getString(PREF_FPS_OVERRIDE, ""));
        }

        // Codec: 1 = HEVC, 2 = AV1, 3 = PyroWave (0 was the settings' codec)
        switch (defaultPrefs.getInt(PREF_CODEC_OVERRIDE, 0)) {
            case 1:
                active.videoFormat = "forceh265";
                break;
            case 2:
                active.videoFormat = "forceav1";
                break;
            case 3:
                active.videoFormat = "forcepyrowave";
                break;
        }

        active.bitrate = Math.max(defaultPrefs.getInt(PREF_BITRATE_OVERRIDE, 0), 0);

        // The jitter buffer's button only shows while the frame pacing setting is Host-synced,
        // so it's left out otherwise, even for an app set to Host-synced
        if (PreferenceConfiguration.isHostTimedFramePacingSet(context)) {
            active.jitterBuffer = PreferenceConfiguration.normalizeJitterBuffer(
                    defaultPrefs.getString(PREF_JITTER_BUFFER_OVERRIDE, null));
        }

        // Stats: 0 = none (the settings' mode), 1 = detailed, 2 = off, 3 = compact, 4 = minimal,
        // 5 = basic, 6 = minimal with total latency, 7 = compact with total latency
        switch (defaultPrefs.getInt(PREF_PERF_OVERLAY_OVERRIDE, 0)) {
            case 1:
                active.perfOverlayMode = "detailed";
                break;
            case 2:
                active.perfOverlayMode = "off";
                break;
            case 3:
                active.perfOverlayMode = "compact";
                break;
            case 4:
                active.perfOverlayMode = "minimal";
                break;
            case 5:
                active.perfOverlayMode = "basic";
                break;
            case 6:
                active.perfOverlayMode = "minimal-latency";
                break;
            case 7:
                active.perfOverlayMode = "compact-latency";
                break;
        }

        return active;
    }

    // The overrides take precedence over every other setting while they're on
    // With appSettings, the overrides for the settings that app sets are left out
    private static PreferenceConfiguration applyPreferenceOverrides(Context context, PreferenceConfiguration config,
                                                                    AppSettings appSettings) {
        ActiveOverrides active = getActiveOverrides(context);
        active.yieldTo(appSettings);

        if (active.width > 0) {
            config.width = active.width;
            config.height = active.height;
        }
        if (active.fps > 0) {
            config.fps = active.fps;
        }
        if (active.videoFormat != null) {
            config.videoFormat = PreferenceConfiguration.parseVideoFormat(active.videoFormat);
        }
        if (active.bitrate > 0) {
            config.bitrate = active.bitrate;
        }
        if (active.jitterBuffer != null) {
            config.jitterBuffer = PreferenceConfiguration.parseJitterBuffer(active.jitterBuffer);
        }
        if (active.perfOverlayMode != null) {
            config.setPerfOverlayMode(active.perfOverlayMode);
        }

        return config;
    }
}