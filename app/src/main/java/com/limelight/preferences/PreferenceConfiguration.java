package com.limelight.preferences;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.XmlResourceParser;
import android.os.Build;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.preference.PreferenceManager;
import android.view.Display;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.nvstream.jni.MoonBridge;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;

public class PreferenceConfiguration {
    public enum FormatOption {
        AUTO,
        FORCE_AV1,
        FORCE_HEVC,
        FORCE_H264,
        FORCE_PYROWAVE,
    };

    public enum VideoRendererOption {
        AUTO,
        DIRECT,
        VULKAN,
    }

    public enum SpatialDitheringOption {
        OFF,
        LOW,
        HIGH,
    }

    public enum AnalogStickForScrolling {
        NONE,
        RIGHT,
        LEFT
    }

    private static final String LEGACY_RES_FPS_PREF_STRING = "list_resolution_fps";
    private static final String LEGACY_ENABLE_51_SURROUND_PREF_STRING = "checkbox_51_surround";

    static final String RESOLUTION_PREF_STRING = "list_resolution";
    static final String FPS_PREF_STRING = "list_fps";
    static final String BITRATE_PREF_STRING = "seekbar_bitrate_kbps";
    private static final String ENABLE_ULTRA_LOW_LATENCY_PREF_STRING = "checkbox_ultra_low_latency";
    private static final String BITRATE_PREF_OLD_STRING = "seekbar_bitrate";
    private static final String STRETCH_PREF_STRING = "checkbox_stretch_video";
    private static final String SOPS_PREF_STRING = "checkbox_enable_sops";
    private static final String DISABLE_TOASTS_PREF_STRING = "checkbox_disable_warnings";
    private static final String HOST_AUDIO_PREF_STRING = "checkbox_host_audio";
    private static final String DEADZONE_PREF_STRING = "seekbar_deadzone";
    private static final String TRIGGER_DEADZONE_PREF_STRING = "seekbar_trigger_deadzone";
    private static final String OSC_OPACITY_PREF_STRING = "seekbar_osc_opacity";
    private static final String LANGUAGE_PREF_STRING = "list_languages";
    // Set by the app list's view toggle rather than the settings page
    public static final String APP_GRID_MODE_PREF_STRING = "app_grid_mode";
    private static final String MULTI_CONTROLLER_PREF_STRING = "checkbox_multi_controller";
    static final String AUDIO_CONFIG_PREF_STRING = "list_audio_config";
    private static final String USB_DRIVER_PREF_SRING = "checkbox_usb_driver";
    private static final String VIDEO_FORMAT_PREF_STRING = "video_format";
    private static final String ONSCREEN_CONTROLLER_PREF_STRING = "checkbox_show_onscreen_controls";
    private static final String ONLY_L3_R3_PREF_STRING = "checkbox_only_show_L3R3";
    private static final String SHOW_GUIDE_BUTTON_PREF_STRING = "checkbox_show_guide_button";
    private static final String LEGACY_DISABLE_FRAME_DROP_PREF_STRING = "checkbox_disable_frame_drop";
    private static final String ENABLE_HDR_PREF_STRING = "checkbox_enable_hdr";
    private static final String ENABLE_PIP_PREF_STRING = "checkbox_enable_pip";
    private static final String LEGACY_ENABLE_PERF_OVERLAY_STRING = "checkbox_enable_perf_overlay";
    private static final String PERF_OVERLAY_PREF_STRING = "list_perf_overlay";
    private static final String BIND_ALL_USB_STRING = "checkbox_usb_bind_all";
    private static final String MOUSE_EMULATION_STRING = "checkbox_mouse_emulation";
    private static final String ANALOG_SCROLLING_PREF_STRING = "analog_scrolling";
    private static final String MOUSE_NAV_BUTTONS_STRING = "checkbox_mouse_nav_buttons";
    private static final String VIBRATE_OSC_PREF_STRING = "checkbox_vibrate_osc";
    private static final String VIBRATE_FALLBACK_PREF_STRING = "checkbox_vibrate_fallback";
    private static final String VIBRATE_FALLBACK_STRENGTH_PREF_STRING = "seekbar_vibrate_fallback_strength";
    private static final String FLIP_FACE_BUTTONS_PREF_STRING = "checkbox_flip_face_buttons";
    private static final String TOUCHSCREEN_TRACKPAD_PREF_STRING = "checkbox_touchscreen_trackpad";
    private static final String LATENCY_TOAST_PREF_STRING = "checkbox_enable_post_stream_toast";
    private static final String FRAME_PACING_PREF_STRING = "frame_pacing";
    private static final String ABSOLUTE_MOUSE_MODE_PREF_STRING = "checkbox_absolute_mouse_mode";
    private static final String ENABLE_AUDIO_FX_PREF_STRING = "checkbox_enable_audiofx";
    private static final String AUDIO_CATCH_UP_PREF_STRING = "checkbox_audio_catch_up";
    private static final String REDUCE_REFRESH_RATE_PREF_STRING = "checkbox_reduce_refresh_rate";
    private static final String ACTUAL_DISPLAY_REFRESH_RATE_PREF_STRING = "text_actual_display_refresh_rate";
    private static final String FULL_RANGE_PREF_STRING = "checkbox_full_range";
    private static final String GAMEPAD_TOUCHPAD_AS_MOUSE_PREF_STRING = "checkbox_gamepad_touchpad_as_mouse";
    private static final String GAMEPAD_MOTION_SENSORS_PREF_STRING = "checkbox_gamepad_motion_sensors";
    private static final String GAMEPAD_MOTION_FALLBACK_PREF_STRING = "checkbox_gamepad_motion_fallback";
    private static final String OVERLAY_TRIGGER_BUTTON_PREF_STRING = "overlay_trigger_button";
    private static final String OVERLAY_HOLD_DURATION_PREF_STRING = "overlay_hold_duration";
    private static final String LEFT_EDGE_SWIPE_ACTION_PREF_STRING = "left_edge_swipe_action";
    private static final String AUTO_RESUME_STREAM_PREF_STRING = "checkbox_auto_resume_stream";
    private static final String OPEN_LAST_PC_PREF_STRING = "checkbox_open_last_pc";
    // Not a setting: the PC whose apps were last shown or streamed
    private static final String LAST_PC_UUID_PREF_STRING = "last_pc_uuid";
    private static final String VIDEO_RENDERER_PREF_STRING = "video_renderer";
    private static final String SPATIAL_DITHERING_PREF_STRING = "spatial_dithering";
    private static final String LEGACY_FRONT_BUFFER_PREF_STRING = "checkbox_front_buffer";
    private static final String JITTER_BUFFER_PREF_STRING = "jitter_buffer";
    private static final String PYROWAVE_LATE_FRAMES_PREF_STRING = "pyrowave_late_frames";
    private static final String PYROWAVE_GPU_BOOST_PREF_STRING = "checkbox_pyrowave_gpu_boost";
    private static final String SESSION_TRACING_PREF_STRING = "checkbox_session_tracing";
    static final String FEC_PERCENT_PREF_STRING = "list_fec_percent";
    static final String VIDEO_SEND_RATE_PREF_STRING = "list_video_send_rate";
    static final String EXACT_SLICES_PREF_STRING = "checkbox_exact_slices";

