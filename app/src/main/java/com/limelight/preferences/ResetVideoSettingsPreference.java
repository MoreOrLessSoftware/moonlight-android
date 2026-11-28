package com.limelight.preferences;

import android.content.Context;
import android.content.DialogInterface;
import android.preference.DialogPreference;
import android.util.AttributeSet;
import android.widget.Toast;

import com.limelight.R;

// Asks, then puts every setting on the Video tab back to its default
public class ResetVideoSettingsPreference extends DialogPreference {
    public ResetVideoSettingsPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public ResetVideoSettingsPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public ResetVideoSettingsPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public ResetVideoSettingsPreference(Context context) {
        super(context);
    }

    @Override
    public void onClick(DialogInterface dialog, int which) {
        if (which == DialogInterface.BUTTON_POSITIVE) {
            PreferenceConfiguration.resetVideoSettings(getContext());
            Toast.makeText(getContext(), R.string.toast_reset_video_settings, Toast.LENGTH_SHORT).show();
        }
    }
}
