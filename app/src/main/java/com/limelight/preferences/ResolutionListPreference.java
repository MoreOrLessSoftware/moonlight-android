package com.limelight.preferences;

import android.content.Context;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.limelight.R;
import com.limelight.utils.InputDialogs;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

// The resolution setting: the display's resolutions, or a list edited from its dialog
public class ResolutionListPreference extends CustomValueListPreference {
    // The same limits as the per-app custom resolution
    static final int MAX_WIDTH = 7680;
    static final int MAX_HEIGHT = 4320;

    // The display's resolutions scaled up and down, offered with the common ones
    private Map<String, CharSequence> scaledEntries;

    public ResolutionListPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public ResolutionListPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public ResolutionListPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public ResolutionListPreference(Context context) {
        super(context);
    }

    @Override
    protected int getEntriesId() {
        return R.array.resolution_names;
    }

    @Override
    protected int getEntryValuesId() {
        return R.array.resolution_values;
    }

    @Override
    protected String getCustomEntryName(String value) {
        return value;
    }

    // Just the size, without a name like "1080p"
    @Override
    protected CharSequence getStandardEntryName(String value, CharSequence name) {
        return value;
    }

    // A resolution's entry: its size, then what it is, like "1920x1080 — 1080p"
    static String getEntryName(String value, CharSequence description) {
        return description != null ? value + " — " + description : value;
    }

    public void setScaledEntries(Map<String, CharSequence> entries) {
        scaledEntries = entries;
    }

    @Override
    protected Map<String, CharSequence> getCommonEntries() {
        Map<String, CharSequence> entries = new LinkedHashMap<>();
        addCommonEntry(entries, PreferenceConfiguration.RES_1080P, R.string.resolution_1080p);
        addCommonEntry(entries, PreferenceConfiguration.RES_1440P, R.string.resolution_1440p);
        addCommonEntry(entries, PreferenceConfiguration.RES_4K, R.string.resolution_4k);
        if (scaledEntries != null) {
            for (Map.Entry<String, CharSequence> entry : scaledEntries.entrySet()) {
                if (!entries.containsKey(entry.getKey())) {
                    entries.put(entry.getKey(), entry.getValue());
                }
            }
        }
        return entries;
    }

    private void addCommonEntry(Map<String, CharSequence> entries, String value, int nameId) {
        entries.put(value, getEntryName(value, getContext().getString(nameId)));
    }

    // Resolutions are near each other by pixel count
    @Override
    protected long getValueSize(String value) {
        String[] parts = value.split("x");
        if (parts.length != 2) {
            return -1;
        }
        long width = PreferenceHelp.parsePositiveInt(parts[0]);
        long height = PreferenceHelp.parsePositiveInt(parts[1]);
        return width > 0 && height > 0 ? width * height : -1;
    }

    // Smallest first, by pixel count and then width
    @Override
    protected Comparator<String> getValueOrder() {
        return new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int[] sizeA = parse(a);
                int[] sizeB = parse(b);
                int result = Long.compare((long) sizeA[0] * sizeA[1], (long) sizeB[0] * sizeB[1]);
                return result != 0 ? result : Integer.compare(sizeA[0], sizeB[0]);
            }

            private int[] parse(String value) {
                String[] parts = value.split("x");
                if (parts.length != 2) {
                    return new int[] {0, 0};
                }
                return new int[] {PreferenceHelp.parsePositiveInt(parts[0]), PreferenceHelp.parsePositiveInt(parts[1])};
            }
        };
    }

    @Override
    protected CharSequence getCustomMessage() {
        return getContext().getString(R.string.resolution_custom_message);
    }

    @Override
    protected View createCustomInput(String currentValue) {
        Context context = getContext();
        int padding = InputDialogs.getInputPadding(context);

        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(padding, 0, padding, 0);

        EditText widthInput = new EditText(context);
        widthInput.setHint(R.string.resolution_custom_width);
        widthInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        widthInput.setSelectAllOnFocus(true);

        EditText heightInput = new EditText(context);
        heightInput.setHint(R.string.resolution_custom_height);
        heightInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        heightInput.setSelectAllOnFocus(true);

        if (currentValue != null) {
            String[] parts = currentValue.split("x");
            if (parts.length == 2) {
                widthInput.setText(parts[0]);
                heightInput.setText(parts[1]);
            }
        }

        layout.addView(widthInput);
        layout.addView(heightInput);
        return layout;
    }

    @Override
    protected String readCustomInput(View view) {
        LinearLayout layout = (LinearLayout) view;
        EditText widthInput = (EditText) layout.getChildAt(0);
        EditText heightInput = (EditText) layout.getChildAt(1);

        int width = PreferenceHelp.parsePositiveInt(widthInput.getText().toString());
        int height = PreferenceHelp.parsePositiveInt(heightInput.getText().toString());

        boolean valid = true;
        if (width <= 0 || width > MAX_WIDTH) {
            widthInput.setError(getContext().getString(R.string.resolution_custom_invalid, MAX_WIDTH));
            valid = false;
        }
        if (height <= 0 || height > MAX_HEIGHT) {
            heightInput.setError(getContext().getString(R.string.resolution_custom_invalid, MAX_HEIGHT));
            valid = false;
        }

        return valid ? width + "x" + height : null;
    }
}