    // What Sunshine takes for each (see FecListPreference and VideoSendRateListPreference)
    static final int MAX_FEC_PERCENT = 255;
    static final int MIN_VIDEO_SEND_RATE_MBPS = 100;
    static final int MAX_VIDEO_SEND_RATE_MBPS = 100000;

    static final String DEFAULT_RESOLUTION = "1280x720";
    static final String DEFAULT_FPS = "60";
    private static final boolean DEFAULT_ENABLE_ULTRA_LOW_LATENCY = true;
    private static final boolean DEFAULT_PYROWAVE_GPU_BOOST = false;
    private static final boolean DEFAULT_SESSION_TRACING = false;
    private static final boolean DEFAULT_STRETCH = false;
    private static final boolean DEFAULT_SOPS = true;
    private static final boolean DEFAULT_DISABLE_TOASTS = false;
    private static final boolean DEFAULT_HOST_AUDIO = false;
    private static final int DEFAULT_DEADZONE = 7;
    private static final int DEFAULT_TRIGGER_DEADZONE = 13;
    private static final int DEFAULT_OPACITY = 90;
    public static final String DEFAULT_LANGUAGE = "default";
    private static final boolean DEFAULT_MULTI_CONTROLLER = true;
    private static final boolean DEFAULT_USB_DRIVER = true;
    private static final String DEFAULT_VIDEO_FORMAT = "auto";
    private static final String VIDEO_FORMAT_PYROWAVE = "forcepyrowave";
    private static final String DEFAULT_VIDEO_RENDERER = "auto";
    private static final String DEFAULT_SPATIAL_DITHERING = "off";
    private static final String DEFAULT_JITTER_BUFFER = "low-latency";
    private static final String DEFAULT_PYROWAVE_LATE_FRAMES = "balanced";

    private static final boolean ONSCREEN_CONTROLLER_DEFAULT = false;
    private static final boolean ONLY_L3_R3_DEFAULT = false;
    private static final boolean SHOW_GUIDE_BUTTON_DEFAULT = true;
    private static final boolean DEFAULT_ENABLE_HDR = false;
    private static final boolean DEFAULT_ENABLE_PIP = false;
    private static final String DEFAULT_PERF_OVERLAY = "off";
    private static final boolean DEFAULT_BIND_ALL_USB = false;
    private static final boolean DEFAULT_MOUSE_EMULATION = true;
    private static final String DEFAULT_ANALOG_STICK_FOR_SCROLLING = "right";
    private static final boolean DEFAULT_MOUSE_NAV_BUTTONS = false;
    private static final boolean DEFAULT_VIBRATE_OSC = true;
    private static final boolean DEFAULT_VIBRATE_FALLBACK = false;
    private static final int DEFAULT_VIBRATE_FALLBACK_STRENGTH = 100;
    private static final boolean DEFAULT_FLIP_FACE_BUTTONS = false;
    private static final boolean DEFAULT_TOUCHSCREEN_TRACKPAD = true;
    private static final String DEFAULT_AUDIO_CONFIG = "2"; // Stereo
    private static final boolean DEFAULT_LATENCY_TOAST = false;
    private static final String DEFAULT_FRAME_PACING = "balanced";
    private static final boolean DEFAULT_ABSOLUTE_MOUSE_MODE = false;
    private static final boolean DEFAULT_ENABLE_AUDIO_FX = false;
    private static final boolean DEFAULT_AUDIO_CATCH_UP = true;
    private static final boolean DEFAULT_REDUCE_REFRESH_RATE = false;
    private static final String DEFAULT_ACTUAL_DISPLAY_REFRESH_RATE = "";
    private static final boolean DEFAULT_FULL_RANGE = false;
    private static final boolean DEFAULT_GAMEPAD_TOUCHPAD_AS_MOUSE = false;
    private static final boolean DEFAULT_GAMEPAD_MOTION_SENSORS = true;
    private static final boolean DEFAULT_GAMEPAD_MOTION_FALLBACK = false;
    private static final String DEFAULT_OVERLAY_TRIGGER_BUTTON = "select";
    private static final String DEFAULT_OVERLAY_HOLD_DURATION = "1500";
    private static final String DEFAULT_LEFT_EDGE_SWIPE_ACTION = "brightness";
    private static final boolean DEFAULT_AUTO_RESUME_STREAM = false;

    public static final int FRAME_PACING_MIN_LATENCY = 0;
    public static final int FRAME_PACING_BALANCED = 1;
    public static final int FRAME_PACING_CAP_FPS = 2;
    public static final int FRAME_PACING_MAX_SMOOTHNESS = 3;
    public static final int FRAME_PACING_HOST_TIMED = 4;

