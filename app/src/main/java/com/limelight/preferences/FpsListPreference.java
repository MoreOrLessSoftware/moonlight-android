package com.limelight.preferences;

import android.content.Context;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import com.limelight.R;
import com.limelight.utils.InputDialogs;
import com.limelight.utils.UiHelper;

import java.util.Comparator;

// The frame rate setting: the display's rates, or a list edited from its dialog
public class FpsListPreference extends CustomValueListPreference {
    public FpsListPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public FpsListPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public FpsListPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public FpsListPreference(Context context) {
        super(context);
    }

    @Override
    protected int getEntriesId() {
        return R.array.fps_names;
    }

    @Override
    protected int getEntryValuesId() {
        return R.array.fps_values;
    }

    @Override
    protected String getCustomEntryName(String value) {
        return getEntryName(getContext(), value);
    }

    @Override
    protected CharSequence getPlainEntryName(String value) {
        return getEntryName(getContext(), value);
    }

    // The title, with the display's refresh rate when the chosen frame rate doesn't fit it.
    // The list dialog keeps the plain title, since it's taken when this is created, before a
    // value, while the Custom and Edit list dialogs show this one.
    @Override
    public CharSequence getTitle() {
        CharSequence title = super.getTitle();
        String value = getValue();
        if (title == null || value == null || getContext() == null) {
            return title;
        }
        float refreshHz = UiHelper.getDisplayRefreshRate(getContext());
        if (UiHelper.isFrameRateMatched(PreferenceHelp.parsePositiveInt(value), refreshHz)) {
            return title;
        }
        return getContext().getString(R.string.fps_title_display_mismatch, title,
                UiHelper.formatRefreshRate(refreshHz));
    }

    // A frame rate's entry, like "120 FPS"
    static String getEntryName(Context context, String value) {
        return value + " " + context.getString(R.string.fps_suffix_fps);
    }

    @Override
    protected long getValueSize(String value) {
        int fps = PreferenceHelp.parsePositiveInt(value);
        return fps > 0 ? fps : -1;
    }

    @Override
    protected Comparator<String> getValueOrder() {
        return new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return Integer.compare(PreferenceHelp.parsePositiveInt(a), PreferenceHelp.parsePositiveInt(b));
            }
        };
    }

    @Override
    protected CharSequence getCustomMessage() {
        return getContext().getString(R.string.seekbar_custom_message, getContext().getString(R.string.fps_suffix_fps));
    }

    @Override
    protected View createCustomInput(String currentValue) {
        EditText input = new EditText(getContext());
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (currentValue != null) {
            input.setText(currentValue);
        }
        input.setSelectAllOnFocus(true);

        return InputDialogs.padInput(getContext(), input);
    }

    @Override
    protected String readCustomInput(View view) {
        EditText input = (EditText) ((ViewGroup) view).getChildAt(0);
        int fps = PreferenceHelp.parsePositiveInt(input.getText().toString());
        if (fps <= 0) {
            input.setError(getContext().getString(R.string.seekbar_custom_invalid));
            return null;
        }
        return String.valueOf(fps);
    }
}