    // Delay added to ride out network jitter in the host frame timing pacing mode. Matches
    // vkr::JitterBuffer (jni/vulkan/frame_pacer.h).
    public static final int JITTER_BUFFER_LOW_LATENCY = 0;
    public static final int JITTER_BUFFER_BALANCED = 1;
    public static final int JITTER_BUFFER_LOWEST_LATENCY = 3;
    public static final int JITTER_BUFFER_MINIMUM = 4;

    // What to do with a PyroWave frame still arriving when it should be ready to show: show it
    // late, or cut it short then and show it with what arrived, missing some fine detail.
    // Smoother shows more blurred frames, of late frames and of ones that lost packets, rather
    // than hold one on screen (see VulkanRenderer's constructor). Matches VulkanRenderer's config.
    public static final int PYROWAVE_LATE_FRAMES_OFF = 0;
    public static final int PYROWAVE_LATE_FRAMES_BALANCED = 1;
    public static final int PYROWAVE_LATE_FRAMES_SMOOTH = 2;

    public static final String RES_360P = "640x360";
    public static final String RES_480P = "854x480";
    public static final String RES_720P = "1280x720";
    public static final String RES_1080P = "1920x1080";
    public static final String RES_1440P = "2560x1440";
    public static final String RES_4K = "3840x2160";
    public static final String RES_NATIVE = "Native";

    public int width, height, fps;
    public int bitrate;
    public boolean enableUltraLowLatency;
    public FormatOption videoFormat;
    public VideoRendererOption videoRenderer;
    public SpatialDitheringOption spatialDithering;
    public int deadzonePercentage;
    public int triggerDeadzonePercentage;
    public int oscOpacity;
    public boolean stretchVideo, enableSops, playHostAudio, disableWarnings;
    public String language;
    // How the app list shows apps, in the order the view toggle cycles through them
    public static final int APP_GRID_MODE_LARGE = 0;
    public static final int APP_GRID_MODE_COMPACT = 1;
    public static final int APP_GRID_MODE_CARDS = 2;
    public static final int APP_GRID_MODE_COUNT = 3;
    public int appGridMode;
    public boolean multiController, usbDriver, flipFaceButtons;
    public boolean onscreenController;
    public boolean onlyL3R3;
    public boolean showGuideButton;
    public boolean enableHdr;
    public boolean enablePip;
    public boolean enablePerfOverlay;
    // The stats in one line along the top, rather than all of them in the corner
    public boolean perfOverlayCompact;
    // Fewer stats in that line (perfOverlayCompact is set too)
    public boolean perfOverlayMinimal;
    // The detailed stats without the renderer details, and only the buffer for frame pacing
    public boolean perfOverlayBasic;
    // The minimal or compact line ends with the total latency, capture to present (or decoded)
    public boolean perfOverlayLatency;
    public boolean enableLatencyToast;
    public boolean bindAllUsb;
    public boolean mouseEmulation;
    public AnalogStickForScrolling analogStickForScrolling;
    public boolean mouseNavButtons;
    public boolean vibrateOsc;
    public boolean vibrateFallbackToDevice;
    public int vibrateFallbackToDeviceStrength;
    public boolean touchscreenTrackpad;
    public MoonBridge.AudioConfiguration audioConfiguration;
    public int framePacing;
    public int jitterBuffer;
    public int pyrowaveLateFrames;
    // FEC percentage to ask Sunshine for, -1 for the host's own setting
    public int fecPercentage;
    // Video send rate to ask Sunshine for in Mbps, 0 for the host's own setting
    public int videoSendRateMbps;
    // Ask Sunshine for exactly the slices per frame the decoder wants
    public boolean exactSlicesPerFrame;
    public boolean absoluteMouseMode;
    public boolean enableAudioFx;
    public boolean audioCatchUp;
    public boolean reduceRefreshRate;
    public String actualDisplayRefreshRate;
    public boolean fullRange;
    // Vulkan renderer: draw into a front buffer the display reads directly, where the device has one
    public boolean frontBuffer;
    // PyroWave: keep the GPU's clock up between decodes, for faster and steadier ones
    public boolean pyrowaveGpuBoost;
    // Ask hosts that trace sessions to trace each one, and send them our traces and log once it
    // ends (see SessionTrace)
    public boolean sessionTracing;
    public boolean gamepadMotionSensors;
    public boolean gamepadTouchpadAsMouse;
    public boolean gamepadMotionSensorsFallbackToDevice;
    public String overlayTriggerButton;
    public int overlayHoldDurationMs;
    // What a swipe in from the left edge does: overlay_menu, brightness or off
    public String leftEdgeSwipeAction;
    public boolean autoResumeStream;

    public static boolean isNativeResolution(int width, int height) {
        // It's not a native resolution if it matches an existing resolution option
        if (width == 640 && height == 360) {
            return false;
        }
        else if (width == 854 && height == 480) {
            return false;
        }
        else if (width == 1280 && height == 720) {
            return false;
        }
        else if (width == 1920 && height == 1080) {
            return false;
        }
        else if (width == 2560 && height == 1440) {
            return false;
        }
        else if (width == 3840 && height == 2160) {
            return false;
        }

        return true;
    }

    // If we have a screen that has semi-square dimensions, we may want to change our behavior
    // to allow any orientation and vertical+horizontal resolutions.
    public static boolean isSquarishScreen(int width, int height) {
        float longDim = Math.max(width, height);
        float shortDim = Math.min(width, height);

        // We just put the arbitrary cutoff for a square-ish screen at 1.3
        return longDim / shortDim < 1.3f;
    }

    public static boolean isSquarishScreen(Display display) {
        int width, height;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            width = display.getMode().getPhysicalWidth();
            height = display.getMode().getPhysicalHeight();
        }
        else {
            width = display.getWidth();
            height = display.getHeight();
        }

        return isSquarishScreen(width, height);
    }

    private static String convertFromLegacyResolutionString(String resString) {
        if (resString.equalsIgnoreCase("360p")) {
            return RES_360P;
        }
        else if (resString.equalsIgnoreCase("480p")) {
            return RES_480P;
        }
        else if (resString.equalsIgnoreCase("720p")) {
            return RES_720P;
        }
        else if (resString.equalsIgnoreCase("1080p")) {
            return RES_1080P;
        }
        else if (resString.equalsIgnoreCase("1440p")) {
            return RES_1440P;
        }
        else if (resString.equalsIgnoreCase("4K")) {
            return RES_4K;
        }
        else {
            // Should be unreachable
            return RES_720P;
        }
    }

    static int getWidthFromResolutionString(String resString) {
        return Integer.parseInt(resString.split("x")[0]);
    }

    static int getHeightFromResolutionString(String resString) {
        return Integer.parseInt(resString.split("x")[1]);
    }

    private static String getResolutionString(int width, int height) {
        switch (height) {
            case 360:
                return RES_360P;
            case 480:
                return RES_480P;
            default:
            case 720:
                return RES_720P;
            case 1080:
                return RES_1080P;
            case 1440:
                return RES_1440P;
            case 2160:
                return RES_4K;
        }
    }

    private static boolean isPyrowaveVideoFormat(String videoFormatString) {
        return VIDEO_FORMAT_PYROWAVE.equals(videoFormatString);
    }

    public static int getDefaultBitrate(String resString, String fpsString, String videoFormatString) {
        return getDefaultBitrate(getWidthFromResolutionString(resString),
                getHeightFromResolutionString(resString),
                Integer.parseInt(fpsString),
                isPyrowaveVideoFormat(videoFormatString));
    }

    public static int getDefaultBitrate(int width, int height, int fps, boolean pyrowave) {
        if (pyrowave) {
            // PyroWave compresses every frame on its own, so unlike the other codecs its
            // bitrate grows in step with both the pixel count and the frame rate. This is
            // 400 Mbps at 1440p120 (112 Mbps at 1080p60), which looks good on phone and
            // tablet sized screens.
            double bitsPerPixel = 400_000_000.0 / (2560 * 1440 * 120);
            return (int)Math.round(width * height * (double)fps * bitsPerPixel / 1_000_000) * 1000;
        }

        // This logic is shamelessly stolen from Moonlight Qt:
        // https://github.com/moonlight-stream/moonlight-qt/blob/master/app/settings/streamingpreferences.cpp

        // Don't scale bitrate linearly beyond 60 FPS. It's definitely not a linear
        // bitrate increase for frame rate once we get to values that high.
        double frameRateFactor = (fps <= 60 ? fps : (Math.sqrt(fps / 60.f) * 60.f)) / 30.f;

        // TODO: Collect some empirical data to see if these defaults make sense.
        // We're just using the values that the Shield used, as we have for years.
        int[] pixelVals = {
            640 * 360,
            854 * 480,
            1280 * 720,
            1920 * 1080,
            2560 * 1440,
            3840 * 2160,
            -1,
        };
        int[] factorVals = {
            1,
            2,
            5,
            10,
            20,
            40,
            -1
        };

        // Calculate the resolution factor by linear interpolation of the resolution table
        float resolutionFactor;
        int pixels = width * height;
        for (int i = 0; ; i++) {
            if (pixels == pixelVals[i]) {
                // We can bail immediately for exact matches
                resolutionFactor = factorVals[i];
                break;
            }
            else if (pixels < pixelVals[i]) {
                if (i == 0) {
                    // Never go below the lowest resolution entry
                    resolutionFactor = factorVals[i];
                }
                else {
                    // Interpolate between the entry greater than the chosen resolution (i) and the entry less than the chosen resolution (i-1)
                    resolutionFactor = ((float)(pixels - pixelVals[i-1]) / (pixelVals[i] - pixelVals[i-1])) * (factorVals[i] - factorVals[i-1]) + factorVals[i-1];
                }
                break;
            }
            else if (pixelVals[i] == -1) {
                // Never go above the highest resolution entry
                resolutionFactor = factorVals[i-1];
                break;
            }
        }

        return (int)Math.round(resolutionFactor * frameRateFactor) * 1000;
    }

    public static int getDefaultBitrate(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        return getDefaultBitrate(
                prefs.getString(RESOLUTION_PREF_STRING, DEFAULT_RESOLUTION),
                prefs.getString(FPS_PREF_STRING, DEFAULT_FPS),
                prefs.getString(VIDEO_FORMAT_PREF_STRING, DEFAULT_VIDEO_FORMAT));
    }

    // Whether the codec setting is PyroWave
    public static boolean isPyrowaveSet(Context context) {
        return getVideoFormatValue(context) == FormatOption.FORCE_PYROWAVE;
    }

    private static FormatOption getVideoFormatValue(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        return parseVideoFormat(prefs.getString(VIDEO_FORMAT_PREF_STRING, DEFAULT_VIDEO_FORMAT));
    }

    static FormatOption parseVideoFormat(String str) {
        if (str.equals("auto")) {
            return FormatOption.AUTO;
        }
        else if (str.equals("forceav1")) {
            return FormatOption.FORCE_AV1;
        }
        else if (str.equals("forceh265")) {
            return FormatOption.FORCE_HEVC;
        }
        else if (str.equals("neverh265")) {
            return FormatOption.FORCE_H264;
        }
        else if (str.equals(VIDEO_FORMAT_PYROWAVE)) {
            return FormatOption.FORCE_PYROWAVE;
        }
        else {
            // Should never get here
            return FormatOption.AUTO;
        }
    }

    private static VideoRendererOption getVideoRendererValue(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);

        String str = prefs.getString(VIDEO_RENDERER_PREF_STRING, DEFAULT_VIDEO_RENDERER);
        if (str.equals("direct")) {
            return VideoRendererOption.DIRECT;
        }
        else if (str.equals("vulkan") || str.equals("vulkan-front-buffer")) {
            return VideoRendererOption.VULKAN;
        }
        else {
            return VideoRendererOption.AUTO;
        }
    }

    private static SpatialDitheringOption getSpatialDitheringValue(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);

        String str = prefs.getString(SPATIAL_DITHERING_PREF_STRING, DEFAULT_SPATIAL_DITHERING);
        if (str.equals("low")) {
            return SpatialDitheringOption.LOW;
        }
        else if (str.equals("high")) {
            return SpatialDitheringOption.HIGH;
        }
        else {
            return SpatialDitheringOption.OFF;
        }
    }

    private static int getPyrowaveLateFramesValue(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);

        String str = prefs.getString(PYROWAVE_LATE_FRAMES_PREF_STRING, DEFAULT_PYROWAVE_LATE_FRAMES);
        if (str.equals("off")) {
            return PYROWAVE_LATE_FRAMES_OFF;
        }
        else if (str.equals("smooth") || str.equals("smoothest")) {
            // Smoothest, since removed, migrates to Smoother so the setting shows what's in use
            if (!str.equals("smooth")) {
                prefs.edit().putString(PYROWAVE_LATE_FRAMES_PREF_STRING, "smooth").apply();
            }
            return PYROWAVE_LATE_FRAMES_SMOOTH;
        }
        else {
            // Balanced, and Sharper, since removed, which migrates to it
            if (!str.equals("balanced")) {
                prefs.edit().putString(PYROWAVE_LATE_FRAMES_PREF_STRING, "balanced").apply();
            }
            return PYROWAVE_LATE_FRAMES_BALANCED;
        }
    }

    private static int getJitterBufferValue(Context context) {
        return parseJitterBuffer(getJitterBufferSetting(context));
    }

    // The jitter buffer setting as one of jitter_buffer_values
    public static String getJitterBufferSetting(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);

        // Migrate presets since removed to the one that took their place, so the setting shows
        // what's in use
        String str = prefs.getString(JITTER_BUFFER_PREF_STRING, DEFAULT_JITTER_BUFFER);
        String normalized = normalizeJitterBuffer(str);
        if (normalized == null) {
            normalized = DEFAULT_JITTER_BUFFER;
        }
        if (!normalized.equals(str)) {
            prefs.edit().putString(JITTER_BUFFER_PREF_STRING, normalized).apply();
        }
        return normalized;
    }

    // Whether the frame pacing setting is Host-synced frame timing, the one mode with a jitter buffer
    public static boolean isHostTimedFramePacingSet(Context context) {
        return getFramePacingValue(context) == FRAME_PACING_HOST_TIMED;
    }

    // An integer setting stored as a string, or unset if it isn't one in the range
    // Exact slices per frame is on by default where there's an Amlogic decoder. With the extra
    // slices this fork's Sunshine adds to send frames in parts, Amlogic's HEVC driver hangs, or
    // kernel-panics the device (seen on the Chromecast with Google TV).
    static boolean getDefaultExactSlicesPerFrame() {
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                String name = info.getName().toLowerCase(java.util.Locale.ROOT);
                if (!info.isEncoder() && (name.startsWith("c2.amlogic") || name.startsWith("omx.amlogic"))) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    // Stores the device's default for exact slices per frame the first time, so the checkbox
    // shows it; the XML can't give a default that depends on the device
    static void setDefaultExactSlicesPerFrame(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (!prefs.contains(EXACT_SLICES_PREF_STRING)) {
            prefs.edit().putBoolean(EXACT_SLICES_PREF_STRING, getDefaultExactSlicesPerFrame()).apply();
        }
    }

    private static int parseIntInRange(String str, int min, int max, int unset) {
        try {
            int value = Integer.parseInt(str.trim());
            return value >= min && value <= max ? value : unset;
        } catch (NumberFormatException | NullPointerException e) {
            return unset;
        }
    }

    public static int parseJitterBuffer(String str) {
        String normalized = normalizeJitterBuffer(str);
        if ("balanced".equals(normalized)) {
            return JITTER_BUFFER_BALANCED;
        }
        else if ("lowest-latency".equals(normalized)) {
            return JITTER_BUFFER_LOWEST_LATENCY;
        }
        else if ("minimum".equals(normalized)) {
            return JITTER_BUFFER_MINIMUM;
        }
        else {
            return JITTER_BUFFER_LOW_LATENCY;
        }
    }

    /**
     * A stored jitter buffer value as one of today's ("minimum", "lowest-latency", "low-latency"
     * or "balanced"), or null if it's unset or not one at all. Presets since removed map to the
     * nearest: Smooth to Balanced, and Instant to Minimum.
     */
    public static String normalizeJitterBuffer(String str) {
        if (str == null) {
            return null;
        }
        switch (str) {
            case "balanced":
            case "smooth":
                return "balanced";
            case "low-latency":
                return "low-latency";
            case "lowest-latency":
                return "lowest-latency";
            case "minimum":
            case "instant":
                return "minimum";
            default:
                return null;
        }
    }

    private static int getFramePacingValue(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);

        // Migrate legacy never drop frames option to the new location
        if (prefs.contains(LEGACY_DISABLE_FRAME_DROP_PREF_STRING)) {
            boolean legacyNeverDropFrames = prefs.getBoolean(LEGACY_DISABLE_FRAME_DROP_PREF_STRING, false);
            prefs.edit()
                    .remove(LEGACY_DISABLE_FRAME_DROP_PREF_STRING)
                    .putString(FRAME_PACING_PREF_STRING, legacyNeverDropFrames ? "balanced" : "latency")
                    .apply();
        }

        String str = prefs.getString(FRAME_PACING_PREF_STRING, DEFAULT_FRAME_PACING);
        if (str.equals("latency")) {
            return FRAME_PACING_MIN_LATENCY;
        }
        else if (str.equals("balanced")) {
            return FRAME_PACING_BALANCED;
        }
        else if (str.equals("cap-fps")) {
            return FRAME_PACING_CAP_FPS;
        }
        else if (str.equals("smoothness")) {
            return FRAME_PACING_MAX_SMOOTHNESS;
        }
        else if (str.equals("host-timed")) {
            return FRAME_PACING_HOST_TIMED;
        }
        else {
            // Should never get here
            return FRAME_PACING_MIN_LATENCY;
        }
    }

    private static AnalogStickForScrolling getAnalogStickForScrollingValue(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);

        String str = prefs.getString(ANALOG_SCROLLING_PREF_STRING, DEFAULT_ANALOG_STICK_FOR_SCROLLING);
        if (str.equals("right")) {
            return AnalogStickForScrolling.RIGHT;
        }
        else if (str.equals("left")) {
            return AnalogStickForScrolling.LEFT;
        }
        else {
            return AnalogStickForScrolling.NONE;
        }
    }

    public static void resetStreamingSettings(Context context) {
        // We consider resolution, FPS, bitrate, HDR, and video format as "streaming settings" here
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit()
                .remove(BITRATE_PREF_STRING)
                .remove(BITRATE_PREF_OLD_STRING)
                .remove(LEGACY_RES_FPS_PREF_STRING)
                .remove(RESOLUTION_PREF_STRING)
                .remove(FPS_PREF_STRING)
                .remove(VIDEO_FORMAT_PREF_STRING)
                .remove(ENABLE_HDR_PREF_STRING)
                .remove(FULL_RANGE_PREF_STRING)
                .apply();
    }

    // Puts every setting on the Video tab back to its default, with the resolution and frame
    // rate lists back to the display's own. The keys come from the tab's XML, so they stay in step.
    public static void resetVideoSettings(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences.Editor editor = prefs.edit()
                .remove(BITRATE_PREF_OLD_STRING)
                .remove(LEGACY_RES_FPS_PREF_STRING);

        XmlResourceParser parser = context.getResources().getXml(R.xml.preferences_video);
        try {
            int event;
            while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    String key = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "key");
                    if (key != null) {
                        // And an edited list saved beside the setting
                        editor.remove(key).remove(key + "_options");
                    }
                }
            }
        } catch (XmlPullParserException | IOException e) {
            LimeLog.warning("Couldn't read the video settings to reset: " + e);
        } finally {
            parser.close();
        }
        editor.commit();

        // Store the defaults again, as on first launch
        PreferenceManager.setDefaultValues(context, R.xml.preferences_video, true);
        setDefaultExactSlicesPerFrame(context);
    }

    // Remembers the PC whose apps are being shown or streamed
    public static void setLastPcUuid(Context context, String uuid) {
        if (uuid != null) {
            PreferenceManager.getDefaultSharedPreferences(context)
                    .edit()
                    .putString(LAST_PC_UUID_PREF_STRING, uuid)
                    .apply();
        }
    }

    // The PC whose apps to show when the app starts, or null to show the PC list
    public static String getPcUuidToOpen(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        return prefs.getBoolean(OPEN_LAST_PC_PREF_STRING, false) ?
                prefs.getString(LAST_PC_UUID_PREF_STRING, null) : null;
    }

    public static void completeLanguagePreferenceMigration(Context context) {
        // Put our language option back to default which tells us that we've already migrated it
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit().putString(LANGUAGE_PREF_STRING, DEFAULT_LANGUAGE).apply();
    }

    public static boolean isShieldAtvFirmwareWithBrokenHdr() {
        // This particular Shield TV firmware crashes when using HDR
        // https://www.nvidia.com/en-us/geforce/forums/notifications/comment/155192/
        return Build.MANUFACTURER.equalsIgnoreCase("NVIDIA") &&
                Build.FINGERPRINT.contains("PPR1.180610.011/4079208_2235.1395");
    }

    // Sets the stats overlay from one of perf_overlay_mode_values. Anything else is detailed.
    public void setPerfOverlayMode(String mode) {
        enablePerfOverlay = !mode.equals("off");
        perfOverlayMinimal = mode.equals("minimal") || mode.equals("minimal-latency");
        perfOverlayCompact = mode.equals("compact") || mode.equals("compact-latency") || perfOverlayMinimal;
        perfOverlayBasic = mode.equals("basic");
        perfOverlayLatency = mode.equals("minimal-latency") || mode.equals("compact-latency");
    }

    // The perf_overlay_mode_values entry for the stats overlay as set
    public String getPerfOverlayMode() {
        if (!enablePerfOverlay) {
            return "off";
        }
        else if (perfOverlayMinimal) {
            return perfOverlayLatency ? "minimal-latency" : "minimal";
        }
        else if (perfOverlayCompact) {
            return perfOverlayLatency ? "compact-latency" : "compact";
        }
        return perfOverlayBasic ? "basic" : "detailed";
    }

    public static PreferenceConfiguration readPreferences(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        PreferenceConfiguration config = new PreferenceConfiguration();

        // Migrate legacy preferences to the new locations
        if (prefs.contains(LEGACY_ENABLE_51_SURROUND_PREF_STRING)) {
            if (prefs.getBoolean(LEGACY_ENABLE_51_SURROUND_PREF_STRING, false)) {
                prefs.edit()
                        .remove(LEGACY_ENABLE_51_SURROUND_PREF_STRING)
                        .putString(AUDIO_CONFIG_PREF_STRING, "51")
                        .apply();
            }
        }

        String str = prefs.getString(LEGACY_RES_FPS_PREF_STRING, null);
        if (str != null) {
            if (str.equals("360p30")) {
                config.width = 640;
                config.height = 360;
                config.fps = 30;
            }
            else if (str.equals("360p60")) {
                config.width = 640;
                config.height = 360;
                config.fps = 60;
            }
            else if (str.equals("720p30")) {
                config.width = 1280;
                config.height = 720;
                config.fps = 30;
            }
            else if (str.equals("720p60")) {
                config.width = 1280;
                config.height = 720;
                config.fps = 60;
            }
            else if (str.equals("1080p30")) {
                config.width = 1920;
                config.height = 1080;
                config.fps = 30;
            }
            else if (str.equals("1080p60")) {
                config.width = 1920;
                config.height = 1080;
                config.fps = 60;
            }
            else if (str.equals("4K30")) {
                config.width = 3840;
                config.height = 2160;
                config.fps = 30;
            }
            else if (str.equals("4K60")) {
                config.width = 3840;
                config.height = 2160;
                config.fps = 60;
            }
            else {
                // Should never get here
                config.width = 1280;
                config.height = 720;
                config.fps = 60;
            }

            prefs.edit()
                    .remove(LEGACY_RES_FPS_PREF_STRING)
                    .putString(RESOLUTION_PREF_STRING, getResolutionString(config.width, config.height))
                    .putString(FPS_PREF_STRING, ""+config.fps)
                    .apply();
        }
        else {
            // Use the new preference location
            String resStr = prefs.getString(RESOLUTION_PREF_STRING, PreferenceConfiguration.DEFAULT_RESOLUTION);

            // Convert legacy resolution strings to the new style
            if (!resStr.contains("x")) {
                resStr = PreferenceConfiguration.convertFromLegacyResolutionString(resStr);
                prefs.edit().putString(RESOLUTION_PREF_STRING, resStr).apply();
            }

            config.width = PreferenceConfiguration.getWidthFromResolutionString(resStr);
            config.height = PreferenceConfiguration.getHeightFromResolutionString(resStr);
            config.fps = Integer.parseInt(prefs.getString(FPS_PREF_STRING, PreferenceConfiguration.DEFAULT_FPS));
        }

        if (!prefs.contains(GAMEPAD_MOTION_SENSORS_PREF_STRING) && Build.VERSION.SDK_INT == Build.VERSION_CODES.S) {
            // Android 12 has a nasty bug that causes crashes when the app touches the InputDevice's
            // associated InputDeviceSensorManager (just calling getSensorManager() is enough).
            // As a workaround, we will override the default value for the gamepad motion sensor
            // option to disabled on Android 12 to reduce the impact of this bug.
            // https://cs.android.com/android/_/android/platform/frameworks/base/+/8970010a5e9f3dc5c069f56b4147552accfcbbeb
            prefs.edit().putBoolean(GAMEPAD_MOTION_SENSORS_PREF_STRING, false).apply();
        }

        // This must happen after the preferences migration to ensure the preferences are populated
        config.bitrate = prefs.getInt(BITRATE_PREF_STRING, prefs.getInt(BITRATE_PREF_OLD_STRING, 0) * 1000);
        if (config.bitrate == 0) {
            config.bitrate = getDefaultBitrate(context);
        }

        String audioConfig = prefs.getString(AUDIO_CONFIG_PREF_STRING, DEFAULT_AUDIO_CONFIG);
        if (audioConfig.equals("71")) {
            config.audioConfiguration = MoonBridge.AUDIO_CONFIGURATION_71_SURROUND;
        }
        else if (audioConfig.equals("51")) {
            config.audioConfiguration = MoonBridge.AUDIO_CONFIGURATION_51_SURROUND;
        }
        else /* if (audioConfig.equals("2")) */ {
            config.audioConfiguration = MoonBridge.AUDIO_CONFIGURATION_STEREO;
        }

        // Migrate the old front buffer checkbox into the video renderer setting
        if (prefs.contains(LEGACY_FRONT_BUFFER_PREF_STRING)) {
            boolean legacyFrontBuffer = prefs.getBoolean(LEGACY_FRONT_BUFFER_PREF_STRING, false);
            SharedPreferences.Editor editor = prefs.edit().remove(LEGACY_FRONT_BUFFER_PREF_STRING);
            if (legacyFrontBuffer && "vulkan".equals(prefs.getString(VIDEO_RENDERER_PREF_STRING, DEFAULT_VIDEO_RENDERER))) {
                editor.putString(VIDEO_RENDERER_PREF_STRING, "vulkan-front-buffer");
            }
            editor.apply();
        }

        config.videoFormat = getVideoFormatValue(context);
        config.videoRenderer = getVideoRendererValue(context);
        config.frontBuffer = "vulkan-front-buffer".equals(prefs.getString(VIDEO_RENDERER_PREF_STRING, DEFAULT_VIDEO_RENDERER));
        config.spatialDithering = getSpatialDitheringValue(context);
        config.framePacing = getFramePacingValue(context);
        config.jitterBuffer = getJitterBufferValue(context);
        config.pyrowaveLateFrames = getPyrowaveLateFramesValue(context);
        config.fecPercentage = parseIntInRange(prefs.getString(FEC_PERCENT_PREF_STRING, "-1"), 0, MAX_FEC_PERCENT, -1);
        config.videoSendRateMbps = parseIntInRange(prefs.getString(VIDEO_SEND_RATE_PREF_STRING, "0"),
                MIN_VIDEO_SEND_RATE_MBPS, MAX_VIDEO_SEND_RATE_MBPS, 0);
        config.exactSlicesPerFrame = prefs.getBoolean(EXACT_SLICES_PREF_STRING, getDefaultExactSlicesPerFrame());

        config.analogStickForScrolling = getAnalogStickForScrollingValue(context);

        config.deadzonePercentage = prefs.getInt(DEADZONE_PREF_STRING, DEFAULT_DEADZONE);
        config.triggerDeadzonePercentage = prefs.getInt(TRIGGER_DEADZONE_PREF_STRING, DEFAULT_TRIGGER_DEADZONE);

        config.oscOpacity = prefs.getInt(OSC_OPACITY_PREF_STRING, DEFAULT_OPACITY);

        config.language = prefs.getString(LANGUAGE_PREF_STRING, DEFAULT_LANGUAGE);

        // Checkbox preferences
        config.disableWarnings = prefs.getBoolean(DISABLE_TOASTS_PREF_STRING, DEFAULT_DISABLE_TOASTS);
        config.enableUltraLowLatency = prefs.getBoolean(ENABLE_ULTRA_LOW_LATENCY_PREF_STRING, DEFAULT_ENABLE_ULTRA_LOW_LATENCY);
        config.enableSops = prefs.getBoolean(SOPS_PREF_STRING, DEFAULT_SOPS);
        config.stretchVideo = prefs.getBoolean(STRETCH_PREF_STRING, DEFAULT_STRETCH);
        config.playHostAudio = prefs.getBoolean(HOST_AUDIO_PREF_STRING, DEFAULT_HOST_AUDIO);
        config.appGridMode = prefs.getInt(APP_GRID_MODE_PREF_STRING, APP_GRID_MODE_LARGE);
        config.multiController = prefs.getBoolean(MULTI_CONTROLLER_PREF_STRING, DEFAULT_MULTI_CONTROLLER);
        config.usbDriver = prefs.getBoolean(USB_DRIVER_PREF_SRING, DEFAULT_USB_DRIVER);
        config.onscreenController = prefs.getBoolean(ONSCREEN_CONTROLLER_PREF_STRING, ONSCREEN_CONTROLLER_DEFAULT);
        config.onlyL3R3 = prefs.getBoolean(ONLY_L3_R3_PREF_STRING, ONLY_L3_R3_DEFAULT);
        config.showGuideButton = prefs.getBoolean(SHOW_GUIDE_BUTTON_PREF_STRING, SHOW_GUIDE_BUTTON_DEFAULT);
        config.enableHdr = prefs.getBoolean(ENABLE_HDR_PREF_STRING, DEFAULT_ENABLE_HDR) && !isShieldAtvFirmwareWithBrokenHdr();
        config.enablePip = prefs.getBoolean(ENABLE_PIP_PREF_STRING, DEFAULT_ENABLE_PIP);
        // Migrate the old performance stats checkbox. Its stats are the detailed ones.
        if (prefs.contains(LEGACY_ENABLE_PERF_OVERLAY_STRING)) {
            boolean legacyEnablePerfOverlay = prefs.getBoolean(LEGACY_ENABLE_PERF_OVERLAY_STRING, false);
            prefs.edit()
                    .remove(LEGACY_ENABLE_PERF_OVERLAY_STRING)
                    .putString(PERF_OVERLAY_PREF_STRING, legacyEnablePerfOverlay ? "detailed" : "off")
                    .apply();
        }
        config.setPerfOverlayMode(prefs.getString(PERF_OVERLAY_PREF_STRING, DEFAULT_PERF_OVERLAY));
        config.bindAllUsb = prefs.getBoolean(BIND_ALL_USB_STRING, DEFAULT_BIND_ALL_USB);
        config.mouseEmulation = prefs.getBoolean(MOUSE_EMULATION_STRING, DEFAULT_MOUSE_EMULATION);
        config.mouseNavButtons = prefs.getBoolean(MOUSE_NAV_BUTTONS_STRING, DEFAULT_MOUSE_NAV_BUTTONS);
        config.vibrateOsc = prefs.getBoolean(VIBRATE_OSC_PREF_STRING, DEFAULT_VIBRATE_OSC);
        config.vibrateFallbackToDevice = prefs.getBoolean(VIBRATE_FALLBACK_PREF_STRING, DEFAULT_VIBRATE_FALLBACK);
        config.vibrateFallbackToDeviceStrength = prefs.getInt(VIBRATE_FALLBACK_STRENGTH_PREF_STRING, DEFAULT_VIBRATE_FALLBACK_STRENGTH);
        config.flipFaceButtons = prefs.getBoolean(FLIP_FACE_BUTTONS_PREF_STRING, DEFAULT_FLIP_FACE_BUTTONS);
        config.touchscreenTrackpad = prefs.getBoolean(TOUCHSCREEN_TRACKPAD_PREF_STRING, DEFAULT_TOUCHSCREEN_TRACKPAD);
        config.enableLatencyToast = prefs.getBoolean(LATENCY_TOAST_PREF_STRING, DEFAULT_LATENCY_TOAST);
        config.absoluteMouseMode = prefs.getBoolean(ABSOLUTE_MOUSE_MODE_PREF_STRING, DEFAULT_ABSOLUTE_MOUSE_MODE);
        config.enableAudioFx = prefs.getBoolean(ENABLE_AUDIO_FX_PREF_STRING, DEFAULT_ENABLE_AUDIO_FX);
        config.audioCatchUp = prefs.getBoolean(AUDIO_CATCH_UP_PREF_STRING, DEFAULT_AUDIO_CATCH_UP);
        config.reduceRefreshRate = prefs.getBoolean(REDUCE_REFRESH_RATE_PREF_STRING, DEFAULT_REDUCE_REFRESH_RATE);
        config.actualDisplayRefreshRate = prefs.getString(ACTUAL_DISPLAY_REFRESH_RATE_PREF_STRING, DEFAULT_ACTUAL_DISPLAY_REFRESH_RATE);
        config.fullRange = prefs.getBoolean(FULL_RANGE_PREF_STRING, DEFAULT_FULL_RANGE);
        config.pyrowaveGpuBoost = prefs.getBoolean(PYROWAVE_GPU_BOOST_PREF_STRING, DEFAULT_PYROWAVE_GPU_BOOST);
        config.sessionTracing = prefs.getBoolean(SESSION_TRACING_PREF_STRING, DEFAULT_SESSION_TRACING);
        config.gamepadTouchpadAsMouse = prefs.getBoolean(GAMEPAD_TOUCHPAD_AS_MOUSE_PREF_STRING, DEFAULT_GAMEPAD_TOUCHPAD_AS_MOUSE);
        config.gamepadMotionSensors = prefs.getBoolean(GAMEPAD_MOTION_SENSORS_PREF_STRING, DEFAULT_GAMEPAD_MOTION_SENSORS);
        config.gamepadMotionSensorsFallbackToDevice = prefs.getBoolean(GAMEPAD_MOTION_FALLBACK_PREF_STRING, DEFAULT_GAMEPAD_MOTION_FALLBACK);
        config.overlayTriggerButton = prefs.getString(OVERLAY_TRIGGER_BUTTON_PREF_STRING, DEFAULT_OVERLAY_TRIGGER_BUTTON);
        config.overlayHoldDurationMs = Integer.parseInt(prefs.getString(OVERLAY_HOLD_DURATION_PREF_STRING, DEFAULT_OVERLAY_HOLD_DURATION));
        config.leftEdgeSwipeAction = prefs.getString(LEFT_EDGE_SWIPE_ACTION_PREF_STRING, DEFAULT_LEFT_EDGE_SWIPE_ACTION);
        config.autoResumeStream = prefs.getBoolean(AUTO_RESUME_STREAM_PREF_STRING, DEFAULT_AUTO_RESUME_STREAM);

        return config;
    }
}
